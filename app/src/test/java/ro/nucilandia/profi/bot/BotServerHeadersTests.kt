package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerHeaders
import ro.nucilandia.profi.bot.time.Timestamps

/**
 * Verifies the bot server request headers.
 */
class BotServerHeadersTests {

    @Test
    fun `the bearer token carries the API key`() {
        val headers = BotServerHeaders.build(API_KEY, "profi-bot-android_test", TIMESTAMP)

        assertEquals("Bearer $API_KEY", headers["Authorization"])
    }

    @Test
    fun `the client identifier is carried unchanged`() {
        val headers = BotServerHeaders.build(API_KEY, "profi-bot-android_test", TIMESTAMP)

        assertEquals("profi-bot-android_test", headers["X-Client-Id"])
    }

    @Test
    fun `the request identifier is an uppercase GUID`() {
        val headers = BotServerHeaders.build(API_KEY, "profi-bot-android_test", TIMESTAMP)

        val requestIdentifier = headers["X-Request-Id"]

        assertEquals(requestIdentifier, requestIdentifier?.uppercase())
        assertEquals(36, requestIdentifier?.length)
    }

    @Test
    fun `the timestamp is carried unchanged`() {
        val headers = BotServerHeaders.build(API_KEY, "profi-bot-android_test", TIMESTAMP)

        assertEquals(TIMESTAMP, headers["X-Timestamp"])
    }

    @Test
    fun `an unsigned request has no HMAC header`() {
        val headers = BotServerHeaders.build(API_KEY, "profi-bot-android_test", TIMESTAMP)

        assertEquals(null, headers["X-HMAC"])
    }

    @Test
    fun `signing adds the HMAC header`() {
        val headers = BotServerHeaders.build(API_KEY, "profi-bot-android_test", TIMESTAMP)

        BotServerHeaders.sign(headers, listOf(ACCOUNT_ID), ACCOUNT_PASSWORD)

        assertEquals(
            "4MN%D0%9BHEXlVSKMvMMzE1TfIY9BY0kvA4UW%D0%BB4tmHS%D0%BBbV26Wil6xsho533GYS7pE7f%D0%9B2%D0%9BxMCHdihv77x6tjNK%D0%9B9vyaaa",
            headers["X-HMAC"]
        )
    }

    @Test
    fun `the client identifier is stable for the same API key`() {
        val firstIdentifier = BotServerHeaders.buildClientIdentifier(API_KEY)
        val secondIdentifier = BotServerHeaders.buildClientIdentifier(API_KEY)

        assertEquals(firstIdentifier, secondIdentifier)
    }

    @Test
    fun `the client identifier differs between API keys`() {
        val firstIdentifier = BotServerHeaders.buildClientIdentifier(API_KEY)
        val otherIdentifier = BotServerHeaders.buildClientIdentifier(OTHER_API_KEY)

        assertEquals(false, firstIdentifier == otherIdentifier)
    }

    @Test
    fun `the client identifier does not disclose the API key`() {
        val clientIdentifier = BotServerHeaders.buildClientIdentifier(API_KEY)

        assertEquals(false, clientIdentifier.contains(API_KEY))
    }

    @Test
    fun `the request timestamp uses the pattern the server parses`() {
        val timestamp = Timestamps.now()

        assertEquals(true, TIMESTAMP_PATTERN.matches(timestamp))
    }

    private companion object {
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val OTHER_API_KEY = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val ACCOUNT_ID = "10683819"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val TIMESTAMP = "2026-11-11 18:58 +0200"

        val TIMESTAMP_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} [+-]\\d{4}$")
    }
}