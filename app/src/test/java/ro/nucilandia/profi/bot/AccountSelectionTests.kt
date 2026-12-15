package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy
import ro.nucilandia.profi.bot.network.ApiException

/**
 * Verifies how the account for a run is chosen.
 *
 * The bot server selects the next account of the user, so the client only forwards the configured
 * strategy name and adopts the account the server returns.
 */
class AccountSelectionTests {

    private val requester = FakeHttpRequester()
    private val client = BotServerClient(requester)

    @Test
    fun `an unknown stored strategy falls back to random`() {
        assertEquals(
            AccountSelectionStrategy.Random,
            AccountSelectionStrategy.fromStoredName("SomethingRemoved")
        )
        assertEquals(
            AccountSelectionStrategy.Random,
            AccountSelectionStrategy.fromStoredName(null)
        )
        assertEquals(
            AccountSelectionStrategy.Random,
            AccountSelectionStrategy.fromStoredName("HighestBalance")
        )
    }

    @Test
    fun `the reference spellings resolve to the least checked in strategy`() {
        for (name in listOf(
            "leastCheckedIn",
            "LeastCheckedIn",
            "least-checked-in",
            "least_checked_in",
            "leastRecentlyCheckedIn",
            "LeastRecentlyCheckedIn",
            "leastcheckedintoday",
            "LeastCheckedInToday",
            " LeastCheckedInToday "
        )) {
            assertEquals(
                AccountSelectionStrategy.LeastCheckedInToday,
                AccountSelectionStrategy.fromStoredName(name)
            )
        }
    }

    @Test
    fun `the random spellings resolve to the random strategy`() {
        for (name in listOf("random", "Random", "RANDOM", " random ")) {
            assertEquals(
                AccountSelectionStrategy.Random,
                AccountSelectionStrategy.fromStoredName(name)
            )
        }
    }

    @Test
    fun `a stored strategy name is resolved`() {
        assertEquals(
            AccountSelectionStrategy.LeastCheckedInToday,
            AccountSelectionStrategy.fromStoredName("LeastCheckedInToday")
        )
    }

    @Test
    fun `the next account request uses the next path and the strategy query and no HMAC`() {
        requester.planJson(nextAccountResponse())

        client.getNextAccount(BASE_URL, API_KEY, USERNAME, AccountSelectionStrategy.Random.name)

        val request = requester.lastRequest

        assertEquals("GET", request.method)
        assertEquals(
            "$BASE_URL/Users/$USERNAME/accounts/next?strategy=Random",
            request.url
        )
        assertEquals("Bearer $API_KEY", request.headers["Authorization"])
        assertFalse(request.headers.containsKey("X-HMAC"))
    }

    @Test
    fun `the next account request carries the least checked in strategy`() {
        requester.planJson(nextAccountResponse(strategy = "LeastCheckedInToday"))

        client.getNextAccount(
            BASE_URL,
            API_KEY,
            USERNAME,
            AccountSelectionStrategy.LeastCheckedInToday.name
        )

        assertTrue(requester.lastRequest.query.contains("strategy=LeastCheckedInToday"))
    }

    @Test
    fun `the selected account, the resolved strategy and the check-ins today are parsed`() {
        requester.planJson(nextAccountResponse(strategy = "LeastCheckedInToday", checkInsToday = 3))

        val response = client.getNextAccount(
            BASE_URL,
            API_KEY,
            USERNAME,
            AccountSelectionStrategy.LeastCheckedInToday.name
        )

        assertEquals("10683819", response.account?.identifier)
        assertEquals("dummy@example.com", response.account?.emailAddress)
        assertEquals("LeastCheckedInToday", response.strategy)
        assertEquals(3, response.successfulCheckInsToday)
    }

    @Test
    fun `a response without an account parses to a null account`() {
        requester.planJson("""{"account":null,"strategy":"Random","successfulCheckInsToday":0}""")

        val response = client.getNextAccount(BASE_URL, API_KEY, USERNAME, "Random")

        assertEquals(null, response.account)
    }

    @Test
    fun `a rejected next account request reports the server message and code`() {
        requester.planResponse(
            500,
            """{"success":false,"message":"An internal server error has occurred.","code":"INTERNAL_SERVER_ERROR"}"""
        )

        val failure = runCatching {
            client.getNextAccount(BASE_URL, API_KEY, USERNAME, "Random")
        }.exceptionOrNull()

        assertTrue(failure is ApiException)
        failure as ApiException
        assertEquals("An internal server error has occurred.", failure.message)
        assertEquals(500, failure.statusCode)
        assertEquals("INTERNAL_SERVER_ERROR", failure.errorCode)
    }

    private fun nextAccountResponse(
        strategy: String = "Random",
        checkInsToday: Int = 0
    ): String = """{"account":{"id":"10683819","emailAddress":"dummy@example.com",""" +
        """"password":"DummyPassword-42","isEnabled":true,"name":"Yes Man"},""" +
        """"strategy":"$strategy","successfulCheckInsToday":$checkInsToday}"""

    private companion object {
        const val BASE_URL = "https://profi.example.com"
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val USERNAME = "Angetenar"
    }
}