package ro.nucilandia.profi.bot

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.checkin.CheckInWorkflow
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.settings.AppSettings

/**
 * Guards the distinction between a game win and a promotional coupon.
 *
 * The reference client records a prize from two places: `play_game`, which only runs when the
 * game reported `win=true`, and `report_available_prizes_to_server`, which records every coupon
 * that the report endpoint did not echo back. Every `POST /Prizes` makes the bot server send a
 * "You have won a Profi prize!" e-mail, so the second path turns an ordinary promotional coupon
 * into a false win notification. This client therefore reports the available prizes, as the
 * reference does, but only ever records a genuine game win.
 */
class PrizeRecordingTests {

    private val requester = FakeHttpRequester()

    @Test
    fun `a promotional coupon is reported but never recorded as a prize`() = runBlocking {
        stubEndpoints(listOf(coupon("v_13643_10079839", "Vin Raftul Vinarului")))

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals(0, recordedPrizeRequests().size)
        assertTrue(describeCalls().any { url -> url.endsWith("/Prizes/report-available") })
    }

    @Test
    fun `reporting still forwards the coupon identifiers`() = runBlocking {
        stubEndpoints(listOf(coupon("v_13643_10079839", "Vin Raftul Vinarului")))

        createWorkflow().run(settings(), waitForReconciliation = false)

        val reportRequest = requester.requests.first { request ->
            request.url.endsWith("/Prizes/report-available")
        }

        assertTrue(reportRequest.body.contains("v_13643_10079839"))
    }

    @Test
    fun `the coupons that produced the false win notifications are not recorded`() = runBlocking {
        stubEndpoints(
            listOf(
                coupon("v_13643_10079839", "Vin Raftul Vinarului"),
                coupon("v_13643_10028186", "Pampers Servetele Umede Aqua Soft Touch 60 Buc"),
                coupon("v_13643_10212973", "Loncolor Vopsea De Par Expert Oil Fusion")
            )
        )

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals(0, recordedPrizeRequests().size)
    }

    @Test
    fun `the game path records a win with a generated GUID`() = runBlocking {
        stubEndpoints(listOf(coupon("v_13643_10079839", "Vin Raftul Vinarului")))
        stubWonGame()

        createWorkflow().run(settings(), waitForReconciliation = false)

        // A missing stub is reported by the requester rather than silently returning an empty
        // response, so a step that failed to run cannot be mistaken for a step that ran but had
        // nothing to record.
        assertEquals(emptyList<String>(), requester.unplannedRequests)

        val prizeRequests = recordedPrizeRequests()
        assertEquals(1, prizeRequests.size)
        val identifier = Regex("\"id\":\"([^\"]+)\"")
            .find(prizeRequests.first().body)
            ?.groupValues
            ?.get(1)

        assertTrue(
            "The recorded identifier was $identifier",
            identifier?.let { value -> runCatching { java.util.UUID.fromString(value) }.isSuccess } == true
        )
        // The game win carries the coupon title but never the coupon identifier.
        assertFalse(prizeRequests.first().body.contains("v_13643_"))
    }

    private fun createWorkflow(): CheckInWorkflow = CheckInWorkflow(
        botServerClient = BotServerClient(requester),
        ipAddressResolver = PublicIpAddressResolver(requester),
        transport = requester
    )

    private fun settings(): AppSettings = AppSettings(
        serverBaseUrl = BASE_URL,
        username = USERNAME,
        password = USER_PASSWORD,
        apiKey = API_KEY,
        schedulingEnabled = true
    )

    /** Every request URL, in order. */
    private fun describeCalls(): List<String> = requester.requests.map { request -> request.url }

    /** The `POST /Prizes` requests, which are the ones that send the win notification. */
    private fun recordedPrizeRequests() = requester.requests.filter { request ->
        request.url.endsWith("/Prizes") && request.method == "POST"
    }

    /** Plans every endpoint by URL, so the test does not depend on the call order. */
    private fun stubEndpoints(coupons: List<String>) {
        val couponJson = """{"coupons":[${coupons.joinToString(",")}]}"""

        requester.stub("/Users/", """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN",""" +
            """"password":"$ACCOUNT_PASSWORD","isEnabled":true,"name":"Yes Man"},""" +
            """"strategy":"Random","successfulCheckInsToday":0}""")
        requester.stub("/QR?accountId=", """{"id":"$QR_IDENTIFIER"}""")
        requester.stub("/member/mobile-app", """{"firstName":"Yes","lastName":"Man"}""")
        requester.stub("/bonus/mobile-app/v1/account", """{"availableBalance":{"value":13.92}}""")
        requester.stub("/bonus/mobile-app/v1/statistics", """{"totalAmount":{"value":56.75}}""")
        requester.stub("api.ipify.org", IP_ADDRESS)
        requester.stub("/CheckIns/eligibility", """{"eligibility":"DisallowedDueToAccountRecentCheckIn"}""")
        requester.stub("/Prizes/report-available",
            """{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}""")
        requester.stub("/challenge/mobile-app/v3/cards", "[]")
        // The balance writes are keyed by the lifetime path being the more specific one.
        requester.stub("/Accounts/balance/lifetime", """{"success":true}""")
        requester.stub("/Accounts/balance", """{"success":true}""")

        // The coupons endpoint is read three times per cycle, so it is stubbed last and most
        // specifically, after the endpoints whose URLs also contain a fragment it would match.
        requester.stub("/integration-product-price", couponJson)

        stubAuthentication()
    }

    /** Plans the authorisation chain, which depends on the order of its own redirects. */
    private fun stubAuthentication() {
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/ui/login?login_challenge=c")
        requester.planJson("""{"redirectTo":"https://auth.profi.lobyco.net/oauth2/auth?v=x"}""")
        requester.planResponse(302, location = "https://mobile-app/auth-redirect?code=code")
        requester.planJson("""{"access_token":"token","token_type":"Bearer","expires_in":3600}""")
    }

    /**
     * Stubs a won game.
     *
     * The start response is keyed by the start URL rather than queued, so the game steps do not
     * compete with the authorisation chain for the response queue.
     */
    private fun stubWonGame() {
        requester.stub(
            "/games/current",
            """[{"gameId":1490,"gameType":"withLogistic","allowedAttempts":1,"tags":[]}]"""
        )
        requester.stub(
            "/games/1490/start",
            """{"gameUrl":"https://gameplay.profi.lobyco.net/2808-03092026-cafea?win=true""" +
                """&redirectUrl=https%3A%2F%2Fmobile-app%2Fgame-complete"}"""
        )
        // The game completion request targets the redirect URL that the start response carried,
        // which is an application-internal URL that no other step requests.
        requester.stub("game-complete", """{"success":true}""")
        // The prize endpoint is keyed by its full URL, because the fragment "/Prizes" also
        // matches "/Prizes/report-available" and is shadowed by the longer fragment.
        requester.stub("$BASE_URL/Prizes", """{"success":true}""")
    }

    private fun coupon(identifier: String, title: String): String =
        """{"couponId":"$identifier","campaignType":"game",""" +
            """"campaignContent":{"title":"$title"},""" +
            """"validTo":"2026-12-20T22:59:00+02:00","redemptionLimit":1,"isRedeemed":false}"""

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "hori"
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val LOGIN = "bicajeanu_horia@yahoo.ro"
        const val QR_IDENTIFIER = "2206827229657"
        const val IP_ADDRESS = "203.0.113.7"
    }
}