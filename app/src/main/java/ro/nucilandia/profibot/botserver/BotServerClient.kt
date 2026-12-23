package ro.nucilandia.profibot.botserver

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.reflect.TypeToken
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import ro.nucilandia.profibot.botserver.dto.BotServerAccount
import ro.nucilandia.profibot.botserver.dto.BotServerErrorResponse
import ro.nucilandia.profibot.botserver.dto.GetAccountsResponse
import ro.nucilandia.profibot.botserver.dto.GetNextAccountResponse
import ro.nucilandia.profibot.botserver.dto.GetAvailablePrizesResponse
import ro.nucilandia.profibot.botserver.dto.GetCheckInEligibilityResponse
import ro.nucilandia.profibot.botserver.dto.GetQrCodeResponse
import ro.nucilandia.profibot.botserver.dto.GetUserSettingsResponse
import ro.nucilandia.profibot.hmac.HmacSigner
import ro.nucilandia.profibot.network.ApiException
import ro.nucilandia.profibot.network.HttpResult
import ro.nucilandia.profibot.network.HttpRequester

/**
 * Client for the Profi Bot Server account, QR-code, check-in, and prize endpoints.
 *
 * Every request carries the API key as the bearer token, and operations scoped to an account
 * additionally carry an HMAC derived from the account password. The signer reproduces the
 * `NuciSecurity.HMAC` scheme documented in the reference Python client.
 *
 * Field order is significant for the HMAC and must match the server contracts exactly:
 * - `GET /Users/{username}/accounts/next`: `strategy`.
 * - `GET` and `PUT /Users/{username}/settings`: user settings; no HMAC.
 * - `GET /Accounts/{accountId}`: `username`, `password`, `accountId`.
 * - `PUT /Accounts/balance`: `accountId`, `balance`.
 * - `PUT /Accounts/balance/lifetime`: `accountId`, `lifetimeBalance`.
 * - `GET /CheckIns/eligibility`: `accountId`, `qr`, `ip`.
 * - `POST /CheckIns`: `accountId`, `qr`, `timestamp`, `status`, `response`, `ip`.
 * - `GET /QR`: `accountId`.
 * - `POST /Prizes`: `id`, `timestamp`, `accountId`, `item`, `expirationDate`, `quantity`,
 *   `itemImageURL`.
 * - `POST /Prizes/report-available`: `accountId`, `availablePrizeIds`.
 */
class BotServerClient(
    private val transport: HttpRequester,
    // serializeNulls: a prize without an image URL must still carry `itemImageURL: null`,
    // as the reference client sends, so the server sees the seventh field too.
    private val gson: Gson = GsonBuilder().serializeNulls().create()
) {

    /**
     * Updates the bot settings stored for the authenticated user.
     *
     * @throws ApiException When the request fails.
     */
    fun updateUserSettings(
        baseUrl: String,
        apiKey: String,
        username: String,
        intervalMinutes: Int,
        jitterMinutes: Int,
        mobileDataOnly: Boolean,
        accountSelectionStrategy: String,
        localisation: String
    ) {
        val payload = JsonObject().apply {
            addProperty("intervalMinutes", intervalMinutes)
            addProperty("jitterMinutes", jitterMinutes)
            addProperty("mobileDataOnly", mobileDataOnly)
            addProperty("accountSelectionStrategy", accountSelectionStrategy)
            addProperty("localisation", localisation)
        }
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        val body = gson.toJson(payload).toRequestBody(JSON_MEDIA_TYPE)
        val response = transport.execute(
            "$baseUrl/Users/${encodePathSegment(username)}/settings",
            "PUT",
            headers,
            body
        )

        throwIfFailed(response, "The user settings update request", apiKey)
    }

    /**
     * Retrieves the accounts that belong to the authenticated user.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param username Bot server user name.
     * @return The accounts associated with the user.
     * @throws ApiException When the request fails.
     */
    fun getAccounts(baseUrl: String, apiKey: String, username: String): List<BotServerAccount> {
        val url = "$baseUrl/Users/${encodePathSegment(username)}/accounts"
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        val response = transport.execute(url, "GET", headers)

        throwIfFailed(response, "The accounts request", apiKey)
        return deserialise<GetAccountsResponse>(response.body, "The accounts request").accounts
    }

    /**
     * Asks the bot server to select the next account for the authenticated user.
     *
     * The server picks among the enabled accounts of the user according to [strategy] and signs
     * the response with the password of the selected account. The request itself carries no HMAC,
     * because the server validates only the bearer token for this endpoint.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param username Bot server user name.
     * @param strategy Name of the selection strategy to ask the server to apply.
     * @return The selected account, the resolved strategy name, and its successful check-ins today.
     * @throws ApiException When the request fails, including when the user has no enabled account.
     */
    fun getNextAccount(
        baseUrl: String,
        apiKey: String,
        username: String,
        strategy: String
    ): GetNextAccountResponse {
        val url = "$baseUrl/Users/${encodePathSegment(username)}/accounts/next" +
            "?strategy=${encodeQueryValue(strategy)}"
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        val response = transport.execute(url, "GET", headers)

        throwIfFailed(response, "The next account request", apiKey)
        return deserialise(response.body, "The next account request")
    }

    /**
     * Retrieves the bot settings stored for the authenticated user.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param username Bot server user name.
     * @return The settings assigned to the user by the bot server.
     * @throws ApiException When the request fails.
     */
    fun getUserSettings(
        baseUrl: String,
        apiKey: String,
        username: String
    ): GetUserSettingsResponse {
        val url = "$baseUrl/Users/${encodePathSegment(username)}/settings"
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        val response = transport.execute(url, "GET", headers)

        throwIfFailed(response, "The user settings request", apiKey)
        return deserialise(response.body, "The user settings request")
    }

    /**
     * Retrieves a single account. Used to verify the configured credentials.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param username Bot server user name.
     * @param userPassword Bot server user password, sent as a query parameter.
     * @param accountId Identifier of the requested account.
     * @return The requested account.
     * @throws ApiException When the request fails.
     */
    fun getAccount(
        baseUrl: String,
        apiKey: String,
        username: String,
        userPassword: String,
        accountId: String
    ): BotServerAccount {
        val base = "$baseUrl/Accounts/${encodePathSegment(accountId)}"
        val url = "$base?username=${encodeQueryValue(username)}&password=${encodeQueryValue(userPassword)}"
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        val response = transport.execute(url, "GET", headers)

        throwIfFailed(response, "The account request", apiKey)
        return deserialise(response.body, "The account request")
    }

    /**
     * Retrieves a random enabled QR code that has no recent check-in.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account performing the check-in.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @return The selected QR code.
     * @throws ApiException When the request fails.
     */
    fun getRandomQrCode(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        accountPassword: String
    ): GetQrCodeResponse {
        val url = "$baseUrl/QR?accountId=${encodeQueryValue(accountId)}"
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        BotServerHeaders.sign(headers, listOf(accountId), accountPassword)

        val response = transport.execute(url, "GET", headers)

        throwIfFailed(response, "The QR code request", apiKey)
        return deserialise(response.body, "The QR code request")
    }

    /**
     * Retrieves the check-in eligibility for an account, QR code, and IP address.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account.
     * @param qrCodeIdentifier Identifier of the QR code.
     * @param ipAddress Public IP address reported by this device.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @return The eligibility decision.
     * @throws ApiException When the request fails.
     */
    fun getCheckInEligibility(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        qrCodeIdentifier: String,
        ipAddress: String,
        accountPassword: String
    ): GetCheckInEligibilityResponse {
        val url = "$baseUrl/CheckIns/eligibility?accountId=${encodeQueryValue(accountId)}" +
            "&qr=${encodeQueryValue(qrCodeIdentifier)}&ip=${encodeQueryValue(ipAddress)}"
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        BotServerHeaders.sign(headers, listOf(accountId, qrCodeIdentifier, ipAddress), accountPassword)

        val response = transport.execute(url, "GET", headers)

        throwIfFailed(response, "The check-in eligibility request", apiKey)
        return deserialise(response.body, "The check-in eligibility request")
    }

    /**
     * Records a check-in attempt.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account.
     * @param qrCodeIdentifier Identifier of the QR code.
     * @param timestamp Check-in timestamp formatted for the bot server.
     * @param status HTTP status of the Profi check-in response.
     * @param responseMessage Raw response text produced by the Profi check-in endpoint.
     * @param ipAddress Public IP address reported by this device.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @throws ApiException When the request fails.
     */
    fun recordCheckIn(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        qrCodeIdentifier: String,
        timestamp: String,
        status: String,
        responseMessage: String,
        ipAddress: String,
        accountPassword: String
    ) {
        val payload = JsonObject().apply {
            addProperty(FIELD_ACCOUNT_ID, accountId)
            addProperty(FIELD_QR, qrCodeIdentifier)
            addProperty(FIELD_TIMESTAMP, timestamp)
            addProperty(FIELD_STATUS, status)
            addProperty(FIELD_RESPONSE, responseMessage)
            addProperty(FIELD_IP, ipAddress)
        }
        val fieldValues = listOf(accountId, qrCodeIdentifier, timestamp, status, responseMessage, ipAddress)

        val response = post(baseUrl, "/CheckIns", apiKey, accountPassword, payload, fieldValues)

        throwIfFailed(response, "The check-in recording request", apiKey)
    }

    /**
     * Updates the recorded account balance.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account.
     * @param balance Current available balance.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @throws ApiException When the request fails.
     */
    fun updateBalance(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        balance: String,
        accountPassword: String
    ) {
        val payload = JsonObject().apply {
            addProperty(FIELD_ACCOUNT_ID, accountId)
            addProperty(FIELD_BALANCE, java.math.BigDecimal(balance))
        }

        val response = put(
            baseUrl,
            "/Accounts/balance",
            apiKey,
            accountPassword,
            payload,
            listOf(accountId, balance)
        )

        throwIfFailed(response, "The balance update request", apiKey)
    }

    /**
     * Updates the recorded lifetime balance.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account.
     * @param lifetimeBalance Current lifetime balance.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @throws ApiException When the request fails.
     */
    fun updateLifetimeBalance(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        lifetimeBalance: String,
        accountPassword: String
    ) {
        val payload = JsonObject().apply {
            addProperty(FIELD_ACCOUNT_ID, accountId)
            addProperty(FIELD_LIFETIME_BALANCE, java.math.BigDecimal(lifetimeBalance))
        }

        val response = put(
            baseUrl,
            "/Accounts/balance/lifetime",
            apiKey,
            accountPassword,
            payload,
            listOf(accountId, lifetimeBalance)
        )

        throwIfFailed(response, "The lifetime balance update request", apiKey)
    }

    /**
     * Records a prize that the account has won.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account.
     * @param prizeIdentifier Identifier of the prize coupon.
     * @param timestamp Timestamp of the win, formatted for the bot server.
     * @param item Display name of the prize item.
     * @param expirationDate Expiration date as a round-trip ISO timestamp.
     * @param quantity Number of items in the prize.
     * @param itemImageUrl URL of the prize image, sent as `null` when the coupon carries none;
     * it is the seventh signed field, so an absent value is signed as the empty-value token.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @throws ApiException When the request fails.
     */
    fun recordPrize(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        prizeIdentifier: String,
        timestamp: String,
        item: String,
        expirationDate: String,
        quantity: Int,
        itemImageUrl: String?,
        accountPassword: String
    ) {
        val payload = JsonObject().apply {
            addProperty(FIELD_ID, prizeIdentifier)
            addProperty(FIELD_TIMESTAMP, timestamp)
            addProperty(FIELD_ACCOUNT_ID, accountId)
            addProperty(FIELD_ITEM, item)
            addProperty(FIELD_EXPIRATION_DATE, expirationDate)
            addProperty(FIELD_QUANTITY, quantity)
            add(
                FIELD_ITEM_IMAGE_URL,
                if (itemImageUrl != null) JsonPrimitive(itemImageUrl) else JsonNull.INSTANCE
            )
        }
        val fieldValues = listOf(
            prizeIdentifier,
            timestamp,
            accountId,
            item,
            expirationDate,
            quantity.toString(),
            itemImageUrl
        )

        val response = post(baseUrl, "/Prizes", apiKey, accountPassword, payload, fieldValues)

        throwIfFailed(response, "The prize recording request", apiKey)
    }

    /**
     * Reports the prize identifiers that are currently available to the account.
     *
     * @param baseUrl Root URL of the bot server.
     * @param apiKey Bot server user API key.
     * @param accountId Identifier of the account.
     * @param availablePrizeIds Identifiers of the prizes still available.
     * @param accountPassword Account password used as the HMAC shared secret.
     * @return The server response listing the prizes it still considers available.
     * @throws ApiException When the request fails.
     */
    fun reportAvailablePrizes(
        baseUrl: String,
        apiKey: String,
        accountId: String,
        availablePrizeIds: List<String>,
        accountPassword: String
    ): GetAvailablePrizesResponse {
        val payload = JsonObject().apply {
            addProperty(FIELD_ACCOUNT_ID, accountId)
            add(
                FIELD_AVAILABLE_PRIZE_IDS,
                JsonArray().apply { availablePrizeIds.forEach { prizeIdentifier -> add(prizeIdentifier) } }
            )
        }
        val fieldValues = listOf(accountId, HmacSigner.joinCollection(availablePrizeIds))

        val response = post(
            baseUrl,
            "/Prizes/report-available",
            apiKey,
            accountPassword,
            payload,
            fieldValues
        )

        throwIfFailed(response, "The available prizes report request", apiKey)
        return deserialise(response.body, "The available prizes report request")
    }

    private fun post(
        baseUrl: String,
        path: String,
        apiKey: String,
        accountPassword: String,
        payload: JsonObject,
        fieldValues: List<String?>
    ): HttpResult = sendWithBody("POST", baseUrl, path, apiKey, accountPassword, payload, fieldValues)

    private fun put(
        baseUrl: String,
        path: String,
        apiKey: String,
        accountPassword: String,
        payload: JsonObject,
        fieldValues: List<String?>
    ): HttpResult = sendWithBody("PUT", baseUrl, path, apiKey, accountPassword, payload, fieldValues)

    private fun sendWithBody(
        method: String,
        baseUrl: String,
        path: String,
        apiKey: String,
        accountPassword: String,
        payload: JsonObject,
        fieldValues: List<String?>
    ): HttpResult {
        val headers = BotServerHeaders.build(apiKey, BotServerHeaders.buildClientIdentifier(apiKey))
        BotServerHeaders.sign(headers, fieldValues, accountPassword)

        val body = gson.toJson(payload).toRequestBody(JSON_MEDIA_TYPE)

        return transport.execute("$baseUrl$path", method, headers, body)
    }

    private fun throwIfFailed(response: HttpResult, operation: String, apiKey: String) {
        if (response.isSuccessful) {
            return
        }

        val errorResponse = runCatching {
            deserialise<BotServerErrorResponse>(response.body, operation)
        }.getOrNull()

        val message = errorResponse?.message
            ?.takeIf { it.isNotBlank() }
            ?: "$operation failed with HTTP ${response.statusCode}."

        throw ApiException(
            message = maskSecrets(message, apiKey),
            statusCode = response.statusCode,
            errorCode = errorResponse?.code
        )
    }

    private inline fun <reified TResponse> deserialise(body: String, operation: String): TResponse {
        try {
            return gson.fromJson(body, object : TypeToken<TResponse>() {}.type)
        } catch (exception: RuntimeException) {
            throw ApiException("$operation returned an unexpected response.", cause = exception)
        }
    }

    private fun maskSecrets(message: String, apiKey: String): String =
        message.replace(apiKey, MASKED_VALUE)

    private fun encodePathSegment(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun encodeQueryValue(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val FIELD_ACCOUNT_ID = "accountId"
        const val FIELD_QR = "qr"
        const val FIELD_TIMESTAMP = "timestamp"
        const val FIELD_STATUS = "status"
        const val FIELD_RESPONSE = "response"
        const val FIELD_IP = "ip"
        const val FIELD_BALANCE = "balance"
        const val FIELD_LIFETIME_BALANCE = "lifetimeBalance"
        const val FIELD_ID = "id"
        const val FIELD_ITEM = "item"
        const val FIELD_ITEM_IMAGE_URL = "itemImageURL"
        const val FIELD_EXPIRATION_DATE = "expirationDate"
        const val FIELD_QUANTITY = "quantity"
        const val FIELD_AVAILABLE_PRIZE_IDS = "availablePrizeIds"

        const val MASKED_VALUE = "***"
    }
}
