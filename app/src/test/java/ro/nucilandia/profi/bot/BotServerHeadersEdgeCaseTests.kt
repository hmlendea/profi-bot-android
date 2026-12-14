package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.BotServerHeaders
import ro.nucilandia.profi.bot.hmac.HmacSigner

/**
 * Verifies header building details and signing edge cases beyond the reference vectors.
 */
class BotServerHeadersEdgeCaseTests {

    @Test
    fun `the client identifier for a known API key is the documented hash`() {
        assertEquals(
            "profi-bot-android_9e604d1138bfe65cffd3572ce2ca10c2",
            BotServerHeaders.buildClientIdentifier("f088b27c-d1f6-4e5f-a696-330e05177a6a")
        )
    }

    @Test
    fun `the client identifier for an empty API key is the empty-string hash`() {
        assertEquals(
            "profi-bot-android_e3b0c44298fc1c149afbf4c8996fb924",
            BotServerHeaders.buildClientIdentifier("")
        )
    }

    @Test
    fun `the client identifier has the prefix and thirty-two hexadecimal characters`() {
        val identifier = BotServerHeaders.buildClientIdentifier("hori")

        assertEquals(
            "profi-bot-android_04c1521baac22db9528a3ab9850f358e",
            identifier
        )
        assertTrue(Regex("^profi-bot-android_[0-9a-f]{32}$").matches(identifier))
    }

    @Test
    fun `building headers does not mutate a previously built map`() {
        val first = BotServerHeaders.build("key-one", "client-one", TIMESTAMP)
        BotServerHeaders.build("key-two", "client-two", TIMESTAMP)

        assertEquals("Bearer key-one", first["Authorization"])
        assertEquals("client-one", first["X-Client-Id"])
    }

    @Test
    fun `the built header map contains exactly the four mandatory headers`() {
        val headers = BotServerHeaders.build(API_KEY, "client", TIMESTAMP)

        assertEquals(
            setOf("Authorization", "X-Client-Id", "X-Request-Id", "X-Timestamp"),
            headers.keys
        )
    }

    @Test
    fun `signing replaces a previous HMAC value`() {
        val headers = BotServerHeaders.build(API_KEY, "client", TIMESTAMP)

        BotServerHeaders.sign(headers, listOf("a"), ACCOUNT_PASSWORD)
        val firstToken = headers["X-HMAC"]
        BotServerHeaders.sign(headers, listOf("b"), ACCOUNT_PASSWORD)

        assertFalse(firstToken == headers["X-HMAC"])
        assertEquals(
            HmacSigner.generateToken(listOf("b"), ACCOUNT_PASSWORD),
            headers["X-HMAC"]
        )
    }

    @Test
    fun `signing an empty field list still produces a token`() {
        val headers = BotServerHeaders.build(API_KEY, "client", TIMESTAMP)

        BotServerHeaders.sign(headers, emptyList(), ACCOUNT_PASSWORD)

        assertEquals(
            HmacSigner.generateToken(emptyList(), ACCOUNT_PASSWORD),
            headers["X-HMAC"]
        )
    }

    @Test
    fun `a blank shared secret is rejected`() {
        val headers = BotServerHeaders.build(API_KEY, "client", TIMESTAMP)

        val emptyFailure = runCatching {
            BotServerHeaders.sign(headers, listOf("a"), "")
        }.exceptionOrNull()
        val blankFailure = runCatching {
            BotServerHeaders.sign(headers, listOf("a"), "   ")
        }.exceptionOrNull()

        assertTrue(emptyFailure is IllegalArgumentException)
        assertTrue(blankFailure is IllegalArgumentException)
        assertEquals("The HMAC shared secret key must not be blank.", emptyFailure?.message)
    }

    @Test
    fun `two request identifiers built back to back differ`() {
        val first = BotServerHeaders.build(API_KEY, "client", TIMESTAMP)["X-Request-Id"]
        val second = BotServerHeaders.build(API_KEY, "client", TIMESTAMP)["X-Request-Id"]

        assertFalse(first == second)
    }

    @Test
    fun `an empty field list signs the empty string`() {
        assertEquals("", HmacSigner.buildStringForSigning(emptyList()))
    }

    @Test
    fun `a single null field signs the empty-value token with its separator`() {
        assertEquals(
            "${HmacSigner.EMPTY_VALUE}${HmacSigner.FIELD_SEPARATOR}",
            HmacSigner.buildStringForSigning(listOf(null))
        )
    }

    @Test
    fun `field order changes the canonical string`() {
        assertFalse(
            HmacSigner.buildStringForSigning(listOf("a", "b")) ==
                HmacSigner.buildStringForSigning(listOf("b", "a"))
        )
    }

    @Test
    fun `a token is deterministic for the same inputs`() {
        assertEquals(
            HmacSigner.generateToken(listOf("a", "b"), ACCOUNT_PASSWORD),
            HmacSigner.generateToken(listOf("a", "b"), ACCOUNT_PASSWORD)
        )
    }

    @Test
    fun `a different secret produces a different token`() {
        assertFalse(
            HmacSigner.generateToken(listOf("a"), ACCOUNT_PASSWORD) ==
                HmacSigner.generateToken(listOf("a"), "other-secret")
        )
    }

    @Test
    fun `escaping percent-encodes spaces and reserved characters`() {
        assertEquals("a+b", HmacSigner.escape("a b"))
        assertEquals("%2F%3D%2B", HmacSigner.escape("/=+"))
        assertEquals("", HmacSigner.escape(""))
    }

    @Test
    fun `joining preserves nulls as empty-value tokens`() {
        assertEquals(
            "a${HmacSigner.FIELD_SEPARATOR}${HmacSigner.EMPTY_VALUE}${HmacSigner.FIELD_SEPARATOR}b",
            HmacSigner.joinCollection(listOf("a", null, "b"))
        )
    }

    @Test
    fun `joining a single element adds no separator`() {
        assertEquals("only", HmacSigner.joinCollection(listOf("only")))
    }

    @Test
    fun `the documented constants keep their values`() {
        assertEquals(
            "NuciSecurity.HMAC.StaticSalt.8fc5307e-c10b-40d0-b710-de79e7954358",
            HmacSigner.STATIC_SALT
        )
        assertEquals("|#FieldSeparator#|", HmacSigner.FIELD_SEPARATOR)
        assertEquals("|#EmptyValue#|", HmacSigner.EMPTY_VALUE)
    }

    private companion object {
        const val API_KEY = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        const val ACCOUNT_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
        const val TIMESTAMP = "2026-11-11 18:58 +0200"
    }
}
