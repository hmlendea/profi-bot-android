package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.ApiException
import ro.nucilandia.profi.bot.network.HttpResult
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.network.classifyConnection
import ro.nucilandia.profi.bot.network.ConnectionTransports
import ro.nucilandia.profi.bot.network.ConnectionType

/**
 * Verifies the small network value types and the public address resolver.
 */
class NetworkValueTests {

    @Test
    fun `only two-hundred-range statuses are successful`() {
        for (statusCode in listOf(200, 201, 204, 250, 299)) {
            assertTrue("Status $statusCode was not successful.", HttpResult(statusCode, "").isSuccessful)
        }

        for (statusCode in listOf(0, 100, 199, 300, 301, 400, 401, 403, 404, 500)) {
            assertFalse("Status $statusCode was successful.", HttpResult(statusCode, "").isSuccessful)
        }
    }

    @Test
    fun `an HTTP result defaults carry no URL, location or cookies`() {
        val result = HttpResult(200, "body")

        assertEquals("", result.finalUrl)
        assertNull(result.location)
        assertTrue(result.cookies.isEmpty())
    }

    @Test
    fun `unauthorised and forbidden statuses are authentication failures`() {
        assertTrue(ApiException("x", statusCode = 401).isAuthenticationFailure)
        assertTrue(ApiException("x", statusCode = 403).isAuthenticationFailure)
    }

    @Test
    fun `the authentication failure codes are recognised`() {
        assertTrue(ApiException("x", errorCode = "AUTHENTICATION_FAILURE").isAuthenticationFailure)
        assertTrue(ApiException("x", errorCode = "UNAUTHORISED").isAuthenticationFailure)
    }

    @Test
    fun `other failures are not authentication failures`() {
        assertFalse(ApiException("x").isAuthenticationFailure)
        assertFalse(ApiException("x", statusCode = 404).isAuthenticationFailure)
        assertFalse(ApiException("x", statusCode = 500, errorCode = "SERVER_ERROR").isAuthenticationFailure)
        assertFalse(ApiException("x", errorCode = "unauthorised").isAuthenticationFailure)
        assertFalse(ApiException("x", errorCode = "AUTHENTICATION_FAILURE_EXTRA").isAuthenticationFailure)
    }

    @Test
    fun `an API exception carries its status, code and cause`() {
        val cause = IllegalStateException("root")
        val exception = ApiException("message", statusCode = 500, errorCode = "E1", cause = cause)

        assertEquals("message", exception.message)
        assertEquals(500, exception.statusCode)
        assertEquals("E1", exception.errorCode)
        assertEquals(cause, exception.cause)
        assertEquals(0, ApiException("x").statusCode)
        assertNull(ApiException("x").errorCode)
    }

    @Test
    fun `cellular alone classifies as cellular`() {
        assertEquals(
            ConnectionType.Cellular,
            classifyConnection(ConnectionTransports(hasCellular = true))
        )
    }

    @Test
    fun `cellular with Wi-Fi classifies as cellular`() {
        assertEquals(
            ConnectionType.Cellular,
            classifyConnection(ConnectionTransports(hasCellular = true, hasWifi = true))
        )
    }

    @Test
    fun `cellular with Ethernet classifies as cellular`() {
        assertEquals(
            ConnectionType.Cellular,
            classifyConnection(ConnectionTransports(hasCellular = true, hasEthernet = true))
        )
    }

    @Test
    fun `Ethernet beats Wi-Fi when there is no cellular transport`() {
        assertEquals(
            ConnectionType.Ethernet,
            classifyConnection(ConnectionTransports(hasWifi = true, hasEthernet = true))
        )
    }

    @Test
    fun `no transport classifies as other`() {
        assertEquals(ConnectionType.Other, classifyConnection(ConnectionTransports()))
    }

    @Test
    fun `transports default to absent`() {
        val transports = ConnectionTransports()

        assertFalse(transports.hasCellular)
        assertFalse(transports.hasWifi)
        assertFalse(transports.hasEthernet)
    }

    @Test
    fun `a resolved address is trimmed and returned`() {
        val requester = FakeHttpRequester()
        requester.planResponse(200, "  203.0.113.7\n")

        assertEquals("203.0.113.7", PublicIpAddressResolver(requester).resolve())
    }

    @Test
    fun `the resolved address is cached until invalidated`() {
        val requester = FakeHttpRequester()
        requester.planResponse(200, "203.0.113.7")
        requester.planResponse(200, "198.51.100.9")
        val resolver = PublicIpAddressResolver(requester)

        assertEquals("203.0.113.7", resolver.resolve())
        assertEquals("203.0.113.7", resolver.resolve())
        assertEquals(1, requester.requests.size)

        resolver.invalidate()

        assertEquals("198.51.100.9", resolver.resolve())
        assertEquals(2, requester.requests.size)
    }

    @Test
    fun `an unsuccessful response falls back and caches the fallback`() {
        val requester = FakeHttpRequester()
        requester.planResponse(500, "203.0.113.7")
        val resolver = PublicIpAddressResolver(requester)

        assertEquals(PublicIpAddressResolver.FALLBACK_ADDRESS, resolver.resolve())
        assertEquals(PublicIpAddressResolver.FALLBACK_ADDRESS, resolver.resolve())
        assertEquals(1, requester.requests.size)
    }

    @Test
    fun `a blank body falls back`() {
        val requester = FakeHttpRequester()
        requester.planResponse(200, "   ")

        assertEquals("0.0.0.0", PublicIpAddressResolver(requester).resolve())
    }

    @Test
    fun `a transport failure falls back`() {
        val requester = FakeHttpRequester()
        requester.planResponse(0, "")

        assertEquals("0.0.0.0", PublicIpAddressResolver(requester).resolve())
    }

    @Test
    fun `custom resolver URL and fallback are honoured`() {
        val requester = FakeHttpRequester()
        requester.planResponse(503, "ignored")

        val resolver = PublicIpAddressResolver(
            transport = requester,
            resolverUrl = "https://example.com/ip",
            fallbackAddress = "192.0.2.1"
        )

        assertEquals("192.0.2.1", resolver.resolve())
        assertEquals("https://example.com/ip", requester.lastRequest.url)
        assertEquals("GET", requester.lastRequest.method)
    }

    @Test
    fun `the default resolver constants are the documented values`() {
        assertEquals("https://api.ipify.org", PublicIpAddressResolver.DEFAULT_RESOLVER_URL)
        assertEquals("0.0.0.0", PublicIpAddressResolver.FALLBACK_ADDRESS)
    }
}
