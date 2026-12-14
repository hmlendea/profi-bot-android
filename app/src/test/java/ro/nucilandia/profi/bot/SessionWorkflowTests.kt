package ro.nucilandia.profi.bot

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.checkin.CheckInWorkflow
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.session.AccountSession
import ro.nucilandia.profi.bot.session.SessionStore
import ro.nucilandia.profi.bot.settings.AppSettings

/**
 * Verifies that the workflow caches one session per account and invalidates a session that the
 * API no longer accepts.
 *
 * The reference `profi-bot` client stores a token per account and reuses it until a request
 * proves it invalid. The workflow reproduces that behaviour so that a run which targets a
 * different account than the previous one reuses the right token or authenticates only when
 * necessary.
 */
class SessionWorkflowTests {

    private val requester = FakeHttpRequester()
    private val store = InMemorySessionStore()

    @Test
    fun `a usable cached session is reused without authenticating again`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_ACCESS_TOKEN, expiresAtMillis = 0L))
        stubEndpoints()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(
            "The account was authenticated even though a usable session was cached.",
            requester.requests.any { request -> request.url.contains("/oauth2/auth") }
        )

        val profileRequest = requester.requests.first { request ->
            request.url.contains("/member/mobile-app")
        }

        assertEquals("Bearer $CACHED_ACCESS_TOKEN", profileRequest.headers["Authorization"])
    }

    @Test
    fun `a session that expires before authentication is not reused`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_ACCESS_TOKEN, expiresAtMillis = 1L))
        planAuthentication()
        stubEndpoints()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(requester.requests.any { request -> request.url.contains("/oauth2/auth") })
        // The fresh session replaces the expired one.
        assertEquals(NEW_ACCESS_TOKEN, store.load(ACCOUNT_ID)?.accessToken)
        assertTrue(store.invalidated.contains(ACCOUNT_ID))
    }

    @Test
    fun `a fresh session is cached after authentication`() = runBlocking {
        planAuthentication()
        stubEndpoints()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals(NEW_ACCESS_TOKEN, store.load(ACCOUNT_ID)?.accessToken)
    }

    @Test
    fun `a rejected operation invalidates the cached session`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_ACCESS_TOKEN, expiresAtMillis = 0L))
        stubEndpoints()
        // The statistics endpoint returns the status code that the API uses for an expired token.
        requester.stub("/bonus/mobile-app/v1/statistics", """{"message":"expired"}""", statusCode = 401)

        // The rejected operation aborts the run, which is acceptable because the run cannot
        // continue without a token; what matters is that the session is discarded.
        runCatching { createWorkflow().run(settings(), waitForReconciliation = false) }

        assertTrue(store.invalidated.contains(ACCOUNT_ID))
        assertNull(store.load(ACCOUNT_ID))
    }

    private fun createWorkflow(): CheckInWorkflow = CheckInWorkflow(
        botServerClient = BotServerClient(requester),
        ipAddressResolver = PublicIpAddressResolver(requester),
        transport = requester,
        sessionStore = store
    )

    private fun settings(): AppSettings = AppSettings(
        serverBaseUrl = BASE_URL,
        username = USERNAME,
        password = USER_PASSWORD,
        apiKey = API_KEY,
        schedulingEnabled = true
    )

    private fun stubEndpoints() {
        requester.stub("/Users/", """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN",""" +
            """"password":"$ACCOUNT_PASSWORD","isEnabled":true,"name":"Yes Man"},""" +
            """"strategy":"Random","successfulCheckInsToday":0}""")
        requester.stub("/QR?accountId=", """{"id":"$QR_IDENTIFIER"}""")
        requester.stub("/member/mobile-app", """{"firstName":"Yes","lastName":"Man"}""")
        requester.stub("/bonus/mobile-app/v1/account", """{"availableBalance":{"value":13.92}}""")
        requester.stub("/bonus/mobile-app/v1/statistics", """{"totalAmount":{"value":56.75}}""")
        requester.stub("api.ipify.org", IP_ADDRESS)
        requester.stub(
            "/CheckIns/eligibility",
            """{"eligibility":"DisallowedDueToAccountRecentCheckIn"}"""
        )
        requester.stub(
            "/Prizes/report-available",
            """{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}"""
        )
        requester.stub("/challenge/mobile-app/v3/cards", "[]")
        requester.stub("/Accounts/balance/lifetime", """{"success":true}""")
        requester.stub("/Accounts/balance", """{"success":true}""")
        requester.stub("/integration-product-price", """{"coupons":[]}""")
    }

    private fun planAuthentication() {
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/ui/login?login_challenge=c")
        requester.planJson("""{"redirectTo":"https://auth.profi.lobyco.net/oauth2/auth?v=x"}""")
        requester.planResponse(302, location = "https://mobile-app/auth-redirect?code=code")
        requester.planJson(
            """{"access_token":"$NEW_ACCESS_TOKEN","token_type":"Bearer","expires_in":3600}"""
        )
    }

    /** Session store held in memory, which lets a test observe the invalidation calls. */
    private class InMemorySessionStore : SessionStore {

        private val sessions = mutableMapOf<String, AccountSession>()

        val invalidated = mutableListOf<String>()

        override fun load(accountIdentifier: String): AccountSession? = sessions[accountIdentifier]

        override fun save(session: AccountSession) {
            sessions[session.accountIdentifier] = session
        }

        override fun invalidate(accountIdentifier: String) {
            sessions.remove(accountIdentifier)
            invalidated.add(accountIdentifier)
        }

        override fun clear() {
            sessions.clear()
        }
    }

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "hori"
        const val USER_PASSWORD = "DummyPassword-42"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "DummyPassword-64"
        const val LOGIN = "dummy@example.com"
        const val QR_IDENTIFIER = "2206827229657"
        const val IP_ADDRESS = "203.0.113.7"
        const val CACHED_ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.cached.signature"
        const val NEW_ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.fresh.signature"
    }
}