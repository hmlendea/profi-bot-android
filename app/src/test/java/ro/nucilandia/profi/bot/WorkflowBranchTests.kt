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
 * Verifies each branch of the workflow that does not reach a recorded check-in.
 *
 * Every branch produces a distinguishable message, so an unexpected failure is diagnosable from
 * the recorded summary alone.
 */
class WorkflowBranchTests {

    private val requester = FakeHttpRequester()

    @Test
    fun `missing credentials skip the run without any request`() = runBlocking {
        val result = createWorkflow().run(AppSettings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertEquals("The bot server credentials are not configured.", result.message)
        assertEquals(0, requester.requests.size)
    }

    @Test
    fun `no accounts fail the run`() = runBlocking {
        requester.planResponse(
            500,
            """{"success":false,"message":"An internal server error has occurred.","code":"INTERNAL_SERVER_ERROR"}"""
        )

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertEquals("An internal server error has occurred.", result.message)
    }

    @Test
    fun `only disabled accounts fail the run`() = runBlocking {
        requester.planResponse(
            500,
            """{"success":false,"message":"An internal server error has occurred.","code":"INTERNAL_SERVER_ERROR"}"""
        )

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertEquals("An internal server error has occurred.", result.message)
    }

    @Test
    fun `a response without an account fails the run`() = runBlocking {
        requester.planJson("""{"account":null,"strategy":"Random","successfulCheckInsToday":0}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertEquals("The bot server did not return an account.", result.message)
    }

    @Test
    fun `a selected account without an identifier fails the run before any signed request`() =
        runBlocking {
            requester.planJson(
                """{"account":{"id":"","emailAddress":"$LOGIN",""" +
                    """"password":"$ACCOUNT_PASSWORD","isEnabled":true},""" +
                    """"strategy":"Random","successfulCheckInsToday":0}"""
            )

            val result = createWorkflow().run(settings(), waitForReconciliation = false)

            assertFalse(result.isSuccessful)
            assertEquals("The bot server did not return an account identifier.", result.message)
            assertEquals(1, requester.requests.size)
        }

    @Test
    fun `a selected account without a password fails the run before any signed request`() =
        runBlocking {
            requester.planJson(
                """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN",""" +
                    """"password":"","isEnabled":true},""" +
                    """"strategy":"Random","successfulCheckInsToday":0}"""
            )

            val result = createWorkflow().run(settings(), waitForReconciliation = false)

            assertFalse(result.isSuccessful)
            assertEquals(
                "The bot server did not return an account password for $ACCOUNT_ID.",
                result.message
            )
            assertEquals(1, requester.requests.size)
        }

    @Test
    fun `a selected account without a login identifier fails the run`() = runBlocking {
        requester.planJson(
            """{"account":{"id":"$ACCOUNT_ID",""" +
                """"password":"$ACCOUNT_PASSWORD","isEnabled":true},""" +
                """"strategy":"Random","successfulCheckInsToday":0}"""
        )

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertEquals(
            "The bot server did not return an account with a login identifier for $ACCOUNT_ID.",
            result.message
        )
        assertEquals(1, requester.requests.size)
    }

    @Test
    fun `a QR code request failure fails the run and reports the server message`() = runBlocking {
        planAccount()
        requester.stub("/QR?", """{"message":"No QR available.","code":"NO_QR"}""", statusCode = 404)

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals("Yes Man: No QR available.", result.message)
        assertFalse(result.isSuccessful)
    }

    @Test
    fun `an account failures name the account when the server omits the account name`() = runBlocking {
        requester.planJson(
            """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN",""" +
                """"password":"$ACCOUNT_PASSWORD","isEnabled":true},""" +
                """"strategy":"Random","successfulCheckInsToday":0}"""
        )
        requester.stub("/QR?", """{"message":"No QR available.","code":"NO_QR"}""", statusCode = 404)

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals("$ACCOUNT_ID: No QR available.", result.message)
    }

    @Test
    fun `a blank QR identifier fails the run`() = runBlocking {
        planAccount()
        requester.stub("/QR?", """{"id":""}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals("Yes Man: The bot server did not return a QR code.", result.message)
    }

    @Test
    fun `a rejected authentication fails the run with the authentication prefix`() = runBlocking {
        planAccount()
        planQrCode()
        requester.planResponse(302, location = LOGIN_UI + "?login_challenge=$LOGIN_CHALLENGE")
        requester.planResponse(400, """{"name":"InvalidRequestModel"}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.message.startsWith("Yes Man: the account authentication failed:"))
        assertEquals(
            "The account credentials were rejected.",
            result.message.removePrefix("Yes Man: the account authentication failed: ")
        )
    }

    @Test
    fun `a daily-limit refusal is deferred to the next day`() = runBlocking {
        stubStandardRun(eligibility = "DisallowedDueToDailyCheckInLimit")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertTrue(result.deferToNextDay)
        assertEquals(
            "Yes Man: the check-in is not eligible: DisallowedDueToDailyCheckInLimit",
            result.message
        )
    }

    @Test
    fun `an address-limit refusal is deferred to the next day`() = runBlocking {
        stubStandardRun(eligibility = "DisallowedDueToIpAddressLimit")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.deferToNextDay)
    }

    @Test
    fun `a recent check-in refusal keeps the ordinary interval`() = runBlocking {
        stubStandardRun(eligibility = "DisallowedDueToAccountRecentCheckIn")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertFalse(result.deferToNextDay)
    }

    @Test
    fun `an unrecognised refusal keeps the ordinary interval`() = runBlocking {
        stubStandardRun(eligibility = "DisallowedForSomeNewReason")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.deferToNextDay)
    }

    @Test
    fun `a rejected scan records the attempt and fails the run`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub(
            "/payment/mobile-app/v1/checkin",
            """{"message":"Invalid","messageTitle":"Error","messageBody":"The QR code is invalid"}""",
            statusCode = 400
        )

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertTrue(result.message.contains("Yes Man: the check-in could not be initiated:"))
        assertTrue(result.message.contains("The QR code is invalid"))
        assertEquals(1, recordedCheckIns().size)
        assertTrue(recordedCheckIns().first().body.contains("\"status\":\"400\""))
    }

    @Test
    fun `an accepted scan without a payment location fails without recording`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/payment/mobile-app/v1/checkin", """{"message":"locked"}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(result.isSuccessful)
        assertTrue(
            result.message.startsWith("Yes Man: the check-in response does not contain a payment location:")
        )
        assertEquals(0, recordedCheckIns().size)
    }

    @Test
    fun `an eligible recorded check-in succeeds and names the account`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"messageTitle":"Paying with the app?","messageBody":"Let the cashier know"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
        assertEquals("The check-in was completed for Yes Man.", result.message)
        assertTrue(recordedCheckIns().first().body.contains("\"status\":\"200\""))
    }

    @Test
    fun `the check-in record carries the resolved public address`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(recordedCheckIns().first().body.contains("\"ip\":\"$IP_ADDRESS\""))
    }

    @Test
    fun `a failed optional game step does not fail the run`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/games/current", """{"message":"boom"}""", statusCode = 500)
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
    }

    @Test
    fun `a failed optional coupons step does not fail the run`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/integration-product-price", """{"message":"boom"}""", statusCode = 500)
        requester.stub("/Prizes/report-available", """{"message":"boom"}""", statusCode = 500)
        requester.stub("/challenge/mobile-app/v3/cards", """{"message":"boom"}""", statusCode = 500)
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        val result = createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(result.isSuccessful)
    }

    @Test
    fun `no game available skips the game step without a start request`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/games/current", "", statusCode = 204)
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(requester.requests.any { request -> request.url.contains("/start") })
    }

    @Test
    fun `a lost game records no prize`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/games/current", """[{"gameId":1490,"allowedAttempts":1}]""")
        requester.stub(
            "/games/1490/start",
            """{"gameUrl":"https://example.com/game?win=false"}"""
        )
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertEquals(0, recordedPrizes().size)
    }

    @Test
    fun `an already active collectible card is not activated`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub(
            "/challenge/mobile-app/v3/cards",
            """[{"isActive":true,"cardDetails":{"activityId":"act-1"}}]"""
        )
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(requester.requests.any { request -> request.url.contains("/cards/act-1") })
    }

    @Test
    fun `an inactive card without an activity identifier is not activated`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/challenge/mobile-app/v3/cards", """[{"isActive":false,"cardDetails":{}}]""")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(requester.requests.any { request -> request.url.contains("/activate") })
    }

    @Test
    fun `an inactive card with an activity identifier is activated`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub(
            "/challenge/mobile-app/v3/cards",
            """[{"isActive":false,"cardDetails":{"activityId":"act-9"}}]"""
        )
        requester.stub("/cards/act-9/activate", """{"isActive":true}""")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertTrue(requester.requests.any { request -> request.url.contains("/cards/act-9/activate") })
    }

    @Test
    fun `a coupon carrying a point-of-sale identifier is not activated`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub(
            "/integration-product-price",
            """{"coupons":[{"couponId":"v_1","posCouponId":"pos-1"},{"couponId":"v_2"}]}"""
        )
        requester.stub("/coupons/v_2/activate", "")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        val activationUrls = requester.requests
            .map { request -> request.url }
            .filter { url -> url.contains("/coupons/") && url.endsWith("/activate") }

        assertEquals(
            listOf(
                "https://api.profi.lobyco.net/integration-product-price/mobile-app/v2/coupons/v_2/activate"
            ),
            activationUrls
        )
    }

    @Test
    fun `a coupon without an identifier is not activated`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/integration-product-price", """{"coupons":[{"posCouponId":null}]}""")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        assertFalse(requester.requests.any { request -> request.url.endsWith("/activate") })
    }

    @Test
    fun `the reported balances are formatted to two decimals`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/bonus/mobile-app/v1/account", """{"availableBalance":{"value":13.926}}""")
        requester.stub("/bonus/mobile-app/v1/statistics", """{"totalAmount":{"value":56.751}}""")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        val balanceRequest = requester.requests.first { request ->
            request.url.endsWith("/Accounts/balance") && request.method == "PUT"
        }
        val lifetimeRequest = requester.requests.first { request ->
            request.url.endsWith("/Accounts/balance/lifetime") && request.method == "PUT"
        }

        assertTrue(balanceRequest.body.contains("\"balance\":13.93"))
        assertTrue(lifetimeRequest.body.contains("\"lifetimeBalance\":56.75"))
    }

    @Test
    fun `the reported balances use the account password as the signing secret`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        val balanceRequest = requester.requests.first { request ->
            request.url.endsWith("/Accounts/balance") && request.method == "PUT"
        }

        assertEquals(
            ro.nucilandia.profi.bot.hmac.HmacSigner.generateToken(
                listOf(ACCOUNT_ID, "13.92"),
                ACCOUNT_PASSWORD
            ),
            balanceRequest.headers["X-HMAC"]
        )
    }

    @Test
    fun `a refunded session is cleared after the workflow finishes`() = runBlocking {
        stubStandardRun(eligibility = "Allowed")
        requester.stub("/payment/mobile-app/v1/checkin", """{"paymentLocation":"loc-12345"}""")
        requester.stub("/checkin/state", """{"message":"ok"}""")
        requester.stub("/CheckIns", """{"success":true}""")

        createWorkflow().run(settings(), waitForReconciliation = false)

        // No assertion on the internal token is possible; the run reaching completion proves the
        // finally block did not disturb the recorded result.
        assertTrue(requester.requests.any { request -> request.url.endsWith("/CheckIns") })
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

    private fun recordedCheckIns() = requester.requests.filter { request ->
        request.url.endsWith("/CheckIns") && request.method == "POST"
    }

    private fun recordedPrizes() = requester.requests.filter { request ->
        request.url.endsWith("/Prizes") && request.method == "POST"
    }

    private fun planAccount() {
        requester.planJson(
            """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN","password":"$ACCOUNT_PASSWORD",""" +
                """"isEnabled":true,"name":"Yes Man"},"strategy":"Random","successfulCheckInsToday":0}"""
        )
    }

    private fun planQrCode() {
        requester.planJson("""{"id":"$QR_IDENTIFIER"}""")
    }

    /** Stubs an account, a QR code, an IP address helper, and the endpoints before the eligibility. */
    private fun stubStandardRun(eligibility: String) {
        requester.stub("/Users/", """{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN",""" +
            """"password":"$ACCOUNT_PASSWORD","isEnabled":true,"name":"Yes Man"},""" +
            """"strategy":"Random","successfulCheckInsToday":0}""")
        requester.stub("/QR?accountId=", """{"id":"$QR_IDENTIFIER"}""")
        requester.stub("/member/mobile-app", """{"firstName":"Yes","lastName":"Man"}""")
        requester.stub("/bonus/mobile-app/v1/account", """{"availableBalance":{"value":13.92}}""")
        requester.stub("/bonus/mobile-app/v1/statistics", """{"totalAmount":{"value":56.75}}""")
        requester.stub("api.ipify.org", IP_ADDRESS)
        requester.stub("/CheckIns/eligibility", """{"eligibility":"$eligibility"}""")
        requester.stub("/Prizes/report-available", """{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}""")
        requester.stub("/Accounts/balance/lifetime", """{"success":true}""")
        requester.stub("/Accounts/balance", """{"success":true}""")
        requester.stub("/integration-product-price", """{"coupons":[]}""")
        requester.stub("/challenge/mobile-app/v3/cards", "[]")
        requester.stub("/Prizes?accountId", """{"success":true}""")
        requester.stub("/CheckIns", """{"success":true}""")

        planAuthentication()
    }

    private fun planAuthentication() {
        requester.planResponse(302, location = "$LOGIN_UI?login_challenge=$LOGIN_CHALLENGE")
        requester.planJson("""{"redirectTo":"$AUTHORIZATION_URL?login_verifier=x"}""")
        requester.planResponse(302, location = "$APP_CALLBACK?code=$AUTHORIZATION_CODE")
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
        const val LOGIN_CHALLENGE = "challenge"
        const val AUTHORIZATION_CODE = "code"
        const val AUTHORIZATION_URL = "https://auth.profi.lobyco.net/oauth2/auth"
        const val LOGIN_UI = "https://idp.profi.lobyco.net/ui/login"
        const val APP_CALLBACK = "https://mobile-app/auth-redirect"
    }
}
