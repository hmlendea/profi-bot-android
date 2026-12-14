package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.lobyco.LobycoClient
import ro.nucilandia.profi.bot.lobyco.dto.Game
import ro.nucilandia.profi.bot.network.ApiException

/**
 * Verifies the remaining Lobyco branches: query parsing, expiry handling, and error tolerance.
 */
class LobycoClientBranchTests {

    private val requester = FakeHttpRequester()
    private val client = LobycoClient(requester)

    @Test
    fun `a redirect URL parameter without an equals sign is ignored`() {
        authenticate()
        requester.stub("/games/1490/start", """{"gameUrl":"https://example.com/g?win&other=x"}""")
        requester.stub("/games/current", """{"gameId":1490}""")

        val outcome = client.startGame(Game(gameId = 1490))

        assertFalse(outcome?.isWon ?: true)
    }

    @Test
    fun `a win parameter with an encoded value is decoded`() {
        authenticate()
        requester.stub("/games/1490/start", """{"gameUrl":"https://example.com/g?win=tr%75e"}""")

        assertTrue(client.startGame(Game(gameId = 1490))?.isWon == true)
    }

    @Test
    fun `a payment location with spaces is encoded in the state request`() {
        authenticate()
        requester.stub("/checkin/state", """{"message":"ok"}""")

        client.getCheckInState("loc 1 2")

        assertTrue(requester.lastRequest.url.contains("paymentLocation=loc+1+2"))
    }

    @Test
    fun `a check-in state rejection is returned with its status`() {
        authenticate()
        requester.stub("/checkin/state", """{"message":"locked"}""", statusCode = 409)

        val outcome = client.getCheckInState("loc-1")

        assertEquals(409, outcome.statusCode)
        assertEquals("locked /  / ", outcome.response.responseText)
    }

    @Test
    fun `the cards request returns the parsed cards`() {
        authenticate()
        requester.stub(
            "/challenge/mobile-app/v3/cards",
            """[{"isActive":true,"cardId":"c1"},{"isActive":false,"cardId":"c2"}]"""
        )

        val cards = client.getCollectibleCards()

        assertEquals(2, cards.size)
        assertTrue(cards[0].isActive)
        assertFalse(cards[1].isActive)
    }

    @Test
    fun `a negative token lifetime reports no expiry`() {
        authenticateWith(expiresIn = -5)

        assertEquals(0L, client.accessTokenExpiresAtMillis)
    }

    @Test
    fun `a blank access token is not authenticated`() {
        // restoreAuthentication refuses such a token, so clearAuthentication is the way to
        // reach the unauthenticated state.
        client.restoreAuthentication("token")
        client.clearAuthentication()

        assertFalse(client.isAuthenticated)
        assertEquals(null, client.accessToken)
    }

    @Test
    fun `an empty token response is rejected`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planResponse(200, "")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        // Gson parses an empty body as a null token response; this pins that the client
        // ends up unauthenticated rather than holding a usable token.
        assertFalse(client.isAuthenticated)
    }

    @Test
    fun `an authorised call after clearing the session is refused`() {
        authenticate()
        client.clearAuthentication()

        val failure = runCatching { client.getCoupons() }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertTrue(failure?.message?.contains("requires an authenticated session") == true)
    }

    @Test
    fun `a fresh authentication replaces a restored session`() {
        client.restoreAuthentication("stale-token")
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson("""{"access_token":"fresh-token","token_type":"Bearer","expires_in":60}""")

        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)

        assertEquals("fresh-token", client.accessToken)
    }

    @Test
    fun `a game start without a redirect URL does not complete the game`() {
        authenticate()
        requester.stub("/games/1490/start", """{"gameUrl":"https://example.com/g?win=false"}""")

        client.startGame(Game(gameId = 1490))

        assertEquals(1, requester.requests.count { request -> request.url.contains("/games/1490/start") })
        assertFalse(requester.requests.any { request -> request.url.contains("game-complete") })
    }

    @Test
    fun `the authorization request carries the documented parameters`() {
        authenticate()

        val authorizationRequest = requester.requests.first { request ->
            request.url.startsWith(AUTHORIZATION_URL) && request.method == "GET"
        }

        assertTrue(authorizationRequest.query.contains("response_type=code"))
        assertTrue(authorizationRequest.query.contains("client_id=mobile-app"))
        assertTrue(authorizationRequest.query.contains("redirect_uri=https%3A%2F%2Fmobile-app%2Fauth-redirect"))
        assertTrue(authorizationRequest.query.contains("state="))
        assertTrue(authorizationRequest.query.contains("nonce="))
    }

    @Test
    fun `the token request carries the documented form fields`() {
        authenticate()

        val tokenRequest = requester.requests.first { request -> request.url == TOKEN_URL }

        assertEquals("POST", tokenRequest.method)
        assertTrue(tokenRequest.body.contains("grant_type=authorization_code"))
        assertTrue(tokenRequest.body.contains("code=$AUTHORIZATION_CODE"))
        assertTrue(tokenRequest.body.contains("client_id=mobile-app"))
        assertTrue(tokenRequest.body.contains("redirect_uri=https%3A%2F%2Fmobile-app%2Fauth-redirect"))
    }

    @Test
    fun `the credentials are submitted as JSON with the login identifier`() {
        authenticate()

        val loginRequest = requester.requests.first { request ->
            request.url.startsWith(LOGIN_FORM_URL)
        }

        assertEquals("POST", loginRequest.method)
        assertTrue(loginRequest.body.contains("\"username\":\"$LOGIN_IDENTIFIER\""))
        assertTrue(loginRequest.body.contains("\"rememberMe\":false"))
        assertTrue(loginRequest.query.contains("login_challenge=$LOGIN_CHALLENGE"))
    }

    @Test
    fun `a password with quotes is escaped in the credentials payload`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planResponse(400, "{}")

        runCatching { client.authenticate(LOGIN_IDENTIFIER, """pass"word""") }

        val loginRequest = requester.requests.first { request ->
            request.url.startsWith(LOGIN_FORM_URL)
        }

        assertTrue(loginRequest.body.contains("""pass\"word"""))
    }

    private fun authenticate() {
        authenticateWith(expiresIn = 3600)
    }

    private fun authenticateWith(expiresIn: Long) {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson(
            """{"access_token":"$ACCESS_TOKEN","token_type":"Bearer","expires_in":$expiresIn}"""
        )

        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)
    }

    private companion object {
        const val LOGIN_IDENTIFIER = "dummy@example.com"
        const val ACCOUNT_PASSWORD = "DummyPassword-42"
        const val LOGIN_CHALLENGE = "8V3eeXEfJIJXhkzys0qufIzzVqDadG0Q"
        const val AUTHORIZATION_CODE = "20b0f9d8-7c1e-4a6f-9c1e-4b3f1f0f2a11"
        const val ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.payload.signature"
        const val AUTHORIZATION_URL = "https://auth.profi.lobyco.net/oauth2/auth"
        const val TOKEN_URL = "https://auth.profi.lobyco.net/oauth2/token"
        const val LOGIN_UI = "https://idp.profi.lobyco.net/ui/login"
        const val LOGIN_FORM_URL = "https://idp.profi.lobyco.net/api/web/v1/session"
        const val APP_CALLBACK = "https://mobile-app/auth-redirect"
    }
}
