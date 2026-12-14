package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.network.ApiException

/**
 * Verifies the exact request contract of every bot server endpoint.
 *
 * Each assertion pins the method, path, query string, payload, and the presence of the signed
 * header set, so that a change to the contract is caught without a live server.
 */
class BotServerClientTests {

    private val requester = FakeHttpRequester()
    private val client = BotServerClient(requester)

    @Test
    fun `the accounts request uses the user accounts path and no HMAC`() {
        requester.planJson("""{"accounts":[]}""")

        client.getAccounts(BASE_URL, API_KEY, USERNAME)

        val request = requester.lastRequest

        assertEquals("GET", request.method)
        assertEquals("$BASE_URL/Users/$USERNAME/accounts", request.url)
        assertEquals("Bearer $API_KEY", request.headers["Authorization"])
        assertEquals(false, request.headers.containsKey("X-HMAC"))
    }

    @Test
    fun `the account request carries the credentials as query parameters`() {
        requester.planJson("""{"accountId":"$ACCOUNT_ID"}""")

        client.getAccount(BASE_URL, API_KEY, USERNAME, USER_PASSWORD, ACCOUNT_ID)

        val request = requester.lastRequest

        assertEquals("GET", request.method)
        assertEquals("$BASE_URL/Accounts/$ACCOUNT_ID", request.url.substringBefore('?'))
        assertTrue(request.query.contains("username=$USERNAME"))
        assertTrue(request.query.contains("password=$USER_PASSWORD"))
    }

    @Test
    fun `the QR request signs only the account identifier`() {
        requester.planJson("""{"id":"$QR_IDENTIFIER"}""")

        client.getRandomQrCode(BASE_URL, API_KEY, ACCOUNT_ID, ACCOUNT_PASSWORD)

        val request = requester.lastRequest

        assertEquals("GET", request.method)
        assertEquals("$BASE_URL/QR?accountId=$ACCOUNT_ID", request.url)
        assertEquals(
            HMAC_QR,
            request.headers["X-HMAC"]
        )
    }

    @Test
    fun `the eligibility request signs the account, QR code and address in order`() {
        requester.planJson("""{"eligibility":"Allowed"}""")

        client.getCheckInEligibility(
            BASE_URL,
            API_KEY,
            ACCOUNT_ID,
            QR_IDENTIFIER,
            IP_ADDRESS,
            ACCOUNT_PASSWORD
        )

        val request = requester.lastRequest

        assertEquals("GET", request.method)
        assertTrue(request.url.startsWith("$BASE_URL/CheckIns/eligibility"))
        assertTrue(request.query.contains("accountId=$ACCOUNT_ID"))
        assertTrue(request.query.contains("qr=$QR_IDENTIFIER"))
        assertTrue(request.query.contains("ip=$IP_ADDRESS"))
        assertEquals(HMAC_ELIGIBILITY, request.headers["X-HMAC"])
    }

    @Test
    fun `the check-in record posts the six signed fields in order`() {
        requester.planResponse(200, """{"success":true}""")

        client.recordCheckIn(
            baseUrl = BASE_URL,
            apiKey = API_KEY,
            accountId = ACCOUNT_ID,
            qrCodeIdentifier = QR_IDENTIFIER,
            timestamp = TIMESTAMP,
            status = STATUS,
            responseMessage = RESPONSE_MESSAGE,
            ipAddress = IP_ADDRESS,
            accountPassword = ACCOUNT_PASSWORD
        )

        val request = requester.lastRequest

        assertEquals("POST", request.method)
        assertEquals("$BASE_URL/CheckIns", request.url)
        assertEquals(
            """{"accountId":"$ACCOUNT_ID","qr":"$QR_IDENTIFIER","timestamp":"$TIMESTAMP",""" +
                """"status":"$STATUS","response":"$RESPONSE_MESSAGE","ip":"$IP_ADDRESS"}""",
            request.body
        )
        assertEquals(HMAC_CHECK_IN, request.headers["X-HMAC"])
    }

    @Test
    fun `the balance update puts the amount as a JSON number`() {
        requester.planResponse(200, """{"success":true}""")

        client.updateBalance(BASE_URL, API_KEY, ACCOUNT_ID, "13.92", ACCOUNT_PASSWORD)

        val request = requester.lastRequest

        assertEquals("PUT", request.method)
        assertEquals("$BASE_URL/Accounts/balance", request.url)
        // A JSON number rather than a string, which is what the server's decimal binding expects.
        assertEquals("""{"accountId":"$ACCOUNT_ID","balance":13.92}""", request.body)
        assertEquals(HMAC_BALANCE, request.headers["X-HMAC"])
    }

    @Test
    fun `the lifetime balance update uses the lifetime path and field`() {
        requester.planResponse(200, """{"success":true}""")

        client.updateLifetimeBalance(BASE_URL, API_KEY, ACCOUNT_ID, "56.75", ACCOUNT_PASSWORD)

        val request = requester.lastRequest

        assertEquals("PUT", request.method)
        assertEquals("$BASE_URL/Accounts/balance/lifetime", request.url)
        assertEquals("""{"accountId":"$ACCOUNT_ID","lifetimeBalance":56.75}""", request.body)
        assertEquals(HMAC_LIFETIME_BALANCE, request.headers["X-HMAC"])
    }

    @Test
    fun `the prize report posts the identifiers as a JSON array`() {
        requester.planJson("""{"accountId":"$ACCOUNT_ID","availablePrizeIds":[],"updatedCount":0}""")

        client.reportAvailablePrizes(
            BASE_URL,
            API_KEY,
            ACCOUNT_ID,
            listOf("a", "b"),
            ACCOUNT_PASSWORD
        )

        val request = requester.lastRequest

        assertEquals("POST", request.method)
        assertEquals("$BASE_URL/Prizes/report-available", request.url)
        assertEquals("""{"accountId":"$ACCOUNT_ID","availablePrizeIds":["a","b"]}""", request.body)
        assertEquals(HMAC_PRIZE_REPORT, request.headers["X-HMAC"])
    }

    @Test
    fun `the prize record posts the seven signed fields including the image URL`() {
        requester.planJson("""{"success":true}""")

        client.recordPrize(
            baseUrl = BASE_URL,
            apiKey = API_KEY,
            accountId = ACCOUNT_ID,
            prizeIdentifier = PRIZE_IDENTIFIER,
            timestamp = TIMESTAMP,
            item = "Nescafe 200 g",
            expirationDate = "2026-11-20T22:59:00+02:00",
            quantity = 2,
            itemImageUrl = "https://example.com/image.jpg",
            accountPassword = ACCOUNT_PASSWORD
        )

        val request = requester.lastRequest

        assertEquals("POST", request.method)
        assertEquals("$BASE_URL/Prizes", request.url)
        assertEquals(
            """{"id":"$PRIZE_IDENTIFIER","timestamp":"$TIMESTAMP","accountId":"$ACCOUNT_ID",""" +
                """"item":"Nescafe 200 g","expirationDate":"2026-11-20T22:59:00+02:00",""" +
                """"quantity":2,"itemImageURL":"https://example.com/image.jpg"}""",
            request.body
        )
        assertEquals(HMAC_PRIZE_RECORD, request.headers["X-HMAC"])
    }

    @Test
    fun `the prize record signs a missing image URL as the empty value`() {
        requester.planJson("""{"success":true}""")

        client.recordPrize(
            baseUrl = BASE_URL,
            apiKey = API_KEY,
            accountId = ACCOUNT_ID,
            prizeIdentifier = PRIZE_IDENTIFIER,
            timestamp = TIMESTAMP,
            item = "Nescafe 200 g",
            expirationDate = "2026-11-20T22:59:00+02:00",
            quantity = 2,
            itemImageUrl = null,
            accountPassword = ACCOUNT_PASSWORD
        )

        val request = requester.lastRequest

        assertEquals("$BASE_URL/Prizes", request.url)
        assertTrue(request.body.endsWith("\"quantity\":2,\"itemImageURL\":null}"))
        assertEquals(HMAC_PRIZE_RECORD_NO_IMAGE, request.headers["X-HMAC"])
    }

    @Test
    fun `every request carries the client identifier, request identifier and timestamp`() {
        requester.planJson("""{"accounts":[]}""")

        client.getAccounts(BASE_URL, API_KEY, USERNAME)

        val request = requester.lastRequest

        assertTrue(request.headers["X-Client-Id"]?.startsWith("profi-bot-android_") == true)
        assertEquals(36, request.headers["X-Request-Id"]?.length)
        assertEquals(
            request.headers["X-Request-Id"],
            request.headers["X-Request-Id"]?.uppercase()
        )
        assertTrue(TIMESTAMP_PATTERN.matches(request.headers["X-Timestamp"].orEmpty()))
    }

    @Test
    fun `a rejected request reports the server message and code`() {
        requester.planResponse(403, """{"success":false,"message":"Forbidden.","code":"UNAUTHORISED"}""")

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        failure as ApiException
        assertEquals("Forbidden.", failure.message)
        assertEquals(403, failure.statusCode)
        assertEquals("UNAUTHORISED", failure.errorCode)
        assertTrue(failure.isAuthenticationFailure)
    }

    @Test
    fun `a rejected request never leaks the API key into the message`() {
        requester.planResponse(
            403,
            """{"success":false,"message":"Invalid key $API_KEY","code":"UNAUTHORISED"}"""
        )

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull() as ApiException

        assertEquals(false, failure.message?.contains(API_KEY))
    }

    @Test
    fun `an unparseable error body still yields an API exception`() {
        requester.planResponse(500, "<html>Server error</html>")

        val failure = runCatching { client.getAccounts(BASE_URL, API_KEY, USERNAME) }
            .exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(500, (failure as ApiException).statusCode)
    }

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "hori"
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val QR_IDENTIFIER = "2206827229657"
        const val IP_ADDRESS = "0.0.0.0"
        const val TIMESTAMP = "2026-11-11 18:58 +0200"
        const val STATUS = "200"
        const val RESPONSE_MESSAGE = "None / Paying with the app? / Let the cashier know"

        // Produced by the reference Python client, so these pin the signer rather than the test.
        const val HMAC_QR =
            "4MN%D0%9BHEXlVSKMvMMzE1TfIY9BY0kvA4UW%D0%BB4tmHS%D0%BBbV26Wil6xsho533GYS7pE7f%D0%9B2%D0%9BxMCHdihv77x6tjNK%D0%9B9vyaaa"
        const val HMAC_ELIGIBILITY =
            "XuknWVjsCHM%D0%BBMrUnAwofY%D0%9BWpUS9qucTDxvrG%D0%BBMtcQT8GNscpd2h%D0%BBtEh%D0%BBeKmRvjQImsJHJqmlzt5%D0%9BRM47PE5rKWaa"
        const val HMAC_CHECK_IN =
            "5RdD6LiMmxHcwkPPBvEFISNroa1gSpQFp7TDG0fUYQx5fBTbPgbhHFy0fzzDkACI654noUXyjP0lgICgnbGY7qaa"
        const val HMAC_BALANCE =
            "GdO2MDCiybXuMkz1JV5ScMRaVgiUcVSUcuMNAEMo9%D0%9BJznOf%D0%BBEQPUPfEtPvPBty7Mwt1dul0aTWE8RksUXqYA6Waa"
        const val HMAC_LIFETIME_BALANCE =
            "Fgz1aFLrMnFioXvve50k7HBJ7kZgoxmA%D0%BBX23uxq%D0%BBiGfby3zfpxjXxbHacdduw%D0%BBsP9Sen0vmddyNUsBpYflRt3qaa"
        const val HMAC_PRIZE_REPORT =
            "vrVs9iS0GzuHumLfHvkrKXsiyFyd%D0%BBm5RHZ6NOcrhyzu0zZz93zH5op3f6ukAslIO9ewZ%D0%9Bdl6gEVEzdXk4fXyVqaa"
        const val HMAC_PRIZE_RECORD =
            "jej6aiJjbaTTYJtmMyfI2FBrhyUkliEQZASZhlv%D0%9BMuSUsRdP9e%D0%9B20evBdLZsYAV5IvTMCP0XToTZXBYr%D0%BBjZQ8aaa"
        const val HMAC_PRIZE_RECORD_NO_IMAGE =
            "tedJvWWF0Xahc%D0%9BpnKF%D0%BBTHj97rnA3YcMghqSuqguhP%D0%9B18edMhEP3JGATWTOUnZUNsdqUs8VYtlhhOxhM4zFee%D0%BBqaa"
        const val PRIZE_IDENTIFIER = "550e8400-e29b-41d4-a716-446655440000"
        val TIMESTAMP_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} [+-]\\d{4}$")
    }
}
