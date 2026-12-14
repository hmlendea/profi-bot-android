package ro.nucilandia.profi.bot

import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.ApiException

/**
 * Verifies the fake transport itself, since every client test depends on its fidelity.
 */
class FakeHttpRequesterTests {

    private val requester = FakeHttpRequester()

    @Test
    fun `planned responses are consumed in order`() {
        requester.planResponse(201, "first")
        requester.planResponse(202, "second")

        assertEquals(201, requester.execute("https://example.com/a").statusCode)
        assertEquals(202, requester.execute("https://example.com/b").statusCode)
    }

    @Test
    fun `a stub wins over the queue and is never consumed`() {
        requester.planResponse(201, "queued")
        requester.stub("/stubbed", "stubbed-body")
        requester.stub("/stubbed", "stubbed-body")

        assertEquals("stubbed-body", requester.execute("https://example.com/stubbed").body)
        assertEquals("stubbed-body", requester.execute("https://example.com/stubbed").body)
        assertEquals(201, requester.execute("https://example.com/other").statusCode)
    }

    @Test
    fun `the longest matching stub fragment wins`() {
        requester.stub("/Prizes", "short")
        requester.stub("/Prizes/report-available", "long")

        assertEquals("long", requester.execute("$BASE_URL/Prizes/report-available").body)
        assertEquals("short", requester.execute("$BASE_URL/Prizes").body)
    }

    @Test
    fun `an exact URL stub wins over a fragment stub`() {
        requester.stub("/exact", "fragment")
        requester.stub("$BASE_URL/exact", "whole")

        assertEquals("whole", requester.execute("$BASE_URL/exact").body)
    }

    @Test
    fun `an unplanned request is recorded and throws`() {
        val failure = runCatching { requester.execute("https://example.com/none") }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(listOf("GET https://example.com/none"), requester.unplannedRequests)
        assertEquals(1, requester.requests.size)
    }

    @Test
    fun `a zero status simulates a transport failure`() {
        requester.planResponse(0, "")

        val failure = runCatching { requester.execute("https://example.com/down") }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertTrue(failure?.message?.contains("failed") == true)
    }

    @Test
    fun `a planned location becomes both the final URL and the location`() {
        requester.planResponse(302, "", location = "https://example.com/landed")

        val result = requester.execute("https://example.com/start")

        assertEquals("https://example.com/landed", result.finalUrl)
        assertEquals("https://example.com/landed", result.location)
    }

    @Test
    fun `without a location the final URL is the request URL`() {
        requester.planResponse(200, "ok")

        val result = requester.execute("https://example.com/here")

        assertEquals("https://example.com/here", result.finalUrl)
        assertEquals(null, result.location)
    }

    @Test
    fun `the request body is recorded as text`() {
        requester.planResponse(200, "")

        requester.execute(
            "https://example.com/post",
            method = "POST",
            body = "payload".toRequestBody()
        )

        assertEquals("payload", requester.lastRequest.body)
        assertEquals("POST", requester.lastRequest.method)
    }

    @Test
    fun `a request without a body records an empty body`() {
        requester.planResponse(200, "")

        requester.execute("https://example.com/get")

        assertEquals("", requester.lastRequest.body)
    }

    @Test
    fun `headers are recorded verbatim`() {
        requester.planResponse(200, "")

        requester.execute(
            "https://example.com/h",
            headers = mapOf("X-One" to "1", "X-Two" to "2")
        )

        assertEquals("1", requester.lastRequest.headers["X-One"])
        assertEquals("2", requester.lastRequest.headers["X-Two"])
    }

    @Test
    fun `the query and path accessors split a URL`() {
        requester.planResponse(200, "")

        requester.execute("https://example.com/some/path?a=1&b=2")

        assertEquals("/some/path", requester.lastRequest.path)
        assertEquals("a=1&b=2", requester.lastRequest.query)
    }

    @Test
    fun `the path accessor handles a root URL`() {
        requester.planResponse(200, "")

        requester.execute("https://example.com")

        assertEquals("/", requester.lastRequest.path)
        assertEquals("", requester.lastRequest.query)
    }

    @Test
    fun `requests accumulate in order`() {
        requester.planResponse(200, "")
        requester.planResponse(200, "")
        requester.planResponse(200, "")

        requester.execute("https://example.com/1")
        requester.execute("https://example.com/2")
        requester.execute("https://example.com/3")

        assertEquals(
            listOf(
                "https://example.com/1",
                "https://example.com/2",
                "https://example.com/3"
            ),
            requester.requests.map { request -> request.url }
        )
    }

    @Test
    fun `reading the last request before any request fails`() {
        val failure = runCatching { requester.lastRequest }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
    }

    @Test
    fun `a stubbed error status is returned rather than thrown`() {
        requester.stub("/failing", "broken", statusCode = 503)

        val result = requester.execute("https://example.com/failing")

        assertEquals(503, result.statusCode)
        assertFalse(result.isSuccessful)
    }

    @Test
    fun `planJson plans a successful JSON response`() {
        requester.planJson("{}")

        val result = requester.execute("https://example.com/json")

        assertEquals(200, result.statusCode)
        assertEquals("{}", result.body)
    }

    private companion object {
        const val BASE_URL = "https://profi.example.com"
    }
}
