package ro.nucilandia.profi.bot.checkin

import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.botserver.dto.BotServerAccount
import ro.nucilandia.profi.bot.lobyco.LobycoClient
import ro.nucilandia.profi.bot.logging.ActivityLogger
import ro.nucilandia.profi.bot.logging.ActivityLogSeverity
import ro.nucilandia.profi.bot.loyalty.AvailablePrize
import ro.nucilandia.profi.bot.loyalty.PendingPrize
import ro.nucilandia.profi.bot.loyalty.PrizeRecord
import ro.nucilandia.profi.bot.loyalty.WonPrizeFactory
import ro.nucilandia.profi.bot.network.ApiException
import ro.nucilandia.profi.bot.network.HttpRequester
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.settings.AppSettings
import ro.nucilandia.profi.bot.time.Timestamps
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.delay
import java.util.concurrent.ThreadLocalRandom

/**
 * Executes one complete account workflow, reproducing the reference `profi-bot` client.
 *
 * The flow is:
 * 1. Select a random enabled account belonging to the authenticated user.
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
    private val transport: HttpRequester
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

        val account = selectRandomAccount(settings)
            ?: return CheckInResult.failed("No enabled account is available for this user.")

        val qrCode = try {
            retrieveRandomQrCode(settings, account)
        } catch (exception: ApiException) {
            return CheckInResult.failed(describe(exception))
        }

        val lobbyClient = LobycoClient(transport)

        return try {
            executeCheckIn(settings, account, qrCode, lobbyClient, waitForReconciliation)
        } finally {
            lobbyClient.clearAuthentication()
        }
    }

    private suspend fun selectRandomAccount(settings: AppSettings): BotServerAccount? {
        val accounts = botServerClient
            .getAccounts(settings.serverBaseUrl, settings.apiKey, settings.username)
            .filter { account -> account.isEnabled && account.loginIdentifier != null }

        if (accounts.isEmpty()) {
            return null
        }

        return accounts[ThreadLocalRandom.current().nextInt(accounts.size)]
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
            ?: return CheckInResult.failed("The account has neither an email address nor a phone number.")

        try {
            lobbyClient.authenticate(loginIdentifier, account.password)
        } catch (exception: ApiException) {
            return CheckInResult.failed("The account authentication failed: ${exception.message}")
        }

        runCatching { lobbyClient.getProfile() }
            .onFailure { throwable -> logWarning("The profile could not be retrieved: ${describe(throwable)}") }

        refreshBalances(settings, account, lobbyClient)

        runStepSkippingFailure("The daily game could not be played") {
            playGame(settings, account, lobbyClient)
        }

        runStepSkippingFailure("The prizes could not be reported") {
            reportAndReconcilePrizes(settings, account, lobbyClient)
        }

        runStepSkippingFailure("The collectible cards could not be activated") {
            activateCollectibleCards(lobbyClient)
        }

        runStepSkippingFailure("The coupons could not be activated") {
            activateCoupons(lobbyClient)
        }

        return performCheckIn(settings, account, qrCodeIdentifier, lobbyClient, waitForReconciliation)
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

        recordMissingPrizes(settings, account, missingPrizes)
    }

    /**
     * Records the prizes that the server does not already know about.
     *
     * The reconciliation compares JSON strings rather than identifiers, because the coupons
     * endpoint and the prize store use different identifier formats and comparing them only
     * makes the comparison look meaningful. The title is carried across so that a prize recorded
     * here already exists when the game path subsequently records the same win.
     */
    private suspend fun recordMissingPrizes(
        settings: AppSettings,
        account: BotServerAccount,
        missingPrizes: List<AvailablePrize>
    ) {
        for (prize in missingPrizes) {
            runStepSkippingFailure("A prize could not be recorded") {
                botServerClient.recordPrize(
                    baseUrl = settings.serverBaseUrl,
                    apiKey = settings.apiKey,
                    accountId = account.identifier,
                    prizeIdentifier = UUID.randomUUID().toString(),
                    timestamp = Timestamps.now(),
                    item = prize.title,
                    expirationDate = prize.expirationDate,
                    quantity = prize.quantity,
                    accountPassword = account.password
                )
            }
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
            return CheckInResult.skipped("The check-in is not eligible: ${eligibility.eligibility}")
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

            return CheckInResult.failed("The check-in could not be initiated: ${scanOutcome.response.responseText}")
        }

        if (paymentLocation.isNullOrBlank()) {
            // The reference client only warns in this case, because an accepted scan without a
            // payment location has no check-in to record. Recording it would store a record whose
            // response text yields the Unknown status.
            return CheckInResult.failed(
                "The check-in response does not contain a payment location: " +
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

            runStepSkippingFailure("The balances could not be refreshed") {
                refreshBalances(settings, account, lobbyClient)
            }
        }

        return CheckInResult.succeeded("The check-in was completed for ${account.name ?: account.identifier}.")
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