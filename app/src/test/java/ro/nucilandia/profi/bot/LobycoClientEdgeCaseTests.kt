package ro.nucilandia.profi.bot

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.lobyco.LobycoClient
import ro.nucilandia.profi.bot.lobyco.dto.Game
import ro.nucilandia.profi.bot.network.ApiException

/**
 * Verifies the Lobyco authorisation chain and loyalty calls beyond the happy path.
 */
class LobycoClientEdgeCaseTests {

    private val requester = FakeHttpRequester()
    private val client = LobycoClient(requester)

    @Test
    fun `a multi-hop redirect chain is followed until the code appears`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/step-two")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson("""{"access_token":"token-1","token_type":"Bearer","expires_in":60}""")

        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)

        assertTrue(client.isAuthenticated)
        assertTrue(requester.requests.any { request -> request.url.contains("/step-two") })
    }

    @Test
    fun `a relative Location header is resolved against the current URL`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "/relative-step")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson("""{"access_token":"token-1","token_type":"Bearer","expires_in":60}""")

        client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)

        assertTrue(client.isAuthenticated)
    }

    @Test
    fun `a chain without a code or a next location fails`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(200, "no more redirects")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(
            "The authorisation chain ended without an authorisation code.",
            failure?.message
        )
    }

    @Test
    fun `a chain that exceeds the maximum hops fails`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")

        repeat(6) {
            requester.planResponse(302, location = "https://idp.profi.lobyco.net/hop")
        }

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        assertTrue(failure?.message?.startsWith("The authorisation chain exceeded") == true)
    }

    @Test
    fun `an error at the callback fails the authentication`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?error=access_denied")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertEquals("The identity provider rejected the credentials.", failure?.message)
    }

    @Test
    fun `a missing login redirect fails`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"rememberMe":false}""")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertEquals("The identity provider did not return a login redirect.", failure?.message)
    }

    @Test
    fun `a token exchange failure names the status code`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planResponse(400, "bad request")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull() as ApiException

        assertEquals("The token exchange failed with HTTP 400.", failure.message)
        assertEquals(400, failure.statusCode)
    }

    @Test
    fun `a token response without an access token fails`() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson("""{"access_token":"","token_type":"Bearer"}""")

        val failure = runCatching { client.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD) }
            .exceptionOrNull()

        assertEquals("The token response did not contain an access token.", failure?.message)
    }

    @Test
    fun `a token without an expiry reports no expiry time`() {
        authenticateWith(expiresInSeconds = 0)

        assertEquals(0L, client.accessTokenExpiresAtMillis)
    }

    @Test
    fun `a token with a lifetime reports a future expiry`() {
        val beforeMillis = System.currentTimeMillis()
        authenticateWith(expiresInSeconds = 3600)
        val expiryMillis = client.accessTokenExpiresAtMillis

        assertTrue(expiryMillis >= beforeMillis + 3_590_000L)
        assertTrue(expiryMillis <= beforeMillis + 3_610_000L)
    }

    @Test
    fun `restoring a cached session adopts its token and expiry`() {
        val cachedExpiry = System.currentTimeMillis() + 600_000L

        client.restoreAuthentication("cached-token", cachedExpiry)

        assertTrue(client.isAuthenticated)
        assertEquals("cached-token", client.accessToken)
        assertEquals(cachedExpiry, client.accessTokenExpiresAtMillis)
    }

    @Test
    fun `restoring a blank cached session is refused`() {
        val failure = runCatching { client.restoreAuthentication("   ") }.exceptionOrNull()

        assertEquals("The cached session does not contain an access token.", failure?.message)
        assertFalse(client.isAuthenticated)
    }

    @Test
    fun `clearing authentication resets the expiry too`() {
        client.restoreAuthentication("token", System.currentTimeMillis() + 1000L)

        client.clearAuthentication()

        assertNull(client.accessToken)
        assertEquals(0L, client.accessTokenExpiresAtMillis)
        assertFalse(client.isAuthenticated)
    }

    @Test
    fun `a rejected session invokes the invalidation callback once`() {
        var invalidations = 0
        val rejectingClient = LobycoClient(requester, onSessionInvalidated = { invalidations++ })
        authenticateInto(rejectingClient)
        requester.stub("/bonus/mobile-app/v1/account", """{"message":"expired"}""", statusCode = 401)

        runCatching { rejectingClient.getAvailableBalance() }

        assertEquals(1, invalidations)
        assertFalse(rejectingClient.isAuthenticated)
    }

    @Test
    fun `a forbidden session invalidates the cached session`() {
        authenticate()
        requester.stub("/bonus/mobile-app/v1/account", """{"message":"forbidden"}""", statusCode = 403)

        runCatching { client.getAvailableBalance() }

        assertFalse(client.isAuthenticated)
    }

    @Test
    fun `a transient failure does not invalidate the session`() {
        authenticate()
        requester.stub("/bonus/mobile-app/v1/account", """{"message":"boom"}""", statusCode = 500)

        runCatching { client.getAvailableBalance() }

        assertTrue(client.isAuthenticated)
    }

    @Test
    fun `an error status is tolerated when the caller accepts it`() {
        authenticate()
        requester.stub("/payment/mobile-app/v1/checkin", """{"message":"locked"}""", statusCode = 409)

        val outcome = client.scanQrCode(QR_CODE)

        assertEquals(409, outcome.statusCode)
    }

    @Test
    fun `a coupon activation failure throws`() {
        // Coupon activation is not error-tolerant, so a rejection surfaces as an exception
        // rather than a false result; the workflow treats it as a skippable step failure.
        authenticate()
        requester.stub("/coupons/v_1/activate", """{"message":"nope"}""", statusCode = 500)

        val failure = runCatching { client.activateCoupon("v_1") }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(500, (failure as ApiException).statusCode)
    }

    @Test
    fun `a card activation without a body reports failure`() {
        authenticate()
        requester.stub("/cards/act/activate", "")

        assertFalse(client.activateCollectibleCard("act"))
    }

    @Test
    fun `a card activation with an unparseable body reports failure`() {
        authenticate()
        requester.stub("/cards/act/activate", "<not json>")

        assertFalse(client.activateCollectibleCard("act"))
    }

    @Test
    fun `a game start without a game URL returns no outcome`() {
        authenticate()
        requester.stub("/games/1490/start", """{}""")

        assertNull(client.startGame(Game(gameId = 1490)))
    }

    @Test
    fun `a game start failure throws`() {
        authenticate()
        requester.stub("/games/1490/start", """{"message":"nope"}""", statusCode = 500)

        val failure = runCatching { client.startGame(Game(gameId = 1490)) }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(500, (failure as ApiException).statusCode)
    }

    @Test
    fun `a game URL without a win parameter reports a loss`() {
        authenticate()
        requester.stub("/games/1490/start", """{"gameUrl":"https://example.com/g"}""")

        val outcome = client.startGame(Game(gameId = 1490))

        assertFalse(outcome?.isWon ?: true)
        assertEquals("https://example.com/g", outcome?.gameUrl)
    }

    @Test
    fun `a win parameter of TRUE is not a win`() {
        authenticate()
        requester.stub("/games/1490/start", """{"gameUrl":"https://example.com/g?win=TRUE"}""")

        assertFalse(client.startGame(Game(gameId = 1490))?.isWon ?: true)
    }

    @Test
    fun `a won game without a redirect URL still reports the win`() {
        authenticate()
        requester.stub("/games/1490/start", """{"gameUrl":"https://example.com/g?win=true"}""")

        val outcome = client.startGame(Game(gameId = 1490))

        assertTrue(outcome?.isWon == true)
    }

    @Test
    fun `a game response that is neither an object nor a list means no game`() {
        authenticate()
        requester.stub("/games/current", "42")

        assertNull(client.getCurrentGame())
    }

    @Test
    fun `an unparseable current-game body means no game`() {
        authenticate()
        requester.stub("/games/current", "<not json>")

        assertNull(client.getCurrentGame())
    }

    @Test
    fun `a list of non-objects means no game`() {
        authenticate()
        requester.stub("/games/current", "[1,2,3]")

        assertNull(client.getCurrentGame())
    }

    @Test
    fun `a QR code with quotes is escaped in the scan payload`() {
        authenticate()
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc"}""")

        client.scanQrCode("""code"with"quotes""")

        assertEquals(
            """{"qrCode":"code\"with\"quotes"}""",
            requester.lastRequest.body
        )
    }

    @Test
    fun `a coupon identifier with a space is encoded in the activation path`() {
        authenticate()
        requester.stub("/activate", "")

        client.activateCoupon("v 1")

        assertTrue(requester.lastRequest.url.endsWith("/coupons/v%201/activate"))
    }

    @Test
    fun `the profile request returns the parsed member`() {
        authenticate()
        requester.stub("/member/mobile-app/v1/members", """{"firstName":"Yes","lastName":"Man"}""")

        assertEquals("Yes Man", client.getProfile().personalName)
    }

    @Test
    fun `a non-structured body for an authorised read is an unexpected response`() {
        authenticate()
        requester.stub("/coupons", "<not json>")

        val failure = runCatching { client.getCoupons() }.exceptionOrNull() as ApiException

        assertEquals("The coupons request returned an unexpected response.", failure.message)
    }

    @Test
    fun `the check-in scan requires authentication`() {
        val failure = runCatching { client.scanQrCode(QR_CODE) }.exceptionOrNull() as ApiException

        assertEquals("The check-in scan request requires an authenticated session.", failure.message)
    }

    private fun authenticate() {
        authenticateWith(expiresInSeconds = 3600)
    }

    private fun authenticateWith(expiresInSeconds: Long) {
        authenticateInto(client, expiresInSeconds)
    }

    private fun authenticateInto(target: LobycoClient, expiresInSeconds: Long = 3600) {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
        requester.planJson(
            """{"access_token":"$ACCESS_TOKEN","token_type":"Bearer","expires_in":$expiresInSeconds}"""
        )

        target.authenticate(LOGIN_IDENTIFIER, ACCOUNT_PASSWORD)
    }

    private companion object {
        const val LOGIN_IDENTIFIER = "dummy@example.com"
        const val ACCOUNT_PASSWORD = "DummyPassword-42"
        const val LOGIN_CHALLENGE = "8V3eeXEfJIJXhkzys0qufIzzVqDadG0Q"
        const val AUTHORIZATION_CODE = "20b0f9d8-7c1e-4a6f-9c1e-4b3f1f0f2a11"
        const val ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.payload.signature"
        const val AUTHORIZATION_URL = "https://auth.profi.lobyco.net/oauth2/auth"
        const val LOGIN_UI = "https://idp.profi.lobyco.net/ui/login"
        const val APP_CALLBACK = "https://mobile-app/auth-redirect"
        const val QR_CODE = "2206827229657"
    }
}
