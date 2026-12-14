package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.hmac.HmacSigner

/**
 * Verifies the HMAC token generation against vectors computed independently of the Kotlin code.
 *
 * The expected values were produced by a separate implementation of the documented scheme, so a
 * defect shared by the tests and the production signer cannot hide behind them.
 */
class HmacSignerIndependentVectorTests {

    @Test
    fun `three short fields with a dummy password`() {
        assertEquals(
            "RjTyAnnISYbjt7GvbbdT47b0C8Dpm8ZmVUXCptNcMUr9Y4WTiGX0K5M5rg7lEm3od4l93Q%D0%BBk%D0%BB8BZLXn5LAc5Qqaa",
            HmacSigner.generateToken(listOf("a", "b", "c"), "DummyPassword-42")
        )
    }

    @Test
    fun `an empty field list`() {
        assertEquals(
            "EzMAbMNfOG5A2egdwdzI1M2vZfplW%D0%9B37TYKpYFq%D0%BB%D0%9BXeXokEgAc2b%D0%BBT7LV8uUbV2FoIN%D0%9BCu%D0%9BlftZY5A%D0%9Bgep7q0qaa",
            HmacSigner.generateToken(emptyList(), "DummyPassword-42")
        )
    }

    @Test
    fun `a single field with a short secret`() {
        assertEquals(
            "PeMiL2lDTLfUv0nwlh%D0%9BKsh%D0%BBElZR2rkm88zFgGBplBdAZ%D0%BBaS4XpYOGWJUYKlDALAnoVNLzKOKDZQsBXLEW4q1Waaa",
            HmacSigner.generateToken(listOf("only"), "s3cret")
        )
    }

    @Test
    fun `a null and an empty field with a punctuation secret`() {
        assertEquals(
            "nngx54U2fGaDGd%D0%BBe3sQUOVeFSZlho40h3MGpR2bKTPKGOf4aIp1A62yk70B2M%D0%BBH%D0%9BBsbeqGExFWWPmNDktTJ4Dqaa",
            HmacSigner.generateToken(listOf("x", null, ""), "P@ssw0rd!")
        )
    }

    @Test
    fun `an address and a QR identifier`() {
        assertEquals(
            "%D0%9BPu3KV7VZ5KhCvhjhfQtAPHGvoc3h3%D0%9B13EX0Ld7P7XWKqtnJeI5ypszfpSQWeySQu7h7UbDj8vinHrpVE9YIAqaa",
            HmacSigner.generateToken(listOf("192.0.2.10", "2206827229657"), "account-password")
        )
    }

    @Test
    fun `a field value that contains the separator verbatim`() {
        assertEquals(
            "ZrL0WMEOtXm%D0%9BKcuqYfOAqKuLCjlDQKw1Fp3GVywfN%D0%BBixMQ%D0%BBPsOwuLCn9ncFSPjLZCrX9zRZ9AQp08Xffyd1QUaaa",
            HmacSigner.generateToken(listOf("a|#FieldSeparator#|b"), "DummyPassword-42")
        )
    }

    @Test
    fun `tokens never contain raw base64 padding or separators`() {
        val token = HmacSigner.generateToken(listOf("hello", "world"), "DummyPassword-42")

        assertFalse(token.contains("/"))
        assertFalse(token.contains("+"))
        assertFalse(token.contains("="))
        assertFalse(token.contains(" "))
        assertTrue(token.all { character -> character.isLetterOrDigit() || character == '%' })
    }

    @Test
    fun `tokens carry the case-inverted padded base64 tail`() {
        // The 64-byte hash plus two padding bytes base64-encodes to a tail of encoded
        // zero bytes, which the case inversion turns into two lower-case a characters.
        val token = HmacSigner.generateToken(listOf("hello"), "DummyPassword-42")

        assertTrue(token.endsWith("aa"))
        assertFalse(token.endsWith("aaa"))
    }

    @Test
    fun `swapping two fields changes the token`() {
        assertFalse(
            HmacSigner.generateToken(listOf("a", "b"), "DummyPassword-42") ==
                HmacSigner.generateToken(listOf("b", "a"), "DummyPassword-42")
        )
    }

    @Test
    fun `appending a field changes the token`() {
        assertFalse(
            HmacSigner.generateToken(listOf("a"), "DummyPassword-42") ==
                HmacSigner.generateToken(listOf("a", ""), "DummyPassword-42")
        )
    }
}
