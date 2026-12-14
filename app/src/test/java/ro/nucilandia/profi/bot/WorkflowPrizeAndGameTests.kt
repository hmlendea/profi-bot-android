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
 * Verifies the workflow's remaining branches: game outcomes, prize reporting, and card handling.
 */
class WorkflowPrizeAndGameTests {

    private val requester = FakeHttpRequester()

    @Test
    fun `a won game without a pending coupon derives the prize from the game URL`() = runBlocking {
        stubStandardRun()
        stubWonGame(winParameter = "true", couponsJson = """{"coupons":[]}""")
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
        val prizeRequests = recordedPrizes()
        assertEquals(1, prizeRequests.size)
        assertTrue(prizeRequests.first().body.contains("\"item\":\"Cafea Braziliana\""))
        assertTrue(prizeRequests.first().body.contains("\"quantity\":1"))
        assertTrue(prizeRequests.first().body.endsWith("\"itemImageURL\":null}"))
    }

    @Test
    fun `a won game with a pending coupon records the coupon title and image`() = runBlocking {
        val couponJson = """{"coupons":[{"couponId":"v_connector","campaignType":"game",""" +
            """"campaignContent":{"title":"Pending Title","imageUrl":"https://example.com/p.jpg"},""" +
            """"activationTime":"2026-11-10T10:00:00Z","validTo":"2026-12-20T22:59:00+02:00",""" +
            """"redemptionLimit":5,"isRedeemed":false}]}"""
        stubStandardRun()
        stubWonGame(winParameter = "true", couponsJson = couponJson)
        stubCheckInSucceeds()

        createWorkflow().run(settings(), waitForReconciliation = false)

        val prizeRequest = recordedPrizes().first()

        assertTrue(prizeRequest.body.contains("\"item\":\"Pending Title\""))
        assertTrue(prizeRequest.body.contains("\"quantity\":5"))
        assertTrue(prizeRequest.body.contains("\"itemImageURL\":\"https://example.com/p.jpg\""))
        assertFalse(prizeRequest.body.contains("v_connector"))
    }

    @Test
    fun `a game that cannot be started records no prize and the run continues`() = runBlocking {
        stubStandardRun()
        requester.stub("/games/current", """[{"gameId":1490,"allowedAttempts":1}]""")
        requester.stub("/games/1490/start", """{}""")
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
        assertEquals(0, recordedPrizes().size)
    }

    @Test
    fun `a game URL with a blank redirect still follows the win`() = runBlocking {
        stubStandardRun()
        requester.stub("/games/current", """[{"gameId":1490,"allowedAttempts":1}]""")
        requester.stub(
            "/games/1490/start",
            """{"gameUrl":"https://example.com/game?win=true&redirectUrl="}"""
        )
        requester.stub("/CheckIns", """{"success":true}""")
        requester.stub("/Prizes", """{"success":true}""")
        stubCheckInSucceeds()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals(1, recordedPrizes().size)
    }

    @Test
    fun `available prizes are reported with the coupon identifiers`() = runBlocking {
        stubStandardRun()
        requester.stub(
            "/integration-product-price",
            """{"coupons":[{"couponId":"v_1","campaignType":"game",""" +
                """"campaignContent":{"title":"Prize One"},"validTo":"2026-12-20T22:59:00+02:00",""" +
                """"redemptionLimit":1,"isRedeemed":false},{"couponId":"v_2","campaignType":"game",""" +
                """"campaignContent":{"title":"Prize Two"},"validTo":"2026-12-20T22:59:00+02:00",""" +
                """"redemptionLimit":1,"isRedeemed":false}]}"""
        )
        requester.stub(
            "/Prizes/report-available",
            """{"availablePrizeIds":["v_1"],"count":1,"updatedCount":1}"""
        )
        stubCheckInSucceeds()

        createWorkflow().run(settings(), waitForReconciliation = false)

        val report = requester.requests.first { request ->
            request.url.endsWith("/Prizes/report-available")
        }

        assertTrue(report.body.contains("\"availablePrizeIds\":[\"v_1\",\"v_2\"]"))
        assertEquals(0, recordedPrizes().size)
    }

    @Test
    fun `a report that echoes every prize records nothing`() = runBlocking {
        stubStandardRun()
        requester.stub(
            "/integration-product-price",
            """{"coupons":[{"couponId":"v_1","campaignType":"game",""" +
                """"campaignContent":{"title":"Only Prize"},"validTo":"2026-12-20T22:59:00+02:00",""" +
                """"redemptionLimit":1,"isRedeemed":false}]}"""
        )
        requester.stub(
            "/Prizes/report-available",
            """{"availablePrizeIds":["v_1"],"count":1,"updatedCount":0}"""
        )
        stubCheckInSucceeds()

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals(0, recordedPrizes().size)
    }

    @Test
    fun `a failed prizes report does not fail the run`() = runBlocking {
        stubStandardRun()
        requester.stub("/Prizes/report-available", """{"message":"boom"}""", statusCode = 500)
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
    }

    @Test
    fun `multiple inactive cards are each activated`() = runBlocking {
        stubStandardRun()
        requester.stub(
            "/challenge/mobile-app/v3/cards",
            """[{"isActive":false,"cardDetails":{"activityId":"act-1"}},""" +
                """{"isActive":false,"cardDetails":{"activityId":"act-2"}}]"""
        )
        requester.stub("/cards/act-1/activate", """{"isActive":true}""")
        requester.stub("/cards/act-2/activate", """{"isActive":true}""")
        stubCheckInSucceeds()

        createWorkflow().run(settings(), waitForReconciliation = false)

        val activations = requester.requests
            .map { request -> request.url }
            .filter { url -> url.contains("/activate") }

        assertEquals(2, activations.size)
    }

    @Test
    fun `a card without details is skipped`() = runBlocking {
        stubStandardRun()
        requester.stub("/challenge/mobile-app/v3/cards", """[{"isActive":false,"cardId":"c1"}]""")
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
        assertFalse(requester.requests.any { request -> request.url.endsWith("/activate") })
    }

    @Test
    fun `a failed card activation does not fail the run`() = runBlocking {
        stubStandardRun()
        requester.stub(
            "/challenge/mobile-app/v3/cards",
            """[{"isActive":false,"cardDetails":{"activityId":"act-1"}}]"""
        )
        requester.stub("/cards/act-1/activate", """{"message":"boom"}""", statusCode = 500)
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
    }

    @Test
    fun `a failed coupon activation does not fail the run`() = runBlocking {
        stubStandardRun()
        requester.stub(
            "/integration-product-price",
            """{"coupons":[{"couponId":"v_boom","campaignType":"game"}]}"""
        )
        requester.stub("/coupons/v_boom/activate", """{"message":"boom"}""", statusCode = 500)
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
    }

    @Test
    fun `the success message names the account by its name`() = runBlocking {
        stubStandardRun()
        stubCheckInSucceeds()

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals("The check-in was completed for Yes Man.", result.message)
    }

    @Test
    fun `the eligibility request carries the resolved address`() = runBlocking {
        stubStandardRun()
        stubCheckInSucceeds()

        createWorkflow().run(settings(), waitForReconciliation = false)

        val eligibility = requester.requests.first { request ->
            request.url.contains("/CheckIns/eligibility")
        }

        assertTrue(eligibility.query.contains("ip=$IP_ADDRESS"))
        assertTrue(eligibility.query.contains("qr=$QR_IDENTIFIER"))
        assertTrue(eligibility.query.contains("accountId=$ACCOUNT_ID"))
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

    private fun recordedPrizes() = requester.requests.filter { request ->
        request.url.endsWith("/Prizes") && request.method == "POST"
    }

    private fun stubStandardRun() {
        requester.stub("/Users/", """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN",""" +
            """"password":"$ACCOUNT_PASSWORD","isEnabled":true,"name":"Yes Man"},""" +
            """"strategy":"Random","successfulCheckInsToday":0}""")
        requester.stub("/QR?accountId=", """{"id":"$QR_IDENTIFIER"}""")
        requester.stub("/member/mobile-app", """{"firstName":"Yes","lastName":"Man"}""")
        requester.stub("/bonus/mobile-app/v1/account", """{"availableBalance":{"value":13.92}}""")
        requester.stub("/bonus/mobile-app/v1/statistics", """{"totalAmount":{"value":56.75}}""")
        requester.stub("api.ipify.org", IP_ADDRESS)
        requester.stub("/CheckIns/eligibility", """{"eligibility":"Allowed"}""")
        requester.stub("/Accounts/balance/lifetime", """{"success":true}""")
        requester.stub("/Accounts/balance", """{"success":true}""")
        requester.stub("/integration-product-price", """{"coupons":[]}""")
        requester.stub("/challenge/mobile-app/v3/cards", "[]")
        requester.stub("/CheckIns", """{"success":true}""")
        requester.stub("/Prizes/report-available", """{"availablePrizeIds":[],"count":0,"updatedCount":0}""")
        requester.stub("$BASE_URL/Prizes", """{"success":true}""")

        planAuthentication()
    }

    private fun stubCheckInSucceeds() {
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"messageTitle":"Paying with the app?","messageBody":"Let the cashier know"}""")
    }

    private fun stubWonGame(winParameter: String, couponsJson: String) {
        requester.stub("/games/current", """[{"gameId":1490,"gameType":"withLogistic","allowedAttempts":1}]""")
        requester.stub(
            "/games/1490/start",
            """{"gameUrl":"https://gameplay.profi.lobyco.net/2808-03092026-cafea-braziliana?win=$winParameter""" +
                """&redirectUrl=https%3A%2F%2Fmobile-app%2Fgame-complete"}"""
        )
        requester.stub("game-complete", """{"success":true}""")
        requester.stub("/integration-product-price", couponsJson)
    }

    private fun planAuthentication() {
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/ui/login?login_challenge=challenge")
        requester.planJson("""{"redirectTo":"https://auth.profi.lobyco.net/oauth2/auth?v=x"}""")
        requester.planResponse(302, location = "https://mobile-app/auth-redirect?code=code")
        requester.planJson("""{"access_token":"token","token_type":"Bearer","expires_in":3600}""")
    }

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "hori"
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val LOGIN = "dummy@example.com"
        const val QR_IDENTIFIER = "2206827229657"
        const val IP_ADDRESS = "203.0.113.7"
    }
}
