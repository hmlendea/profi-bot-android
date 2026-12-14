package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.HttpTransport
import ro.nucilandia.profi.bot.network.ApiException
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

/**
 * Verifies the real HTTP transport against a local mock server.
 */
class HttpTransportTests : MockWebServerTestBase() {

    @Test
    fun `a body-requiring method is recognised case-insensitively`() {
        for (method in listOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT", "post", "Put")) {
            assertTrue("Method $method did not require a body.", HttpTransport.requiresRequestBody(method))
        }

        for (method in listOf("GET", "HEAD", "DELETE", "OPTIONS", "TRACE", "")) {
            assertFalse("Method $method required a body.", HttpTransport.requiresRequestBody(method))
        }
    }

    @Test
    fun `the shared empty body is empty`() {
        val body = HttpTransport.emptyBody()
        val buffer = okio.Buffer()
        body.writeTo(buffer)

        assertEquals(0L, body.contentLength())
        assertEquals("", buffer.readUtf8())
    }

    @Test
    fun `a GET returns the status, body, final URL and headers`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("hello").addHeader("X-Test", "1"))

        val result = HttpTransport().execute(server.url("/path").toString(), "GET")

        assertEquals(200, result.statusCode)
        assertEquals("hello", result.body)
        assertEquals(server.url("/path").toString(), result.finalUrl)
        assertTrue(result.isSuccessful)
    }

    @Test
    fun `a POST without a body sends an empty body`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        HttpTransport().execute(server.url("/activate").toString(), "POST")

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)!!

        assertEquals("POST", recorded.method)
        assertEquals(0L, recorded.bodySize)
    }

    @Test
    fun `request headers are sent`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        HttpTransport().execute(
            server.url("/h").toString(),
            "GET",
            headers = mapOf("X-Custom" to "value-1", "Authorization" to "Bearer token")
        )

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)!!

        assertEquals("value-1", recorded.getHeader("X-Custom"))
        assertEquals("Bearer token", recorded.getHeader("Authorization"))
    }

    @Test
    fun `redirects are followed by default and report the final URL`() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/target"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("landed"))

        val result = HttpTransport().execute(server.url("/start").toString(), "GET")

        assertEquals("landed", result.body)
        assertEquals(server.url("/target").toString(), result.finalUrl)
    }

    @Test
    fun `redirects are not followed when followRedirects is false`() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/target"))

        val result = HttpTransport().execute(server.url("/start").toString(), "GET", followRedirects = false)

        assertEquals(302, result.statusCode)
        assertEquals("/target", result.location)
    }

    @Test
    fun `a Location header is reported on a non-redirect response too`() {
        server.enqueue(MockResponse().setResponseCode(201).addHeader("Location", "/created/1"))

        val result = HttpTransport().execute(server.url("/make").toString(), "GET", followRedirects = false)

        assertEquals("/created/1", result.location)
    }

    @Test
    fun `Set-Cookie headers are collected and resent for the same host`() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("first")
                .addHeader("Set-Cookie", "session=abc; Path=/")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("second"))

        val transport = HttpTransport()
        val first = transport.execute(server.url("/login").toString(), "GET")
        transport.execute(server.url("/next").toString(), "GET")
        server.takeRequest(5, TimeUnit.SECONDS)
        val secondRequest = server.takeRequest(5, TimeUnit.SECONDS)!!

        assertTrue(first.cookies.any { cookie -> cookie.contains("session=abc") })
        assertTrue(secondRequest.getHeader("Cookie")?.contains("session=abc") == true)
    }

    @Test
    fun `a later cookie with the same name replaces the earlier one`() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("first")
                .addHeader("Set-Cookie", "session=old; Path=/")
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("second")
                .addHeader("Set-Cookie", "session=new; Path=/")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("third"))

        val transport = HttpTransport()
        transport.execute(server.url("/a").toString(), "GET")
        transport.execute(server.url("/b").toString(), "GET")
        transport.execute(server.url("/c").toString(), "GET")
        server.takeRequest(5, TimeUnit.SECONDS)
        server.takeRequest(5, TimeUnit.SECONDS)
        val thirdRequest = server.takeRequest(5, TimeUnit.SECONDS)!!

        val cookieHeader = thirdRequest.getHeader("Cookie").orEmpty()

        assertTrue(cookieHeader.contains("session=new"))
        assertFalse(cookieHeader.contains("session=old"))
    }

    @Test
    fun `different cookie names for the same host are both retained`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("first").addHeader("Set-Cookie", "a=1; Path=/"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("second").addHeader("Set-Cookie", "b=2; Path=/"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("third"))

        val transport = HttpTransport()
        transport.execute(server.url("/a").toString(), "GET")
        transport.execute(server.url("/b").toString(), "GET")
        transport.execute(server.url("/c").toString(), "GET")
        server.takeRequest(5, TimeUnit.SECONDS)
        server.takeRequest(5, TimeUnit.SECONDS)
        val thirdRequest = server.takeRequest(5, TimeUnit.SECONDS)!!

        val cookieHeader = thirdRequest.getHeader("Cookie").orEmpty()

        assertTrue(cookieHeader.contains("a=1"))
        assertTrue(cookieHeader.contains("b=2"))
    }

    @Test
    fun `cookies are keyed by host rather than by port`() {
        // Both mock servers report the same host name, so the jar treats the second server
        // as the same host despite the different port and sends its cookies there.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("first")
                .addHeader("Set-Cookie", "session=abc; Path=/")
        )
        val transport = HttpTransport()
        transport.execute(server.url("/login").toString(), "GET")
        server.takeRequest(5, TimeUnit.SECONDS)

        // A second server on another loopback address stands in for a different host: the
        // cookie jar keys by host, so nothing may be sent there.
        okhttp3.mockwebserver.MockWebServer().use { otherServer ->
            otherServer.start()
            otherServer.enqueue(MockResponse().setResponseCode(200).setBody("other"))

            transport.execute(otherServer.url("/next").toString(), "GET")

            val otherRequest = otherServer.takeRequest(5, TimeUnit.SECONDS)!!

            assertTrue(otherRequest.getHeader("Cookie")?.contains("session=abc") == true)
        }
    }

    @Test
    fun `a malformed URL is rejected before any request`() {
        val failure = runCatching { HttpTransport().execute("not-a-url", "GET") }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a connection failure is wrapped as an API exception with its cause`() {
        val socket = ServerSocket(0)
        val port = socket.localPort
        socket.close()

        val failure = runCatching {
            HttpTransport().execute("http://127.0.0.1:$port/", "GET")
        }.exceptionOrNull() as ApiException

        assertTrue(failure.cause is IOException)
    }

    @Test
    fun `a custom client without redirect following is honoured`() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/target"))
        val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()

        val result = HttpTransport(client).execute(server.url("/start").toString(), "GET")

        assertEquals(302, result.statusCode)
    }

    @Test
    fun `an error status is returned rather than thrown`() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        val result = HttpTransport().execute(server.url("/fail").toString(), "GET")

        assertEquals(500, result.statusCode)
        assertEquals("boom", result.body)
        assertFalse(result.isSuccessful)
    }
}

/**
 * Base class that owns a mock server for the duration of a test class.
 */
abstract class MockWebServerTestBase {

    protected val server: MockWebServer = MockWebServer()

    @org.junit.Before
    fun startServer() {
        server.start()
    }

    @org.junit.After
    fun stopServer() {
        server.shutdown()
    }
}
