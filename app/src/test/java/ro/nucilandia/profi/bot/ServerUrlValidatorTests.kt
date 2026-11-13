package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.ServerUrlValidation
import ro.nucilandia.profi.bot.network.ServerUrlValidator

/**
 * Verifies the bot server base URL validation that protects the credentials in transit.
 */
class ServerUrlValidatorTests {

    @Test
    fun `an https URL is accepted`() {
        val validation = ServerUrlValidator.validate("https://profi.nucilandia.ro")

        assertEquals(ServerUrlValidation.Valid("https://profi.nucilandia.ro"), validation)
    }

    @Test
    fun `a trailing slash is removed`() {
        val validation = ServerUrlValidator.validate("https://profi.nucilandia.ro/")

        assertEquals(ServerUrlValidation.Valid("https://profi.nucilandia.ro"), validation)
    }

    @Test
    fun `surrounding whitespace is ignored`() {
        val validation = ServerUrlValidator.validate("  https://profi.nucilandia.ro  ")

        assertEquals(ServerUrlValidation.Valid("https://profi.nucilandia.ro"), validation)
    }

    @Test
    fun `a cleartext URL on a public host is rejected`() {
        val validation = ServerUrlValidator.validate("http://profi.example.com")

        assertEquals(
            ServerUrlValidation.Invalid(ServerUrlValidator.Failure.Insecure),
            validation
        )
    }

    @Test
    fun `a cleartext URL on localhost is accepted`() {
        val validation = ServerUrlValidator.validate("http://localhost:5000")

        assertEquals(ServerUrlValidation.Valid("http://localhost:5000"), validation)
    }

    @Test
    fun `a cleartext URL on the IPv6 loopback address is accepted`() {
        val validation = ServerUrlValidator.validate("http://[::1]:5000")

        assertEquals(ServerUrlValidation.Valid("http://[::1]:5000"), validation)
    }

    @Test
    fun `a cleartext URL on a private address range is accepted`() {
        assertTrue(isCleartextAccepted("http://127.0.0.1:5000"))
        assertTrue(isCleartextAccepted("http://10.0.0.5"))
        assertTrue(isCleartextAccepted("http://192.168.1.50:8080"))
        assertTrue(isCleartextAccepted("http://172.16.0.1"))
        assertTrue(isCleartextAccepted("http://172.31.255.254"))
    }

    @Test
    fun `a cleartext URL on a public address range is rejected`() {
        assertFalse(isCleartextAccepted("http://172.15.0.1"))
        assertFalse(isCleartextAccepted("http://172.32.0.1"))
        assertFalse(isCleartextAccepted("http://8.8.8.8"))
        assertFalse(isCleartextAccepted("http://11.0.0.1"))
    }

    @Test
    fun `a blank URL is reported as required`() {
        assertEquals(
            ServerUrlInvalid(ServerUrlValidator.Failure.Blank),
            failed("")
        )
        assertEquals(
            ServerUrlInvalid(ServerUrlValidator.Failure.Blank),
            failed("   ")
        )
    }

    @Test
    fun `a URL without a scheme is rejected as malformed`() {
        assertEquals(
            ServerUrlInvalid(ServerUrlValidator.Failure.Malformed),
            failed("profi.nucilandia.ro")
        )
    }

    @Test
    fun `an unsupported scheme is rejected`() {
        assertEquals(
            ServerUrlInvalid(ServerUrlValidator.Failure.UnsupportedScheme),
            failed("ftp://profi.nucilandia.ro")
        )
    }

    @Test
    fun `a URL with a path is rejected as not a base URL`() {
        assertEquals(
            ServerUrlInvalid(ServerUrlValidator.Failure.NotABaseUrl),
            failed("https://profi.nucilandia.ro/api")
        )
    }

    @Test
    fun `a URL with a query is rejected as not a base URL`() {
        assertEquals(
            ServerUrlInvalid(ServerUrlValidator.Failure.NotABaseUrl),
            failed("https://profi.nucilandia.ro?debug=true")
        )
    }

    @Test
    fun `a private host check is case insensitive`() {
        assertTrue(ServerUrlValidator.isPrivateHost("LocalHost"))
        assertTrue(ServerUrlValidator.isPrivateHost("LOCALHOST"))
    }

    @Test
    fun `a public hostname is not a private host`() {
        assertFalse(ServerUrlValidator.isPrivateHost("profi.nucilandia.ro"))
        assertFalse(ServerUrlValidator.isPrivateHost("example.com"))
    }

    private fun isCleartextAccepted(url: String): Boolean =
        ServerUrlValidator.validate(url) is ServerUrlValidation.Valid

    private fun failed(url: String): ServerUrlInvalid =
        when (val validation = ServerUrlValidator.validate(url)) {
            is ServerUrlValidation.Invalid -> ServerUrlInvalid(validation.failure)
            is ServerUrlValidation.Valid -> throw AssertionError("Expected $url to be rejected.")
        }

    private data class ServerUrlInvalid(val failure: ServerUrlValidator.Failure)
}