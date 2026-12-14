package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.ServerUrlValidation
import ro.nucilandia.profi.bot.network.ServerUrlValidator

/**
 * Verifies server URL validation beyond the cases already covered by the first suite.
 */
class ServerUrlValidatorEdgeCaseTests {

    @Test
    fun `a URL with only a scheme separator is malformed`() {
        assertEquals(failure("://"), ServerUrlValidator.Failure.Malformed)
    }

    @Test
    fun `a URL without any separator is malformed`() {
        assertEquals(failure("profi.example.com"), ServerUrlValidator.Failure.Malformed)
        assertEquals(failure("https:profi.example.com"), ServerUrlValidator.Failure.Malformed)
    }

    @Test
    fun `a scheme of only a letter is inspected`() {
        assertEquals(failure("a://profi.example.com"), ServerUrlValidator.Failure.UnsupportedScheme)
    }

    @Test
    fun `uppercase schemes are still supported`() {
        assertTrue(isValid("HTTPS://profi.example.com"))
        assertTrue(isValid("Http://localhost"))
    }

    @Test
    fun `a URL with several trailing slashes is normalised`() {
        assertEquals(
            ServerUrlValidation.Valid("https://profi.example.com"),
            ServerUrlValidator.validate("https://profi.example.com///")
        )
    }

    @Test
    fun `a URL with a port keeps it`() {
        assertEquals(
            ServerUrlValidation.Valid("https://profi.example.com:8443"),
            ServerUrlValidator.validate("https://profi.example.com:8443")
        )
    }

    @Test
    fun `a query string without a value is still not a base URL`() {
        assertEquals(failure("https://profi.example.com?"), ServerUrlValidator.Failure.NotABaseUrl)
    }

    @Test
    fun `a fragment is carried into the normalised URL`() {
        // The validator checks only the path and the query, so a fragment survives into the
        // normalised value verbatim; this pins that behaviour.
        assertEquals(
            ServerUrlValidation.Valid("https://profi.example.com#section"),
            ServerUrlValidator.validate("https://profi.example.com#section")
        )
    }

    @Test
    fun `an https URL on a private host is accepted`() {
        assertTrue(isValid("https://192.168.1.50"))
        assertTrue(isValid("https://10.0.0.5"))
    }

    @Test
    fun `an https URL on a public host is accepted`() {
        assertTrue(isValid("https://8.8.8.8"))
    }

    @Test
    fun `cleartext on a subdomain of localhost is not trusted`() {
        assertEquals(failure("http://sub.localhost"), ServerUrlValidator.Failure.Insecure)
    }

    @Test
    fun `cleartext loopback addresses are accepted`() {
        assertTrue(isValid("http://127.255.255.254"))
        assertTrue(isValid("http://127.0.0.2:8080"))
    }

    @Test
    fun `the 172 range boundaries are respected`() {
        assertTrue(ServerUrlValidator.isPrivateHost("172.16.0.0"))
        assertTrue(ServerUrlValidator.isPrivateHost("172.31.255.255"))
        assertFalse(ServerUrlValidator.isPrivateHost("172.15.255.255"))
        assertFalse(ServerUrlValidator.isPrivateHost("172.32.0.0"))
    }

    @Test
    fun `an unparseable 172 host is not private`() {
        assertFalse(ServerUrlValidator.isPrivateHost("172.abc.0.1"))
        assertFalse(ServerUrlValidator.isPrivateHost("172."))
    }

    @Test
    fun `private hosts ignore surrounding whitespace and brackets`() {
        assertTrue(ServerUrlValidator.isPrivateHost("  192.168.0.1  "))
        assertTrue(ServerUrlValidator.isPrivateHost("[::1]"))
        assertTrue(ServerUrlValidator.isPrivateHost("[127.0.0.1]"))
    }

    @Test
    fun `a host that merely starts with a private prefix is private by the lexical rule`() {
        // The check is deliberately lexical, so a hostname beginning with a private prefix
        // is treated as private even though it is not an address in that range.
        assertTrue(ServerUrlValidator.isPrivateHost("192.168.evil.example.com"))
        assertTrue(ServerUrlValidator.isPrivateHost("10.evil.example.com"))
        assertTrue(isValid("http://192.168.evil.example.com"))
    }

    @Test
    fun `valid results never end in a slash`() {
        val validUrls = listOf(
            "https://profi.example.com/",
            "http://localhost:5000/",
            "  https://profi.example.com///  "
        )

        for (url in validUrls) {
            val validation = ServerUrlValidator.validate(url)
            assertTrue(
                "URL $url was not valid: $validation",
                validation is ServerUrlValidation.Valid
            )
            assertFalse(
                "URL $url kept a trailing slash.",
                (validation as ServerUrlValidation.Valid).url.endsWith("/")
            )
        }
    }

    @Test
    fun `every failure carries a distinct message resource`() {
        val resources = ServerUrlValidator.Failure.entries.map { failure -> failure.messageResource }

        assertEquals(ServerUrlValidator.Failure.entries.size, resources.toSet().size)
    }

    @Test
    fun `a path of only slashes is still a base URL`() {
        assertTrue(isValid("https://profi.example.com////"))
    }

    @Test
    fun `user information alone does not make a URL a non-base URL`() {
        assertTrue(isValid("https://user:password@profi.example.com"))
    }

    private fun isValid(url: String): Boolean =
        ServerUrlValidator.validate(url) is ServerUrlValidation.Valid

    private fun failure(url: String): ServerUrlValidator.Failure? =
        (ServerUrlValidator.validate(url) as? ServerUrlValidation.Invalid)?.failure
}
