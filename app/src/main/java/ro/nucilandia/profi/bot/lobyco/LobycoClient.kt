package ro.nucilandia.profi.bot.lobyco

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import ro.nucilandia.profi.bot.lobyco.dto.BonusAccountResponse
import ro.nucilandia.profi.bot.lobyco.dto.BonusStatisticsResponse
import ro.nucilandia.profi.bot.lobyco.dto.CardActivationResponse
import ro.nucilandia.profi.bot.lobyco.dto.CheckInScanResponse
import ro.nucilandia.profi.bot.lobyco.dto.CheckInStateResponse
import ro.nucilandia.profi.bot.lobyco.dto.CollectibleCard
import ro.nucilandia.profi.bot.lobyco.dto.Coupon
import ro.nucilandia.profi.bot.lobyco.dto.CouponsResponse
import ro.nucilandia.profi.bot.lobyco.dto.Game
import ro.nucilandia.profi.bot.lobyco.dto.LoginResponse
import ro.nucilandia.profi.bot.lobyco.dto.MemberProfile
import ro.nucilandia.profi.bot.lobyco.dto.StartGameResponse
import ro.nucilandia.profi.bot.lobyco.dto.TokenResponse
import ro.nucilandia.profi.bot.network.ApiException
import ro.nucilandia.profi.bot.network.HttpResult
import ro.nucilandia.profi.bot.network.HttpRequester

/**
 * Client for the Lobyco identity provider and the Profi mobile-application APIs.
 *
 * Authentication follows the OAuth 2.0 authorization-code flow used by the official mobile
 * application:
 * 1. `GET /oauth2/auth` returns the identity provider login page and its `login_challenge`.
 * 2. `POST /api/web/v1/session?login_challenge=...` exchanges the credentials for a redirect URL.
 * 3. The redirect chain is followed without automatic redirect handling until the callback
 *    carries the authorization code.
 * 4. `POST /oauth2/token` exchanges the code for an access token.
 *
 * The access token is then used for the profile, balance, statistics, check-in, game, coupon,
 * and collectible-card operations, which reproduce the reference `profi-bot` workflow.
 */
class LobycoClient(
    private val transport: HttpRequester,
    private val gson: Gson = Gson(),
    private val onSessionInvalidated: () -> Unit = {}
) {

    /** Bearer token used for authorised API calls. */
    var accessToken: String? = null
        private set

    /** Expiry of [accessToken] in milliseconds since the epoch, or `0` when it was not stated. */
    var accessTokenExpiresAtMillis: Long = 0L
        private set

    /** Whether the client holds a token. */
    val isAuthenticated: Boolean
        get() = !accessToken.isNullOrBlank()

    /**
     * Authenticates against the identity provider.
     *
     * @param loginIdentifier Account email address or phone number.
     * @param password Account password.
     * @throws ApiException When the credentials are rejected or the flow cannot be completed.
     */
    fun authenticate(loginIdentifier: String, password: String) {
        val loginChallenge = requestLoginChallenge()
        val redirectTo = submitCredentials(loginChallenge, loginIdentifier, password)
        val authorizationCode = followAuthorizationChain(redirectTo)
        val token = exchangeAuthorizationCode(authorizationCode)

        accessToken = token.accessToken
        accessTokenExpiresAtMillis = resolveExpiryMillis(token.expiresInSeconds)
    }

    /**
     * Adopts a session that was cached by a previous run, so that the account is not
     * authenticated again on every workflow.
     *
     * @param token The cached access token.
     * @throws ApiException When the token is blank.
     */
    fun restoreAuthentication(token: String, expiresAtMillis: Long = 0L) {
        if (token.isBlank()) {
            throw ApiException("The cached session does not contain an access token.")
        }

        accessToken = token
        accessTokenExpiresAtMillis = expiresAtMillis
    }

    /** Clears the token held by the client. */
    fun clearAuthentication() {
        accessToken = null
        accessTokenExpiresAtMillis = 0L
    }

    /**
     * Retrieves the member profile, which also verifies that the token is still accepted.
     *
     * @return The member profile.
     * @throws ApiException When the request fails or the token is rejected.
     */
    fun getProfile(): MemberProfile =
        getAuthorised("$MEMBER_BASE_URL/members", "The profile request")

    /**
     * Retrieves the available balance.
     *
     * @return The available balance in RON.
     * @throws ApiException When the request fails.
     */
    fun getAvailableBalance(): Double {
        val url = "$BONUS_BASE_URL/account" +
            "?includeAvailableBalance=true&includeReservedBalance=false&includeExpiringBalance=false"

        return getAuthorised<BonusAccountResponse>(url, "The balance request")
            .availableBalance
            ?.value
            ?: 0.0
    }

    /**
     * Retrieves the lifetime bonus total.
     *
     * @return The lifetime bonus in RON.
     * @throws ApiException When the request fails.
     */
    fun getLifetimeBalance(): Double =
        getAuthorised<BonusStatisticsResponse>("$BONUS_BASE_URL/statistics", "The statistics request")
            .totalAmount
            ?.value
            ?: 0.0

    /**
     * Retrieves the coupons, which describe both promotions and prizes.
     *
     * @return The coupons of the member.
     * @throws ApiException When the request fails.
     */
    fun getCoupons(): List<Coupon> =
        getAuthorised<CouponsResponse>(COUPONS_BASE_URL, "The coupons request").coupons

    /**
     * Activates a coupon that was issued to the member.
     *
     * @param couponIdentifier Identifier of the coupon.
     * @return Whether the activation was accepted.
     */
    fun activateCoupon(couponIdentifier: String): Boolean =
        postAuthorised(
            "$COUPONS_BASE_URL/${encodePathSegment(couponIdentifier)}/activate",
            "The coupon activation request"
        ).isSuccessful

    /**
     * Retrieves the collectible cards of the member.
     *
     * @return The collectible cards.
     * @throws ApiException When the request fails.
     */
    fun getCollectibleCards(): List<CollectibleCard> =
        getAuthorised("$CARDS_BASE_URL", "The collectible cards request")

    /**
     * Activates a collectible card.
     *
     * @param activityIdentifier Identifier of the card activity.
     * @return Whether the card reports as active after the call.
     */
    fun activateCollectibleCard(activityIdentifier: String): Boolean {
        val response = putAuthorised(
            "$CARDS_BASE_URL/${encodePathSegment(activityIdentifier)}/activate",
            "The collectible card activation request"
        )

        if (!response.isSuccessful) {
            return false
        }

        return runCatching {
            deserialise<CardActivationResponse>(response.body, "The collectible card activation request")
                .isActive
        }.getOrDefault(false)
    }

    /**
     * Retrieves the game that is available today.
     *
     * The endpoint returns a single game object, or HTTP 204 when no game is available. A
     * successful response with an empty body is also treated as "no game" rather than as an
     * error, because the endpoint has been observed to answer that way.
     *
     * @return The available game, or `null` when no game is available.
     * @throws ApiException When the request fails.
     */
    fun getCurrentGame(): Game? {
        val response = executeAuthorised("$GAMES_BASE_URL/current", "GET", "The current game request")

        if (response.statusCode == NO_CONTENT_STATUS || response.body.isBlank()) {
            return null
        }

        return deserialiseCurrentGame(response.body)
    }

    /**
     * Parses the current-game response into the single game that the workflow plays.
     *
     * The documented response is a list that holds the available game, while the live server has
     * also returned a single object. Both shapes are accepted so that the game step plays the game
     * on either shape instead of failing to parse it, which previously made every run report that
     * the game could not be played. A list without a game is treated as no game being available.
     *
     * @param body The response body.
     * @return The available game, or `null` when the body holds no game.
     */
    private fun deserialiseCurrentGame(body: String): Game? {
        val element = runCatching { JsonParser.parseString(body) }.getOrNull() ?: return null

        val gameElement = when {
            element.isJsonArray -> element.asJsonArray.firstOrNull { it.isJsonObject }
            element.isJsonObject -> element
            else -> null
        } ?: return null

        return deserialise<Game>(gameElement.toString(), "The current game request")
    }

    /**
     * Starts a game and resolves whether a prize was won.
     *
     * @param game The game to start.
     * @return The outcome of the attempt, or `null` when the game cannot be started.
     * @throws ApiException When the request fails.
     */
    fun startGame(game: Game): GameOutcome? {
        val response = postAuthorised(
            "$GAMES_BASE_URL/${game.gameId}/start",
            "The game start request"
        )

        if (!response.isSuccessful) {
            return null
        }

        val startResponse = deserialise<StartGameResponse>(response.body, "The game start request")
        val gameUrl = startResponse.gameUrl ?: return null
        val parameters = parseQueryParameters(gameUrl)
        val isWon = parameters[GAME_WIN_PARAMETER] == "true"
        val redirectUrl = parameters[GAME_REDIRECT_PARAMETER]

        if (!redirectUrl.isNullOrBlank()) {
            postAuthorised(redirectUrl, "The game completion request", acceptErrorStatus = true)
        }

        return GameOutcome(isWon = isWon, gameUrl = gameUrl)
    }

    /**
     * Scans a QR code to initiate a check-in.
     *
     * @param qrCodeIdentifier Identifier of the QR code.
     * @return The scan outcome, which carries the payment location on success and the HTTP
     * status code that the bot server records for the attempt.
     * @throws ApiException When the request fails.
     */
    fun scanQrCode(qrCodeIdentifier: String): CheckInScanOutcome {
        val payload = "{${'"'}qrCode${'"'}:${'"'}${escapeJson(qrCodeIdentifier)}${'"'}}"
        val response = postAuthorised(
            CHECKIN_URL,
            "The check-in scan request",
            body = payload.toRequestBody(JSON_MEDIA_TYPE),
            acceptErrorStatus = true
        )

        return CheckInScanOutcome(
            statusCode = response.statusCode,
            response = deserialise(response.body, "The check-in scan request")
        )
    }

    /**
     * Retrieves the state of an initiated check-in.
     *
     * @param paymentLocation Payment location returned by the scan.
     * @return The check-in state outcome, which carries the HTTP status code that the bot server
     * records for the attempt.
     * @throws ApiException When the request fails.
     */
    fun getCheckInState(paymentLocation: String): CheckInStateOutcome {
        val url = "$CHECKIN_URL/state?paymentLocation=${encodeQueryValue(paymentLocation)}"
        val response = executeAuthorised(
            url,
            "GET",
            "The check-in state request",
            acceptErrorStatus = true
        )

        return CheckInStateOutcome(
            statusCode = response.statusCode,
            response = deserialise(response.body, "The check-in state request")
        )
    }

    private fun requestLoginChallenge(): String {
        val url = "$OAUTH2_BASE_URL/auth" +
            "?response_type=code" +
            "&client_id=${encodeQueryValue(CLIENT_ID)}" +
            "&redirect_uri=${encodeQueryValue(REDIRECT_URI)}" +
            "&scope=${encodeQueryValue(SCOPE)}" +
            "&state=${generateRandomString(STATE_LENGTH)}" +
            "&nonce=${generateRandomString(NONCE_LENGTH)}" +
            "&audience=${encodeQueryValue(AUDIENCE)}"

        val response = transport.execute(url, "GET")
        val loginChallenge = extractQueryParameter(response.finalUrl, LOGIN_CHALLENGE_PARAMETER)

        return loginChallenge
            ?: throw ApiException("The identity provider did not return a login challenge.")
    }

    private fun submitCredentials(
        loginChallenge: String,
        loginIdentifier: String,
        password: String
    ): String {
        val payload = "{\"username\":\"${escapeJson(loginIdentifier)}\"," +
            "\"password\":\"${escapeJson(password)}\",\"rememberMe\":false}"
        val url = "$LOGIN_FORM_URL?login_challenge=${encodeQueryValue(loginChallenge)}"

        val response = transport.execute(
            url,
            "POST",
            headers = mapOf("Content-Type" to "application/json; charset=utf-8"),
            body = payload.toRequestBody(JSON_MEDIA_TYPE)
        )

        if (!response.isSuccessful) {
            throw ApiException(
                "The account credentials were rejected.",
                statusCode = response.statusCode,
                errorCode = "AUTHENTICATION_FAILURE"
            )
        }

        return deserialise<LoginResponse>(response.body, "The login request").redirectTo
            ?: throw ApiException("The identity provider did not return a login redirect.")
    }

    private fun followAuthorizationChain(initialUrl: String): String {
        var currentUrl = initialUrl

        for (attempt in 1..MAXIMUM_REDIRECT_HOPS) {
            val authorizationCode = extractQueryParameter(currentUrl, AUTHORIZATION_CODE_PARAMETER)

            if (!authorizationCode.isNullOrBlank()) {
                return authorizationCode
            }

            if (isApplicationCallback(currentUrl)) {
                throw ApiException("The identity provider rejected the credentials.")
            }

            val response = transport.execute(currentUrl, "GET", followRedirects = false)
            val nextUrl = response.location

            if (nextUrl.isNullOrBlank()) {
                throw ApiException("The authorisation chain ended without an authorisation code.")
            }

            currentUrl = resolveUrl(currentUrl, nextUrl)
        }

        throw ApiException("The authorisation chain exceeded $MAXIMUM_REDIRECT_HOPS redirects.")
    }

    private fun isApplicationCallback(url: String): Boolean {
        val queryParameters = parseQueryParameters(url)

        return url.startsWith(CALLBACK_PREFIX) || queryParameters.containsKey("error")
    }

    private fun exchangeAuthorizationCode(authorizationCode: String): TokenResponse {
        val formBody = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", authorizationCode)
            .add("client_id", CLIENT_ID)
            .add("redirect_uri", REDIRECT_URI)
            .build()

        val response = transport.execute(
            "$OAUTH2_BASE_URL/token",
            "POST",
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body = formBody
        )

        if (!response.isSuccessful) {
            throw ApiException(
                "The token exchange failed with HTTP ${response.statusCode}.",
                statusCode = response.statusCode
            )
        }

        val token = deserialise<TokenResponse>(response.body, "The token request")

        if (token.accessToken.isBlank()) {
            throw ApiException("The token response did not contain an access token.")
        }

        return token
    }

    private inline fun <reified TResponse> getAuthorised(
        url: String,
        operation: String,
        acceptErrorStatus: Boolean = false
    ): TResponse {
        val response = executeAuthorised(url, "GET", operation, acceptErrorStatus = acceptErrorStatus)

        return deserialise(response.body, operation)
    }

    private fun executeAuthorised(
        url: String,
        method: String,
        operation: String,
        body: okhttp3.RequestBody? = null,
        acceptErrorStatus: Boolean = false
    ): HttpResult {
        val token = accessToken
            ?: throw ApiException("$operation requires an authenticated session.")

        val response = transport.execute(
            url,
            method,
            headers = mapOf("Authorization" to "Bearer $token"),
            body = body
        )

        if (isSessionRejection(response.statusCode)) {
            discardRejectedSession(operation, response.statusCode)
        }

        if (!response.isSuccessful && !acceptErrorStatus) {
            throw ApiException(
                "$operation failed with HTTP ${response.statusCode}.",
                statusCode = response.statusCode
            )
        }

        return response
    }

    /**
     * Whether a status code means that the access token is no longer accepted.
     *
     * @param statusCode The response status code.
     * @return `true` when the session has expired or was revoked.
     */
    private fun isSessionRejection(statusCode: Int): Boolean =
        statusCode == UNAUTHORISED_STATUS || statusCode == FORBIDDEN_STATUS

    /**
     * Discards a session that the API rejected and reports it, so that the cache is invalidated
     * and the next attempt authenticates again instead of repeating the same rejected token.
     *
     * @param operation The operation whose request was rejected.
     * @param statusCode The response status code.
     */
    private fun discardRejectedSession(operation: String, statusCode: Int) {
        android.util.Log.w(
            TAG,
            "$operation was rejected with HTTP $statusCode, so the cached session is invalidated."
        )

        clearAuthentication()
        onSessionInvalidated()
    }

    private fun postAuthorised(
        url: String,
        operation: String,
        body: okhttp3.RequestBody? = null,
        acceptErrorStatus: Boolean = false
    ): HttpResult = executeAuthorised(
        url,
        "POST",
        operation,
        body = body,
        acceptErrorStatus = acceptErrorStatus
    )

    private fun putAuthorised(url: String, operation: String): HttpResult =
        executeAuthorised(url, "PUT", operation, acceptErrorStatus = true)

    private inline fun <reified TResponse> deserialise(body: String, operation: String): TResponse {
        try {
            return gson.fromJson(body, object : TypeToken<TResponse>() {}.type)
        } catch (exception: RuntimeException) {
            throw ApiException("$operation returned an unexpected response.", cause = exception)
        }
    }

    private fun parseQueryParameters(url: String): Map<String, String> {
        val query = url.substringAfter('?', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() }
            ?: return emptyMap()

        return query.split('&')
            .mapNotNull { pair ->
                val separatorIndex = pair.indexOf('=')

                if (separatorIndex <= 0) {
                    null
                } else {
                    val name = java.net.URLDecoder.decode(pair.substring(0, separatorIndex), Charsets.UTF_8.name())
                    val value = java.net.URLDecoder.decode(pair.substring(separatorIndex + 1), Charsets.UTF_8.name())

                    name to value
                }
            }
            .toMap()
    }

    private fun extractQueryParameter(url: String, parameterName: String): String? =
        parseQueryParameters(url)[parameterName]

    private fun resolveUrl(baseUrl: String, reference: String): String {
        if (reference.startsWith("http://") || reference.startsWith("https://")) {
            return reference
        }

        val base = java.net.URI(baseUrl)

        return base.resolve(reference).toString()
    }

    private fun generateRandomString(length: Int): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~"

        return (1..length).map { alphabet.random() }.joinToString(separator = "")
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun encodePathSegment(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun encodeQueryValue(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    private companion object {
        const val OAUTH2_BASE_URL = "https://auth.profi.lobyco.net/oauth2"
        const val LOGIN_FORM_URL = "https://idp.profi.lobyco.net/api/web/v1/session"
        const val MEMBER_BASE_URL = "https://api.profi.lobyco.net/member/mobile-app/v1"
        const val BONUS_BASE_URL = "https://api.profi.lobyco.net/bonus/mobile-app/v1"
        const val GAMES_BASE_URL = "https://api.profi.lobyco.net/game/mobile-app/v1/games"
        const val CARDS_BASE_URL = "https://api.profi.lobyco.net/challenge/mobile-app/v3/cards"
        const val COUPONS_BASE_URL =
            "https://api.profi.lobyco.net/integration-product-price/mobile-app/v2/coupons"
        const val CHECKIN_URL = "https://api.profi.lobyco.net/payment/mobile-app/v1/checkin"

        const val CLIENT_ID = "mobile-app"
        const val REDIRECT_URI = "https://mobile-app/auth-redirect"
        const val CALLBACK_PREFIX = "https://mobile-app/"
        const val SCOPE = "profile bonus checkin offline_access openid"
        const val AUDIENCE = "https://idp.profi.lobyco.net" +
            " https://api.profi.lobyco.net/bonus" +
            " https://api.profi.lobyco.net/push" +
            " https://api.profi.lobyco.net/payment" +
            " https://api.profi.lobyco.net/game" +
            " https://api.profi.lobyco.net/member" +
            " https://api.profi.lobyco.net/promotion"

        const val LOGIN_CHALLENGE_PARAMETER = "login_challenge"
        const val AUTHORIZATION_CODE_PARAMETER = "code"
        const val GAME_WIN_PARAMETER = "win"
        const val GAME_REDIRECT_PARAMETER = "redirectUrl"

        const val STATE_LENGTH = 14
        const val NONCE_LENGTH = 32
        const val MAXIMUM_REDIRECT_HOPS = 5
        const val NO_CONTENT_STATUS = 204
        const val UNAUTHORISED_STATUS = 401
        const val FORBIDDEN_STATUS = 403

        const val TAG = "LobycoClient"

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Converts the lifetime of a token into an absolute expiry time.
         *
         * @param expiresInSeconds The lifetime stated by the identity provider.
         * @return The expiry time in milliseconds since the epoch, or `0` when no lifetime was
         * stated.
         */
        private fun resolveExpiryMillis(expiresInSeconds: Long): Long {
            if (expiresInSeconds <= 0L) {
                return 0L
            }

            return System.currentTimeMillis() + expiresInSeconds * MILLIS_PER_SECOND
        }

        private const val MILLIS_PER_SECOND = 1000L
    }
}

/**
 * Result of a game attempt.
 *
 * @param isWon Whether the attempt won a prize.
 * @param gameUrl The game URL, which carries the prize title for won games.
 */
data class GameOutcome(
    val isWon: Boolean,
    val gameUrl: String
)

/**
 * Outcome of a check-in scan.
 *
 * @param statusCode The HTTP status code of the scan response.
 * @param response The parsed scan response.
 */
data class CheckInScanOutcome(
    val statusCode: Int,
    val response: CheckInScanResponse
)

/**
 * Outcome of a check-in state request.
 *
 * @param statusCode The HTTP status code of the state response.
 * @param response The parsed state response.
 */
data class CheckInStateOutcome(
    val statusCode: Int,
    val response: CheckInStateResponse
)