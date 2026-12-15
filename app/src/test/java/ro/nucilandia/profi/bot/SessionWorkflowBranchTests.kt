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
 * Verifies the workflow's session reuse branches that the first session suite does not cover.
 */
class SessionWorkflowBranchTests {

    private val requester = FakeHttpRequester()
    private val store = InMemorySessionStore()

    @Test
    fun `a cached session rejected with 401 re-authenticates`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_TOKEN, expiresAtMillis = 0L))
        stubEndpoints()
        requester.stub("/member/mobile-app", """{"message":"expired"}""", statusCode = 401)
        planAuthentication()

        // The profile stub keeps rejecting, so the re-authenticated session is rejected
        // again by the follow-up profile check and the run fails at the balance step;
        // what matters is that re-authentication was attempted and the cache invalidated.
        runCatching { createWorkflow().run(settings(), waitForReconciliation = false) }

        assertTrue(requester.requests.any { request -> request.url.contains("/oauth2/token") })
        assertTrue(store.invalidated.contains(ACCOUNT_ID))
    }

    @Test
    fun `a cached session rejected with 403 re-authenticates`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_TOKEN, expiresAtMillis = 0L))
        stubEndpoints()
        requester.stub("/member/mobile-app", """{"message":"forbidden"}""", statusCode = 403)
        planAuthentication()

        // As with the 401 case, the always-rejecting profile stub breaks the run at the
        // balance step after re-authentication; assert the attempt and the invalidation.
        runCatching { createWorkflow().run(settings(), waitForReconciliation = false) }

        assertTrue(requester.requests.any { request -> request.url.contains("/oauth2/token") })
        assertTrue(store.invalidated.contains(ACCOUNT_ID))
    }

    @Test
    fun `a transient profile failure keeps the cached session and continues`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_TOKEN, expiresAtMillis = 0L))
        stubEndpoints()
        requester.stub("/member/mobile-app", """{"message":"down"}""", statusCode = 500)

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(store.invalidated.contains(ACCOUNT_ID))
        assertEquals(CACHED_TOKEN, store.load(ACCOUNT_ID)?.accessToken)
        assertFalse(requester.requests.any { request -> request.url.contains("/oauth2/auth") })
        assertEquals(
            "Yes Man: the check-in is not eligible: DisallowedDueToAccountRecentCheckIn",
            result.message
        )
    }

    @Test
    fun `a cached session of another account is not used`() = runBlocking {
        store.save(AccountSession(OTHER_ACCOUNT_ID, CACHED_TOKEN, expiresAtMillis = 0L))
        stubEndpoints()
        planAuthentication()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(requester.requests.any { request -> request.url.contains("/oauth2/auth") })
        assertEquals(CACHED_TOKEN, store.load(OTHER_ACCOUNT_ID)?.accessToken)
    }

    @Test
    fun `without a session store the workflow still authenticates`() = runBlocking {
        stubEndpoints()
        planAuthentication()

        val workflow = CheckInWorkflow(
            botServerClient = BotServerClient(requester),
            ipAddressResolver = PublicIpAddressResolver(requester),
            transport = requester,
            sessionStore = null
        )

        val result = workflow.run(settings(), waitForReconciliation = false)

        assertEquals(
            "Yes Man: the check-in is not eligible: DisallowedDueToAccountRecentCheckIn",
            result.message
        )
        assertTrue(requester.requests.any { request -> request.url.contains("/oauth2/auth") })
    }

    @Test
    fun `a session expiring far in the future is reused`() = runBlocking {
        store.save(
            AccountSession(
                ACCOUNT_ID,
                CACHED_TOKEN,
                expiresAtMillis = System.currentTimeMillis() + 3_600_000L
            )
        )
        stubEndpoints()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(requester.requests.any { request -> request.url.contains("/oauth2/auth") })
    }

    @Test
    fun `the fresh session expiry is cached from the token lifetime`() = runBlocking {
        stubEndpoints()
        planAuthentication(expiresInSeconds = 7200)

        val beforeMillis = System.currentTimeMillis()

        createWorkflow().run(settings(), waitForReconciliation = false)

        val cachedExpiry = store.load(ACCOUNT_ID)?.expiresAtMillis ?: 0L

        assertTrue(cachedExpiry >= beforeMillis + 7_100_000L)
        assertTrue(cachedExpiry <= beforeMillis + 7_300_000L)
    }

    @Test
    fun `two runs authenticate only once when the cache is used`() = runBlocking {
        stubEndpoints()
        planAuthentication()

        createWorkflow().run(settings(), waitForReconciliation = false)
        val authenticationsAfterFirstRun = requester.requests.count { request ->
            request.url.contains("/oauth2/auth")
        }

        createWorkflow().run(settings(), waitForReconciliation = false)

        val authenticationsAfterSecondRun = requester.requests.count { request ->
            request.url.contains("/oauth2/auth")
        }

        assertEquals(authenticationsAfterFirstRun, authenticationsAfterSecondRun)
        assertEquals(NEW_TOKEN, store.load(ACCOUNT_ID)?.accessToken)
    }

    @Test
    fun `a session rejection during a later step invalidates the cache`() = runBlocking {
        stubEndpoints()
        planAuthentication()
        requester.stub("/integration-product-price", """{"message":"expired"}""", statusCode = 401)

        runCatching { createWorkflow().run(settings(), waitForReconciliation = false) }

        assertNull(store.load(ACCOUNT_ID))
        assertTrue(store.invalidated.contains(ACCOUNT_ID))
    }

    @Test
    fun `an expired cached session is discarded before authenticating`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, CACHED_TOKEN, expiresAtMillis = 1L))
        stubEndpoints()
        planAuthentication()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(store.invalidated.contains(ACCOUNT_ID))
        assertEquals(NEW_TOKEN, store.load(ACCOUNT_ID)?.accessToken)
    }

    @Test
    fun `a blank-token cached session is discarded before authenticating`() = runBlocking {
        store.save(AccountSession(ACCOUNT_ID, "  ", expiresAtMillis = 0L))
        stubEndpoints()
        planAuthentication()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(store.invalidated.contains(ACCOUNT_ID))
        assertEquals(NEW_TOKEN, store.load(ACCOUNT_ID)?.accessToken)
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
        requester.stub("/CheckIns/eligibility", """{"eligibility":"DisallowedDueToAccountRecentCheckIn"}""")
        requester.stub("/Prizes/report-available", """{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}""")
        requester.stub("/Accounts/balance/lifetime", """{"success":true}""")
        requester.stub("/Accounts/balance", """{"success":true}""")
        requester.stub("/integration-product-price", """{"coupons":[]}""")
        requester.stub("/challenge/mobile-app/v3/cards", "[]")
        requester.stub("/CheckIns", """{"success":true}""")
    }

    private fun planAuthentication(expiresInSeconds: Long = 3600) {
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/ui/login?login_challenge=challenge")
        requester.planJson("""{"redirectTo":"https://auth.profi.lobyco.net/oauth2/auth?v=x"}""")
        requester.planResponse(302, location = "https://mobile-app/auth-redirect?code=code")
        requester.planJson(
            """{"access_token":"$NEW_TOKEN","token_type":"Bearer","expires_in":$expiresInSeconds}"""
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
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val OTHER_ACCOUNT_ID = "10734420"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val LOGIN = "dummy@example.com"
        const val QR_IDENTIFIER = "2206827229657"
        const val IP_ADDRESS = "203.0.113.7"
        const val CACHED_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.cached.signature"
        const val NEW_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.fresh.signature"
    }
}
