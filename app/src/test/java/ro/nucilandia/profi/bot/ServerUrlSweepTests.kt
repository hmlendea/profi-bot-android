package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.ServerUrlValidator

/**
 * Sweeps the private-host and URL classification rules over a broad table of inputs.
 */
class ServerUrlSweepTests {

    @Test
    fun `private hosts are recognised across the ranges`() {
        val privateHosts = listOf(
            "localhost", "LOCALHOST", "LocalHost", "::1", "[::1]",
            "127.0.0.1", "127.1.2.3", "127.255.255.255",
            "10.0.0.1", "10.255.255.255",
            "192.168.0.1", "192.168.255.255",
            "172.16.0.1", "172.20.3.4", "172.31.255.255"
        )

        for (host in privateHosts) {
            assertTrue("Host $host should be private.", ServerUrlValidator.isPrivateHost(host))
        }
    }

    @Test
    fun `public hosts are not private`() {
        val publicHosts = listOf(
            "example.com", "profi.example.com", "8.8.8.8", "1.1.1.1",
            "11.0.0.1", "172.15.0.1", "172.32.0.1", "172.33.0.1",
            "192.169.0.1", "::2", "2001:db8::1", "sub.localhost",
            "localhost.example.com"
        )

        for (host in publicHosts) {
            assertFalse("Host $host should not be private.", ServerUrlValidator.isPrivateHost(host))
        }
    }

    @Test
    fun `cleartext is accepted only on private hosts`() {
        val cleartextAccepted = listOf(
            "http://localhost", "http://localhost:5000", "http://127.0.0.1",
            "http://10.1.2.3", "http://192.168.1.10", "http://172.16.5.5",
            "http://[::1]:8080"
        )
        val cleartextRejected = listOf(
            "http://example.com", "http://8.8.8.8", "http://172.15.0.1", "http://203.0.113.9"
        )

        for (url in cleartextAccepted) {
            assertTrue("URL $url should be accepted.", isValid(url))
        }
        for (url in cleartextRejected) {
            assertFalse("URL $url should be rejected.", isValid(url))
        }
    }

    @Test
    fun `https is accepted on any host`() {
        for (url in listOf(
            "https://example.com", "https://8.8.8.8", "https://localhost", "https://192.168.1.1"
        )) {
            assertTrue("URL $url should be accepted.", isValid(url))
        }
    }

    @Test
    fun `non-http schemes are rejected regardless of host`() {
        for (scheme in listOf("ftp", "ws", "wss", "file", "javascript", "data")) {
            assertFalse("Scheme $scheme should be rejected.", isValid("$scheme://localhost"))
            assertFalse("Scheme $scheme should be rejected.", isValid("$scheme://example.com"))
        }
    }

    @Test
    fun `paths and queries are not base URLs`() {
        for (url in listOf(
            "https://example.com/api", "https://example.com/api/v1",
            "https://example.com?x=1", "https://example.com/api?x=1",
            "http://localhost:5000/accounts"
        )) {
            assertFalse("URL $url should not be a base URL.", isValid(url))
        }
    }

    @Test
    fun `scheme casing does not affect acceptance`() {
        assertTrue(isValid("HTTPS://example.com"))
        assertTrue(isValid("HtTpS://example.com"))
        assertTrue(isValid("HTTP://localhost"))
    }

    @Test
    fun `a single slash path is still a base URL`() {
        assertTrue(isValid("https://example.com/"))
        assertTrue(isValid("https://example.com//"))
    }

    private fun isValid(url: String): Boolean =
        ServerUrlValidator.validate(url) is ro.nucilandia.profi.bot.network.ServerUrlValidation.Valid
}
