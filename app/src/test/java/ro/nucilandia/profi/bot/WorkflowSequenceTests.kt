package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.checkin.CheckInWorkflow
import ro.nucilandia.profi.bot.lobyco.LobycoClient
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.settings.AppSettings
import kotlinx.coroutines.runBlocking

/**
 * Pins the order of the bot server and Lobyco calls against the reference `profi-bot` client.
 *
 * The reference `main()` performs, in order: retrieve the account credentials, retrieve a random
 * QR code, authenticate, retrieve the profile, report the available balance, report the lifetime
 * balance, play the daily game, report the available prizes, check the collectible cards,
 * activate the available coupons, verify the check-in eligibility, scan the QR code, poll the
 * check-in state, wait five minutes, and report both balances again.
 *
 * Any reordering or omission in the workflow shows up here as a changed call sequence.
 */
class WorkflowSequenceTests {

    private val requester = FakeHttpRequester()

    @Test
    fun `an eligible check-in follows the reference sequence`() = runBlocking {
        planCompletedRun()
        val workflow = createWorkflow()

        val result = workflow.run(settings(), waitForReconciliation = false)

        assertEquals(true, result.isSuccessful)
        // The message names the first divergence, so a reordering is diagnosable at a glance.
        assertEquals(
            "The workflow diverged from the reference sequence. Unplanned: ${requester.unplannedRequests}",
            EXPECTED_CALL_SEQUENCE,
            describeCalls()
        )
    }

    private fun createWorkflow(): CheckInWorkflow {
        val transport = requester
        return CheckInWorkflow(
            botServerClient = BotServerClient(transport),
            ipAddressResolver = PublicIpAddressResolver(transport),
            transport = transport
        )
    }

    private fun settings(): AppSettings = AppSettings(
        serverBaseUrl = BASE_URL,
        username = USERNAME,
        password = USER_PASSWORD,
        apiKey = API_KEY,
        intervalMinutes = 10,
        jitterMinutes = 3,
        schedulingEnabled = true
    )

    /** Maps each recorded request to a short, readable label. */
    private fun describeCalls(): List<String> = requester.requests.map { request ->
        val url = request.url
        when {
            url.contains("/Users/") -> "GET /Users/{username}/accounts/next"
            url.endsWith("/QR?accountId=$ACCOUNT_ID") -> "GET /QR"
            url.startsWith("https://auth.profi.lobyco.net/oauth2/auth") -> "GET oauth2/auth"
            url.startsWith("https://idp.profi.lobyco.net") -> "POST idp/session"
            url.startsWith("https://auth.profi.lobyco.net/oauth2/token") -> "POST oauth2/token"
            url.contains("/member/mobile-app") -> "GET profile"
            url.endsWith("/bonus/mobile-app/v1/account?includeAvailableBalance=true&includeReservedBalance=false&includeExpiringBalance=false") ->
                "GET bonus/account"
            url.endsWith("/bonus/mobile-app/v1/statistics") -> "GET bonus/statistics"
            url.endsWith("/game/mobile-app/v1/games/current") -> "GET /game/mobile-app/v1/games/current"
            url.contains("/game/mobile-app/v1/games/") -> "POST game/start"
            url.startsWith("https://mobile-app/") -> "POST game/complete"
            url.endsWith("/coupons") -> "GET coupons"
            url.contains("/coupons/") -> "POST coupon/activate"
            url.endsWith("/cards") -> "GET cards"
            url.contains("/cards/") -> "PUT card/activate"
            url.contains("/CheckIns/eligibility") -> "GET /CheckIns/eligibility"
            url.contains("api.ipify.org") -> "GET ipify"
            url.endsWith("/payment/mobile-app/v1/checkin") -> "POST checkin"
            url.contains("/checkin/state") -> "GET checkin/state"
            url.endsWith("/CheckIns") -> "POST /CheckIns"
            url.endsWith("/Accounts/balance") -> "PUT /Accounts/balance"
            url.endsWith("/Accounts/balance/lifetime") -> "PUT /Accounts/balance/lifetime"
            url.endsWith("/Prizes/report-available") -> "POST /Prizes/report-available"
            url.endsWith("/Prizes") -> "POST /Prizes"
            else -> "OTHER $url"
        }
    }

    /** Plans the responses for a run in which the check-in succeeds. */
    private fun planCompletedRun() {
        planAuthentication()
        planupToEligibility(eligibility = "Allowed")
        requester.planJson("""{"paymentLocation":"loc-12345"}""")
        requester.planJson("""{"message":"None","messageTitle":"Paying with the app?","messageBody":"Let the cashier know"}""")
        requester.planResponse(200, """{"success":true}""")
    }

    private fun planIneligibleRun() {
        planAuthentication()
        planupToEligibility(eligibility = "DisallowedDueToAccountRecentCheckIn")
    }

    private fun planAuthentication() {
        requester.planJson("""{"account":{"id":"$ACCOUNT_ID","emailAddress":"$LOGIN_IDENTIFIER",""" +
            """"password":"$ACCOUNT_PASSWORD","isEnabled":true,"name":"Yes Man"},""" +
            """"strategy":"Random","successfulCheckInsToday":0}""")
        // The reference retrieves the random QR code before it authenticates the account.
        requester.planJson("""{"id":"$QR_IDENTIFIER"}""")
        requester.planResponse(302, location = "https://idp.profi.lobyco.net/ui/login?login_challenge=challenge")
        requester.planJson("""{"redirectTo":"https://auth.profi.lobyco.net/oauth2/auth?login_verifier=x"}""")
        requester.planResponse(302, location = "https://mobile-app/auth-redirect?code=code")
        requester.planJson("""{"access_token":"token","token_type":"Bearer","expires_in":3600}""")
    }

    /** Plans the steps that the reference performs before it evaluates the eligibility. */
    private fun planupToEligibility(eligibility: String) {
        requester.planJson("""{"firstName":"Yes","lastName":"Man"}""")
        requester.planJson("""{"availableBalance":{"value":13.92}}""")
        requester.planResponse(200, """{"success":true}""")
        requester.planJson("""{"totalAmount":{"value":56.75}}""")
        requester.planResponse(200, """{"success":true}""")
        requester.planResponse(204)
        requester.planJson("""{"coupons":[]}""")
        requester.planJson("""{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}""")
        requester.planJson("""[]""")
        requester.planJson("""{"coupons":[]}""")
        // The workflow resolves the public address before it asks the server whether the
        // check-in is eligible, because the server needs the address for the record.
        requester.planResponse(200, IP_ADDRESS)
        requester.planJson("""{"eligibility":"$eligibility"}""")
    }

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "hori"
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val LOGIN_IDENTIFIER = "bicajeanu_horia@yahoo.ro"
        const val IP_ADDRESS = "203.0.113.7"
        const val QR_IDENTIFIER = "2206827229657"

        /**
         * The reference `main()` order, with each Profi or bot server call represented once.
         *
         * The balance and lifetime balance calls appear twice because the reference repeats them
         * after the five-minute wait. The IP address is resolved before the eligibility request
         * because the server requires it for the check-in record.
         */
        val EXPECTED_CALL_SEQUENCE = listOf(
            "GET /Users/{username}/accounts/next",
            "GET /QR",
            "GET oauth2/auth",
            "POST idp/session",
            // The chain then requests the authorisation URL again; that hop answers with the
            // callback redirect that carries the code.
            "GET oauth2/auth",
            "POST oauth2/token",
            "GET profile",
            "GET bonus/account",
            "PUT /Accounts/balance",
            "GET bonus/statistics",
            "PUT /Accounts/balance/lifetime",
            "GET /game/mobile-app/v1/games/current",
            "GET coupons",
            "POST /Prizes/report-available",
            "GET cards",
            "GET coupons",
            "GET ipify",
            "GET /CheckIns/eligibility",
            "POST checkin",
            "GET checkin/state",
            "POST /CheckIns"
        )
    }
}
