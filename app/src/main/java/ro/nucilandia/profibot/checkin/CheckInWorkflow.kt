package ro.nucilandia.profibot.checkin

import ro.nucilandia.profibot.botserver.BotServerClient
import ro.nucilandia.profibot.botserver.dto.BotServerAccount
import ro.nucilandia.profibot.botserver.dto.GetUserSettingsResponse
import ro.nucilandia.profibot.lobyco.LobycoClient
import ro.nucilandia.profibot.logging.ActivityLogger
import ro.nucilandia.profibot.logging.ActivityLogSeverity
import ro.nucilandia.profibot.loyalty.AvailablePrize
import ro.nucilandia.profibot.loyalty.PendingPrize
import ro.nucilandia.profibot.loyalty.PrizeRecord
import ro.nucilandia.profibot.loyalty.WonPrizeFactory
import ro.nucilandia.profibot.network.ApiException
import ro.nucilandia.profibot.network.HttpRequester
import ro.nucilandia.profibot.network.PublicIpAddressResolver
import ro.nucilandia.profibot.session.AccountSession
import ro.nucilandia.profibot.session.SessionManager
import ro.nucilandia.profibot.session.SessionStore
import ro.nucilandia.profibot.settings.SettingsManager
import ro.nucilandia.profibot.settings.AppSettings
import ro.nucilandia.profibot.time.Timestamps
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.OffsetDateTime
import kotlinx.coroutines.delay

/**
 * Executes one complete account workflow, reproducing the reference `profi-bot` client.
 *
 * The flow is:
 * 1. Ask the bot server to select the next account belonging to the authenticated user.
 * 2. Retrieve a random QR code from the bot server.
 * 3. Authenticate against the identity provider with the account credentials.
 * 4. Refresh the available and lifetime balances and report them to the bot server.
 * 5. Play the daily game and record a won prize.
 * 6. Report the prizes that are still available and record any the server does not know about.
 * 7. Activate collectible cards and available coupons.
 * 8. Verify the check-in eligibility, scan the QR code, and record the attempt.
 * 9. Wait five minutes and refresh the balances again, which is what the reference client does
 *    because Profi reconciles the check-in balance asynchronously.
 */
class CheckInWorkflow(
    private val botServerClient: BotServerClient,
    private val ipAddressResolver: PublicIpAddressResolver,
    private val transport: HttpRequester,
    private val sessionStore: SessionStore? = SessionManager.getStore()
) {

    /**
     * Runs the workflow once.
     *
     * @param settings The configured bot server credentials and scheduling settings.
     * @param waitForReconciliation Whether the workflow waits five minutes after a successful
     * check-in before refreshing the balances. Scheduled runs wait, because Profi reconciles
     * the balance asynchronously; a manual run skips the wait so that the screen stays
     * responsive and the next scheduled run refreshes the balances instead.
     * @return The outcome of the attempt.
     */
    suspend fun run(settings: AppSettings, waitForReconciliation: Boolean = true): CheckInResult {
        if (!settings.hasCredentials) {
            return CheckInResult.skipped("The bot server credentials are not configured.")
        }

        // A failed retrieval falls back to the locally stored settings, which hold the values of
        // the last successful sync, so a transient server outage delays a settings change rather
        // than stopping the check-ins.
        val serverSettings = try {
            botServerClient.getUserSettings(
                baseUrl = settings.serverBaseUrl,
                apiKey = settings.apiKey,
                username = settings.username
            ).also { latestSettings ->
                SettingsManager.saveSettings(latestSettings.toAppSettings(settings))
            }.toAppSettings(settings)
        } catch (exception: Exception) {
            logWarning("The bot server settings could not be retrieved: ${describe(exception)}")

            settings
        }

        val account = try {
            selectNextAccount(serverSettings)
        } catch (exception: ApiException) {
            return CheckInResult.failed(describe(exception))
        } catch (exception: java.io.IOException) {
            return CheckInResult.failed(describe(exception))
        }

        val qrCode = try {
            ActivityLogger.log("Starting the check-in for ${account.displayName()}.")
            retrieveRandomQrCode(serverSettings, account)
        } catch (exception: ApiException) {
            return CheckInResult.failed("${account.displayName()}: ${describe(exception)}")
        } catch (exception: java.io.IOException) {
            return CheckInResult.failed("${account.displayName()}: ${describe(exception)}")
        }

        val lobbyClient = LobycoClient(
            transport = transport,
            onSessionInvalidated = { sessionStore?.invalidate(account.identifier) }
        )

        return try {
            executeCheckIn(serverSettings, account, qrCode, lobbyClient, waitForReconciliation)
        } catch (exception: kotlinx.coroutines.CancellationException) {
            throw exception
        } catch (exception: Exception) {
            CheckInResult.failed("${account.displayName()}: ${describe(exception)}")
        } finally {
            lobbyClient.clearAuthentication()
        }
    }

    /**
     * Asks the bot server to select the account of this run.
     *
     * The server selects among the enabled accounts of the user with the configured strategy, so
     * the client no longer needs the account list or a local selection rule. When the user has no
     * enabled account the server reports an internal error, which the caller turns into a failed
     * result.
     *
     * A response that carries no account, or an account that lacks an identifier, a password, or
     * a login identifier, cannot complete the workflow and must never reach the signed requests
     * that follow, because the signer requires a non-blank password. The caller therefore turns
     * such a response into a failed result instead of crashing on the first signed request.
     *
     * @param settings The configured bot server credentials and scheduling settings.
     * @return The account selected by the server.
     * @throws ApiException When the request fails or the response carries no usable account.
     */
    private suspend fun selectNextAccount(settings: AppSettings): BotServerAccount {
        val response = botServerClient.getNextAccount(
            baseUrl = settings.serverBaseUrl,
            apiKey = settings.apiKey,
            username = settings.username,
            strategy = settings.resolvedAccountSelectionStrategy.name
        )

        val account = response.account
            ?: throw ApiException("The bot server did not return an account.")

        val label = account.identifiedName()

        if (account.identifier.isBlank()) {
            throw ApiException("The bot server did not return an account identifier${labelSuffix(label)}.")
        }

        if (account.password.isBlank()) {
            throw ApiException("The bot server did not return an account password${labelSuffix(label)}.")
        }

        if (account.loginIdentifier == null) {
            throw ApiException(
                "The bot server did not return an account with a login identifier${labelSuffix(label)}."
            )
        }

        return account
    }

    private suspend fun retrieveRandomQrCode(settings: AppSettings, account: BotServerAccount): String {
        val qrCode = botServerClient.getRandomQrCode(
            baseUrl = settings.serverBaseUrl,
            apiKey = settings.apiKey,
            accountId = account.identifier,
            accountPassword = account.password
        )

        if (qrCode.identifier.isBlank()) {
            throw ApiException("The bot server did not return a QR code.")
        }

        return qrCode.identifier
    }

    private suspend fun executeCheckIn(
        settings: AppSettings,
        account: BotServerAccount,
        qrCodeIdentifier: String,
        lobbyClient: LobycoClient,
        waitForReconciliation: Boolean
    ): CheckInResult {
        val loginIdentifier = account.loginIdentifier
            ?: return CheckInResult.failed(
                "${account.displayName()}: the account has neither an email address nor a phone number."
            )

        val isProfileRetrieved = try {
            authenticateAccount(account, loginIdentifier, lobbyClient)
        } catch (exception: ApiException) {
            return CheckInResult.failed(
                "${account.displayName()}: the account authentication failed: ${exception.message}"
            )
        }

        if (!isProfileRetrieved) {
            runCatching { lobbyClient.getProfile() }
                .onFailure { throwable ->
                    logWarning(
                        "${account.displayName()}: the profile could not be retrieved: ${describe(throwable)}"
                    )
                }
        }

        refreshBalances(settings, account, lobbyClient)

        runStepSkippingFailure("${account.displayName()}: the daily game could not be played") {
            playGame(settings, account, lobbyClient)
        }

        runStepSkippingFailure("${account.displayName()}: the prizes could not be reported") {
            reportAndReconcilePrizes(settings, account, lobbyClient)
        }

        runStepSkippingFailure("${account.displayName()}: the collectible cards could not be activated") {
            activateCollectibleCards(lobbyClient)
        }

        runStepSkippingFailure("${account.displayName()}: the coupons could not be activated") {
            activateCoupons(lobbyClient)
        }

        return performCheckIn(settings, account, qrCodeIdentifier, lobbyClient, waitForReconciliation)
    }

    /**
     * Authenticates the account, reusing the cached session of that account when it is still
     * accepted.
     *
     * A cached session is verified with a profile request, which is the same check that the
     * reference client performs before it reuses a cached token. A rejected token is removed from
     * the cache and the account is authenticated again, so an expired session costs one extra
     * request rather than a whole day of failures.
     *
     * @param account The account to authenticate.
     * @param loginIdentifier The identity-provider login identifier of the account.
     * @param lobbyClient The client to authenticate.
     * @return Whether the profile was already retrieved while the cached session was verified.
     * @throws ApiException When the credentials are rejected or the flow cannot be completed.
     */
    private fun authenticateAccount(
        account: BotServerAccount,
        loginIdentifier: String,
        lobbyClient: LobycoClient
    ): Boolean {
        val accountIdentifier = account.identifier
        val cachedSession = sessionStore?.load(accountIdentifier) ?: return authenticateAgain(
            account,
            loginIdentifier,
            lobbyClient
        )

        if (!cachedSession.isUsable) {
            sessionStore?.invalidate(accountIdentifier)

            return authenticateAgain(account, loginIdentifier, lobbyClient)
        }

        lobbyClient.restoreAuthentication(cachedSession.accessToken, cachedSession.expiresAtMillis)

        try {
            lobbyClient.getProfile()

            return true
        } catch (exception: ApiException) {
            if (!exception.isAuthenticationFailure) {
                // A transient failure affects one request rather than the session, so the cached
                // session is kept and the workflow continues with it.
                logWarning(
                    "${account.displayName()}: the profile could not be retrieved with the cached session: " +
                        describe(exception)
                )

                return true
            }

            logWarning(
                "${account.displayName()}: the cached session was rejected, so the account authenticates again."
            )
            sessionStore?.invalidate(accountIdentifier)
        }

        return authenticateAgain(account, loginIdentifier, lobbyClient)
    }

    /**
     * Authenticates the account and caches the resulting session.
     *
     * @param account The account to authenticate.
     * @param loginIdentifier The identity-provider login identifier of the account.
     * @param lobbyClient The client to authenticate.
     * @return Always `false`, because the profile has not been retrieved yet.
     * @throws ApiException When the credentials are rejected or the flow cannot be completed.
     */
    private fun authenticateAgain(
        account: BotServerAccount,
        loginIdentifier: String,
        lobbyClient: LobycoClient
    ): Boolean {
        lobbyClient.authenticate(loginIdentifier, account.password)

        sessionStore?.save(
            AccountSession(
                accountIdentifier = account.identifier,
                accessToken = lobbyClient.accessToken.orEmpty(),
                expiresAtMillis = lobbyClient.accessTokenExpiresAtMillis
            )
        )

        return false
    }

    /**
     * Runs one optional workflow step, recording a warning instead of failing the whole run.
     *
     * `runCatching` is not usable here because its lambda is not a suspending block, while every
     * step performs requests through suspending client calls.
     *
     * @param failureDescription Prefix of the warning recorded when the step fails.
     * @param step The step to run.
     */
    private suspend fun runStepSkippingFailure(
        failureDescription: String,
        step: suspend () -> Unit
    ) {
        try {
            step()
        } catch (exception: ApiException) {
            logWarning("$failureDescription: ${describe(exception)}")
        } catch (exception: java.io.IOException) {
            logWarning("$failureDescription: ${describe(exception)}")
        }
    }

    private suspend fun refreshBalances(
        settings: AppSettings,
        account: BotServerAccount,
        lobbyClient: LobycoClient
    ) {
        val availableBalance = lobbyClient.getAvailableBalance()
        botServerClient.updateBalance(
            settings.serverBaseUrl,
            settings.apiKey,
            account.identifier,
            formatAmount(availableBalance),
            account.password
        )

        val lifetimeBalance = lobbyClient.getLifetimeBalance()
        botServerClient.updateLifetimeBalance(
            settings.serverBaseUrl,
            settings.apiKey,
            account.identifier,
            formatAmount(lifetimeBalance),
            account.password
        )
    }

    private suspend fun playGame(
        settings: AppSettings,
        account: BotServerAccount,
        lobbyClient: LobycoClient
    ) {
        val game = lobbyClient.getCurrentGame() ?: return

        val outcome = lobbyClient.startGame(game) ?: return

        if (!outcome.isWon) {
            return
        }

        val pendingPrize = PendingPrize.fromCoupons(lobbyClient.getCoupons(), OffsetDateTime.now())

        // The server validates the record identifier as a GUID, so a generated identifier is
        // always used, while the coupon supplies the accurate title and expiration date.
        val prize = WonPrizeFactory.build(outcome.gameUrl, pendingPrize)

        botServerClient.recordPrize(
            baseUrl = settings.serverBaseUrl,
            apiKey = settings.apiKey,
            accountId = account.identifier,
            prizeIdentifier = prize.identifier,
            timestamp = Timestamps.now(),
            item = prize.title,
            expirationDate = prize.expirationDate,
            quantity = prize.quantity,
            itemImageUrl = prize.imageUrl,
            accountPassword = account.password
        )
    }

    private suspend fun reportAndReconcilePrizes(
        settings: AppSettings,
        account: BotServerAccount,
        lobbyClient: LobycoClient
    ) {
        val availablePrizes = AvailablePrize.fromCoupons(lobbyClient.getCoupons(), OffsetDateTime.now())
        val availablePrizeIds = availablePrizes.map { prize -> prize.identifier }

        val response = botServerClient.reportAvailablePrizes(
            baseUrl = settings.serverBaseUrl,
            apiKey = settings.apiKey,
            accountId = account.identifier,
            availablePrizeIds = availablePrizeIds,
            accountPassword = account.password
        )

        val missingPrizeIds = availablePrizeIds.toSet() - response.availablePrizeIds.toSet()
        val missingPrizes = availablePrizes.filter { missingPrizeIds.contains(it.identifier) }

        if (missingPrizes.isNotEmpty()) {
            // The reference records these, but the identifier it forwards comes from the coupons
            // endpoint and a device run showed the server rejecting exactly that identifier as
            // not a valid GUID. Generating a GUID in its place instead makes the server accept the
            // record and send a "You have won a Profi prize!" e-mail, which is how ordinary
            // promotional coupons produced false win notifications. The recording is therefore
            // skipped and the difference is logged so that the omission is deliberate.
            ActivityLogger.log(
                "${account.displayName()}: ${missingPrizes.size} prize(s) were reported but are not recorded, " +
                    "because the bot server records only prizes whose identifier is a GUID.",
                ActivityLogSeverity.Information
            )
        }
    }

    private fun activateCollectibleCards(lobbyClient: LobycoClient) {
        for (card in lobbyClient.getCollectibleCards()) {
            if (card.isActive) {
                continue
            }

            val activityIdentifier = card.cardDetails?.activityId?.takeIf { it.isNotBlank() } ?: continue

            lobbyClient.activateCollectibleCard(activityIdentifier)
        }
    }

    private fun activateCoupons(lobbyClient: LobycoClient) {
        for (coupon in lobbyClient.getCoupons()) {
            val couponIdentifier = coupon.couponId?.takeIf { it.isNotBlank() } ?: continue

            if (!coupon.posCouponId.isNullOrBlank()) {
                continue
            }

            lobbyClient.activateCoupon(couponIdentifier)
        }
    }

    private suspend fun performCheckIn(
        settings: AppSettings,
        account: BotServerAccount,
        qrCodeIdentifier: String,
        lobbyClient: LobycoClient,
        waitForReconciliation: Boolean
    ): CheckInResult {
        val ipAddress = ipAddressResolver.resolve()

        val eligibility = botServerClient.getCheckInEligibility(
            baseUrl = settings.serverBaseUrl,
            apiKey = settings.apiKey,
            accountId = account.identifier,
            qrCodeIdentifier = qrCodeIdentifier,
            ipAddress = ipAddress,
            accountPassword = account.password
        )

        if (!eligibility.isAllowed) {
            val refusal = classifyEligibility(eligibility.eligibility)

            // A refusal that cannot clear before the calendar date changes is reported so that the
            // scheduler can skip the remaining intervals of the day, while a cooldown keeps the
            // ordinary interval.
            return CheckInResult.skipped(
                message =
                "${account.displayName()}: the check-in is not eligible: ${eligibility.eligibility}",
                deferToNextDay = !isTransientRefusal(refusal)
            )
        }

        val scanOutcome = lobbyClient.scanQrCode(qrCodeIdentifier)
        val paymentLocation = scanOutcome.response.paymentLocation

        if (scanOutcome.statusCode != SUCCESS_STATUS) {
            recordCheckIn(
                settings,
                account,
                qrCodeIdentifier,
                statusCode = scanOutcome.statusCode.toString(),
                responseMessage = scanOutcome.response.responseText,
                ipAddress = ipAddress
            )

            return CheckInResult.failed(
                "${account.displayName()}: the check-in could not be initiated: " +
                    scanOutcome.response.responseText
            )
        }

        if (paymentLocation.isNullOrBlank()) {
            // The reference client only warns in this case, because an accepted scan without a
            // payment location has no check-in to record. Recording it would store a record whose
            // response text yields the Unknown status.
            return CheckInResult.failed(
                "${account.displayName()}: the check-in response does not contain a payment location: " +
                    scanOutcome.response.responseText
            )
        }

        val stateOutcome = lobbyClient.getCheckInState(paymentLocation)

        recordCheckIn(
            settings,
            account,
            qrCodeIdentifier,
            statusCode = stateOutcome.statusCode.toString(),
            responseMessage = stateOutcome.response.responseText,
            ipAddress = ipAddress
        )

        if (waitForReconciliation) {
            waitForBalanceReconciliation()

            runStepSkippingFailure("${account.displayName()}: the balances could not be refreshed") {
                refreshBalances(settings, account, lobbyClient)
            }
        }

        return CheckInResult.succeeded("The check-in was completed for ${account.displayName()}.")
    }

    private suspend fun recordCheckIn(
        settings: AppSettings,
        account: BotServerAccount,
        qrCodeIdentifier: String,
        statusCode: String,
        responseMessage: String,
        ipAddress: String
    ) {
        botServerClient.recordCheckIn(
            baseUrl = settings.serverBaseUrl,
            apiKey = settings.apiKey,
            accountId = account.identifier,
            qrCodeIdentifier = qrCodeIdentifier,
            timestamp = Timestamps.now(),
            status = statusCode,
            responseMessage = responseMessage,
            ipAddress = ipAddress,
            accountPassword = account.password
        )
    }

    /**
     * Waits for Profi to reconcile the check-in balance.
     *
     * The wait suspends rather than blocking, so it does not hold a thread for five minutes
     * and a cancelled worker stops the wait immediately.
     */
    private suspend fun waitForBalanceReconciliation() {
        delay(CHECK_IN_RECONCILIATION_MILLIS)
    }

    private fun formatAmount(amount: Double): String =
        BigDecimal(amount).setScale(DECIMAL_SCALE, RoundingMode.HALF_UP).toPlainString()

    /**
     * The human-readable account label used in log and result messages.
     *
     * The account name is preferred because it is recognisable to the user, while blank names fall
     * back to the identifier supplied by the bot server.
     *
     * @return The non-blank account name, or the account identifier.
     */
    private fun BotServerAccount.displayName(): String =
        name?.takeIf { it.isNotBlank() } ?: identifier

    /**
     * The account label used while validating a selected account.
     *
     * Unlike [displayName], this helper never returns a blank value, so an explanation can be
     * formed for a malformed account that has no usable identifier or name.
     *
     * @return The non-blank account name, or `null` when neither the name nor the identifier is
     * usable.
     */
    private fun BotServerAccount.identifiedName(): String? =
        name?.takeIf { it.isNotBlank() } ?: identifier.takeIf { it.isNotBlank() }

    private fun labelSuffix(label: String?): String = label?.let { " for $it" } ?: ""

    /**
     * Applies the settings stored on the bot server to the local settings.
     *
     * The server owns the interval, the maximum random offset, the account selection strategy,
     * the mobile-data restriction, and the language, so every run uses the values that the
     * server holds at that moment. The local values remain only as the fallback for the case
     * in which the server cannot be reached, and the credentials and the presentation stay
     * local because they describe this installation rather than the user.
     *
     * @param localSettings The locally stored settings, which contribute the credentials.
     * @return The settings of this run.
     */
    private fun GetUserSettingsResponse.toAppSettings(localSettings: AppSettings): AppSettings =
        localSettings.copy(
            intervalMinutes = intervalMinutes,
            jitterMinutes = jitterMinutes,
            mobileDataOnly = mobileDataOnly,
            accountSelectionStrategy = accountSelectionStrategy,
            language = localisation
        )

    private fun describe(throwable: Throwable): String =
        throwable.message ?: throwable.javaClass.simpleName

    private fun logWarning(message: String) {
        ActivityLogger.log(message, ActivityLogSeverity.Warning)
    }

    private companion object {
        const val CHECK_IN_RECONCILIATION_MILLIS = 300_000L
        const val DECIMAL_SCALE = 2

        /** The status code that indicates an accepted request. */
        const val SUCCESS_STATUS = 200
    }
}