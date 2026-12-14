package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.hmac.HmacSigner
import ro.nucilandia.profi.bot.network.ApiException

/**
 * Verifies the remaining bot server client contract: encoding, masking, and error handling.
 */
class BotServerClientEdgeCaseTests {

    private val requester = FakeHttpRequester()
    private val client = BotServerClient(requester)

    @Test
    fun `a username with a space is encoded as percent-20 in the path`() {
        requester.planJson("""{"accounts":[]}""")

        client.getAccounts(BASE_URL, API_KEY, "hori man")

        assertEquals("$BASE_URL/Users/hori%20man/accounts", requester.lastRequest.url)
    }

    @Test
    fun `a username with a slash is encoded in the path`() {
        requester.planJson("""{"accounts":[]}""")

        client.getAccounts(BASE_URL, API_KEY, "a/b")

        assertEquals("$BASE_URL/Users/a%2Fb/accounts", requester.lastRequest.url)
    }

    @Test
    fun `a query value with a space keeps the plus encoding`() {
        requester.planJson("""{"accountId":"$ACCOUNT_ID"}""")

        client.getAccount(BASE_URL, API_KEY, "hori man", "p@ss word", ACCOUNT_ID)

        assertTrue(requester.lastRequest.query.contains("username=hori+man"))
        assertTrue(requester.lastRequest.query.contains("password=p%40ss+word"))
    }

    @Test
    fun `an account identifier with a space is encoded in the path`() {
        requester.planJson("""{"accountId":"$ACCOUNT_ID"}""")

        client.getAccount(BASE_URL, API_KEY, USERNAME, USER_PASSWORD, "acc 1")

        assertTrue(requester.lastRequest.url.contains("/Accounts/acc%201?"))
    }

    @Test
    fun `the parsed accounts are returned`() {
        requester.planJson(
            """{"accounts":[{"id":"1","isEnabled":true},{"accountId":"2","balance":4.5}]}"""
        )

        val accounts = client.getAccounts(BASE_URL, API_KEY, USERNAME)

        assertEquals(2, accounts.size)
        assertEquals("1", accounts[0].identifier)
        assertEquals("2", accounts[1].identifier)
        assertEquals(4.5, accounts[1].balance, 0.0)
    }

    @Test
    fun `a single account response is parsed`() {
        requester.planJson("""{"accountId":"$ACCOUNT_ID","name":"Yes Man","balance":13.92}""")

        val account = client.getAccount(BASE_URL, API_KEY, USERNAME, USER_PASSWORD, ACCOUNT_ID)

        assertEquals(ACCOUNT_ID, account.identifier)
        assertEquals("Yes Man", account.name)
    }

    @Test
    fun `a QR response is parsed`() {
        requester.planJson("""{"id":"$QR_IDENTIFIER","storeName":"Profi City","enabled":true}""")

        val qrCode = client.getRandomQrCode(BASE_URL, API_KEY, ACCOUNT_ID, ACCOUNT_PASSWORD)

        assertEquals(QR_IDENTIFIER, qrCode.identifier)
        assertEquals("Profi City", qrCode.storeName)
        assertTrue(qrCode.isEnabled)
    }

    @Test
    fun `an eligibility response is parsed`() {
        requester.planJson("""{"eligibility":"DisallowedDueToDailyCheckInLimit"}""")

        val eligibility = client.getCheckInEligibility(
            BASE_URL, API_KEY, ACCOUNT_ID, QR_IDENTIFIER, "203.0.113.7", ACCOUNT_PASSWORD
        )

        assertEquals("DisallowedDueToDailyCheckInLimit", eligibility.eligibility)
        assertFalse(eligibility.isAllowed)
    }

    @Test
    fun `an available prizes report returns the server response`() {
        requester.planJson(
            """{"accountId":"$ACCOUNT_ID","availablePrizeIds":["a"],"count":1,"updatedCount":1}"""
        )

        val response = client.reportAvailablePrizes(
            BASE_URL, API_KEY, ACCOUNT_ID, listOf("a", "b"), ACCOUNT_PASSWORD
        )

        assertEquals(listOf("a"), response.availablePrizeIds)
        assertEquals(1, response.count)
        assertEquals(1, response.updatedCount)
    }

    @Test
    fun `an empty available prizes report signs the empty joined collection`() {
        requester.planJson("""{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}""")

        client.reportAvailablePrizes(BASE_URL, API_KEY, ACCOUNT_ID, emptyList(), ACCOUNT_PASSWORD)

        assertEquals(
            HmacSigner.generateToken(listOf(ACCOUNT_ID, ""), ACCOUNT_PASSWORD),
            requester.lastRequest.headers["X-HMAC"]
        )
        assertEquals(
            """{"accountId":"$ACCOUNT_ID","availablePrizeIds":[]}""",
            requester.lastRequest.body
        )
    }

    @Test
    fun `a balance with trailing zeroes is sent as a JSON number`() {
        requester.planResponse(200, """{"success":true}""")

        client.updateBalance(BASE_URL, API_KEY, ACCOUNT_ID, "10.00", ACCOUNT_PASSWORD)

        assertEquals("""{"accountId":"$ACCOUNT_ID","balance":10.00}""", requester.lastRequest.body)
    }

    @Test
    fun `an invalid balance propagates the number parsing failure`() {
        val failure = runCatching {
            client.updateBalance(BASE_URL, API_KEY, ACCOUNT_ID, "not-a-number", ACCOUNT_PASSWORD)
        }.exceptionOrNull()

        assertTrue(failure is NumberFormatException)
        assertEquals(0, requester.requests.size)
    }

    @Test
    fun `an invalid lifetime balance propagates the number parsing failure`() {
        val failure = runCatching {
            client.updateLifetimeBalance(BASE_URL, API_KEY, ACCOUNT_ID, "", ACCOUNT_PASSWORD)
        }.exceptionOrNull()

        assertTrue(failure is NumberFormatException)
    }

    @Test
    fun `a blank server error message falls back to the operation and status`() {
        requester.planResponse(502, """{"success":false,"message":"  ","code":null}""")

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull() as ApiException

        assertEquals("The accounts request failed with HTTP 502.", failure.message)
        assertEquals(502, failure.statusCode)
        assertNull(failure.errorCode)
    }

    @Test
    fun `an absent server error message falls back`() {
        requester.planResponse(404, """{"success":false}""")

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull() as ApiException

        assertEquals("The accounts request failed with HTTP 404.", failure.message)
    }

    @Test
    fun `every occurrence of the API key is masked in an error message`() {
        requester.planResponse(400, """{"message":"$API_KEY and again $API_KEY","code":"BAD"}""")

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull() as ApiException

        assertEquals("*** and again ***", failure.message)
    }

    @Test
    fun `a non-JSON success body becomes an unexpected-response exception`() {
        requester.planResponse(200, "<not json>")

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull() as ApiException

        assertEquals("The accounts request returned an unexpected response.", failure.message)
        assertTrue(failure.cause != null)
    }

    @Test
    fun `a write operation names itself in a parsing failure`() {
        requester.planResponse(200, """{"broken":""".trimEnd())

        val failure = runCatching {
            client.reportAvailablePrizes(BASE_URL, API_KEY, ACCOUNT_ID, listOf("a"), ACCOUNT_PASSWORD)
        }.exceptionOrNull() as ApiException

        assertEquals(
            "The available prizes report request returned an unexpected response.",
            failure.message
        )
    }

    @Test
    fun `a failed balance update reports the balance operation`() {
        requester.planResponse(409, """{"message":"Conflict.","code":"CONFLICT"}""")

        val failure = runCatching {
            client.updateBalance(BASE_URL, API_KEY, ACCOUNT_ID, "1.00", ACCOUNT_PASSWORD)
        }.exceptionOrNull() as ApiException

        assertEquals("Conflict.", failure.message)
        assertEquals("CONFLICT", failure.errorCode)
        assertFalse(failure.isAuthenticationFailure)
    }

    @Test
    fun `a 204 response counts as success for a write`() {
        requester.planResponse(204, "")

        client.updateBalance(BASE_URL, API_KEY, ACCOUNT_ID, "1.00", ACCOUNT_PASSWORD)

        assertEquals("PUT", requester.lastRequest.method)
    }

    @Test
    fun `consecutive requests carry different request identifiers`() {
        requester.planJson("""{"accounts":[]}""")
        requester.planJson("""{"accounts":[]}""")

        client.getAccounts(BASE_URL, API_KEY, USERNAME)
        val first = requester.lastRequest.headers["X-Request-Id"]
        client.getAccounts(BASE_URL, API_KEY, USERNAME)

        assertFalse(first == requester.lastRequest.headers["X-Request-Id"])
    }

    @Test
    fun `a signed request still carries the bearer and client headers`() {
        requester.planJson("""{"id":"$QR_IDENTIFIER"}""")

        client.getRandomQrCode(BASE_URL, API_KEY, ACCOUNT_ID, ACCOUNT_PASSWORD)

        assertEquals("Bearer $API_KEY", requester.lastRequest.headers["Authorization"])
        assertTrue(
            requester.lastRequest.headers["X-Client-Id"]?.startsWith("profi-bot-android_") == true
        )
    }

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "hori"
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val QR_IDENTIFIER = "2206827229657"
    }
}
