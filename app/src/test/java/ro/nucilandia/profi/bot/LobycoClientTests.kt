package ro.nucilandia.profi.bot

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.lobyco.LobycoClient
import ro.nucilandia.profi.bot.network.ApiException
import java.util.Base64

/**
 * Verifies the Lobyco authorisation chain and the loyalty request contract.
 *
 * The chain is the most failure-prone part of the workflow, because it depends on the exact
 * sequence of redirects and on the session cookie that the identity provider issues.
 */
class LobycoClientTests {

    private val requester = FakeHttpRequester()
    private val client = LobycoClient(requester)

    @Test
    fun `authentication follows the challenge, the credentials, the redirect chain and the token`() {
        planSuccessfulAuthentication()

        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)

        assertTrue(client.isAuthenticated)
        // The callback carries the code, so it is resolved rather than requested.
        assertEquals(4, requester.requests.size)

        assertEquals("GET", requester.requests[0].method)
        assertTrue(requester.requests[0].url.startsWith(AUTHORIZATION_URL))
        assertTrue(requester.requests[0].url.contains("response_type=code"))
        assertTrue(requester.requests[0].url.contains("client_id=mobile-app"))

        assertEquals("POST", requester.requests[1].method)
        assertEquals(LOGIN_FORM_URL, requester.requests[1].url.substringBefore('?'))
        assertTrue(requester.requests[1].url.contains("login_challenge=$LOGIN_CHALLENGE"))
        assertTrue(requester.requests[1].body.contains(LOGIN_IDENTIFIER))

        assertEquals("POST", requester.requests[3].method)
        assertEquals(TOKEN_URL, requester.requests[3].url)
        assertTrue(requester.requests[3].body.contains("grant_type=authorization_code"))
        assertTrue(requester.requests[3].body.contains("code=$AUTHORIZATION_CODE"))
    }

    @Test
    fun `authentication stops at the application callback instead of requesting it`() {
        planSuccessfulAuthentication()

        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)

        // The callback carries the code, so it is resolved rather than requested. Following it
        // would attempt to resolve the mobile-app host, which does not exist.
        val requestedUrls = requester.requests.map { request -> request.url }

        assertFalse(requestedUrls.any { url -> url.startsWith(APP_CALLBACK) })
    }

    @Test
    fun `authentication fails when the identity provider returns an error at the callback`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?error=request_forbidden")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        assertFalse(client.isAuthenticated)
    }

    @Test
    fun `authentication fails when the credentials are rejected`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planResponse(400, """{"name":"InvalidRequestModel"}""")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals("AUTHENTICATION_FAILURE", (failure as ApiException).errorCode)
    }

    @Test
    fun `authentication fails when no login challenge is returned`() {
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/ui/login")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
    }

    @Test
    fun `authentication fails when the token response has no access token`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson("""{"token_type":"Bearer"}""")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        assertFalse(client.isAuthenticated)
    }

    @Test
    fun `an authorised request carries the bearer token`() {        authenticate()
        requester.planJson("""{"availableBalance":{"currency":"LEI","value":13.92}}""")

        client.getAvailableBalance()

        val request = requester.lastRequest

        assertEquals("GET", request.method)
        assertEquals("Bearer $ACCESS_TOKEN", request.headers["Authorization"])
        assertTrue(request.url.contains("includeAvailableBalance=true"))
    }

    @Test
    fun `the available balance is read from the monetary value`() {
        authenticate()
        requester.planJson("""{"availableBalance":{"currency":"LEI","value":13.92}}""")

        assertEquals(13.92, client.getAvailableBalance(), 0.0)
    }

    @Test
    fun `a missing balance is reported as zero`() {
        authenticate()
        requester.planJson("""{"isActive":true}""")

        assertEquals(0.0, client.getAvailableBalance(), 0.0)
    }

    @Test
    fun `the lifetime balance is read from the total amount`() {
        authenticate()
        requester.planJson("""{"totalAmount":{"currency":"LEI","value":56.75}}""")

        assertEquals(56.75, client.getLifetimeBalance(), 0.0)
    }

    @Test
    fun `the current game is parsed as a single object`() {
        authenticate()
        requester.planJson("""{"gameId":1490,"gameType":"withLogistic","allowedAttempts":1}""")

        val game = client.getCurrentGame()

        assertEquals(1490L, game?.gameId)
        assertEquals("withLogistic", game?.gameType)
        assertEquals("$GAMES_URL/current", requester.lastRequest.url)
    }

    @Test
    fun `the current game is parsed as a list`() {
        authenticate()
        requester.planJson(
            """[{"gameId":1490,"gameType":"withLogistic","allowedAttempts":1,"tags":[]}]"""
        )

        val game = client.getCurrentGame()

        assertEquals(1490L, game?.gameId)
        assertEquals("withLogistic", game?.gameType)
    }

    @Test
    fun `a list without a game means no game is available`() {
        authenticate()
        requester.planJson("[]")

        assertNull(client.getCurrentGame())
    }

    @Test
    fun `no content means no game is available`() {
        authenticate()
        requester.planResponse(204)

        assertNull(client.getCurrentGame())
    }

    @Test
    fun `an empty body means no game is available`() {
        authenticate()
        requester.planResponse(200, "")

        assertNull(client.getCurrentGame())
    }

    @Test
    fun `a won game reports the win and follows the redirect`() {
        authenticate()
        requester.planJson(
            "{\"gameUrl\":\"https://gameplay.profi.lobyco.net/2808-03092026-cafea?win=true" +
                "\u0026redirectUrl=https%3A%2F%2Fmobile-app%2Fgame-complete%3FsessionId%3Dabc\"}"
        )
        requester.planResponse(200, "")

        val outcome = client.startGame(
            ro.nucilandia.profi.bot.lobyco.dto.Game(gameId = 1490)
        )

        assertTrue(outcome?.isWon == true)
        assertEquals("POST", requester.lastRequest.method)
        assertTrue(requester.lastRequest.url.startsWith("https://mobile-app/game-complete"))
    }

    @Test
    fun `a lost game reports no win`() {
        authenticate()
        requester.planJson(
            "{\"gameUrl\":\"https://gameplay.profi.lobyco.net/2808-03092026-cafea?win=false" +
                "\u0026redirectUrl=https%3A%2F%2Fmobile-app%2Fgame-complete\"}"
        )
        requester.planResponse(200, "")

        val outcome = client.startGame(
            ro.nucilandia.profi.bot.lobyco.dto.Game(gameId = 1490)
        )

        assertFalse(outcome?.isWon ?: true)
    }

    @Test
    fun `the coupons request returns the coupon list`() {
        authenticate()
        requester.planJson(
            "{\"coupons\":[{\"couponId\":\"v_1\",\"campaignType\":\"game\"," +
                "\"campaignContent\":{\"title\":\"Nescafe 200 g\"}," +
                "\"validTo\":\"2026-11-20T22:59:00+02:00\",\"redemptionLimit\":1," +
                "\"isRedeemed\":false}]}"
        )

        val coupons = client.getCoupons()

        assertEquals(1, coupons.size)
        assertEquals("v_1", coupons.first().couponId)
        assertEquals("Nescafe 200 g", coupons.first().campaignContent?.title)
    }

    @Test
    fun `coupon activation posts an empty body rather than no body`() {
        authenticate()
        requester.planResponse(200, "")

        client.activateCoupon("v_1")

        val request = requester.lastRequest

        // OkHttp rejects a null body for POST, which previously made every activation fail.
        assertEquals("POST", request.method)
        assertEquals("$COUPONS_URL/v_1/activate", request.url)
        assertEquals("", request.body)
    }

    @Test
    fun `collectible card activation puts the activity identifier`() {
        authenticate()
        requester.planJson("""{"isActive":true}""")

        val activated = client.activateCollectibleCard("activity-1")

        val request = requester.lastRequest

        assertTrue(activated)
        assertEquals("PUT", request.method)
        assertEquals("$CARDS_URL/activity-1/activate", request.url)
    }

    @Test
    fun `an inactive card response reports that activation failed`() {
        authenticate()
        requester.planJson("""{"isActive":false}""")

        assertFalse(client.activateCollectibleCard("activity-1"))
    }

    @Test
    fun `the check-in scan posts the QR code and returns the payment location`() {
        authenticate()
        requester.planJson("""{"paymentLocation":"loc-12345"}""")

        val outcome = client.scanQrCode(QR_CODE)

        val request = requester.lastRequest

        assertEquals("POST", request.method)
        assertEquals(CHECK_IN_URL, request.url)
        assertEquals("""{"qrCode":"$QR_CODE"}""", request.body)
        assertEquals(200, outcome.statusCode)
        assertEquals("loc-12345", outcome.response.paymentLocation)
    }

    @Test
    fun `a rejected scan still returns the parsed response and the status code`() {
        authenticate()
        requester.planResponse(
            400,
            """{"message":"Invalid","messageTitle":"Error","messageBody":"The QR code is invalid"}"""
        )

        val outcome = client.scanQrCode(QR_CODE)

        assertEquals(400, outcome.statusCode)
        assertEquals("Invalid / Error / The QR code is invalid", outcome.response.responseText)
    }

    @Test
    fun `the check-in state is polled with the payment location`() {
        authenticate()
        requester.planJson("""{"messageTitle":"Paying with the app?","messageBody":"Let the cashier know"}""")

        val outcome = client.getCheckInState("loc-12345")

        assertEquals("GET", requester.lastRequest.method)
        assertEquals("$CHECK_IN_URL/state?paymentLocation=loc-12345", requester.lastRequest.url)
        assertEquals(200, outcome.statusCode)
        assertTrue(outcome.response.responseText.contains("Paying with the app?"))
    }

    @Test
    fun `a partial check-in response does not store null literals`() {
        authenticate()
        requester.planJson("""{"message":"PaymentLocation has been locked by another member"}""")

        val outcome = client.getCheckInState("loc-12345")

        assertEquals(
            "PaymentLocation has been locked by another member /  / ",
            outcome.response.responseText
        )
        assertFalse(outcome.response.responseText.contains("null"))
    }

    @Test
    fun `an authorised request without a token is rejected before any call`() {
        val failure = runCatching { client.getAvailableBalance() }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(0, requester.requests.size)
    }

    @Test
    fun `clearing the authentication discards the token`() {
        authenticate()

        client.clearAuthentication()

        assertFalse(client.isAuthenticated)
    }

    private fun authenticate() {
        planSuccessfulAuthentication()
        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)
    }

    private fun planSuccessfulAuthentication() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson("""{"access_token":"$ACCESS_TOKEN","token_type":"Bearer","expires_in":3600}""")
    }

    private companion object {
        const val LOGIN_IDENTIFIER = "bicajeanu_horia@yahoo.ro"
        const val ACCOUNT_PASSWORD = "6a3q2y978G7ELa68498538Ep"
        const val LOGIN_CHALLENGE = "8V3eeXEfJIJXhkzys0qufIzzVqDadG0Q"
        const val AUTHORIZATION_CODE = "20b0f9d8-7c1e-4a6f-9c1e-4b3f1f0f2a11"
        const val ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.payload.signature"

        const val AUTHORIZATION_URL = "https://auth.profi.lobyco.net/oauth2/auth"
        const val TOKEN_URL = "https://auth.profi.lobyco.net/oauth2/token"
        const val LOGIN_UI = "https://idp.profi.lobyco.net/ui/login"
        const val LOGIN_FORM_URL = "https://idp.profi.lobyco.net/api/web/v1/session"
        const val APP_CALLBACK = "https://mobile-app/auth-redirect"
        const val CHECK_IN_URL = "https://api.profi.lobyco.net/payment/mobile-app/v1/checkin"
        const val GAMES_URL = "https://api.profi.lobyco.net/game/mobile-app/v1/games"
        const val COUPONS_URL =
            "https://api.profi.lobyco.net/integration-product-price/mobile-app/v2/coupons"
        const val CARDS_URL = "https://api.profi.lobyco.net/challenge/mobile-app/v3/cards"

        const val QR_CODE = "2206827229657"
    }
}
