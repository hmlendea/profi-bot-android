package ro.nucilandia.profi.bot

import okhttp3.RequestBody
import okio.Buffer
import ro.nucilandia.profi.bot.network.ApiException
import ro.nucilandia.profi.bot.network.HttpRequester
import ro.nucilandia.profi.bot.network.HttpResult

/**
 * A request recorded by [FakeHttpRequester].
 *
 * @param method The HTTP method.
 * @param url The full request URL.
 * @param headers The request headers.
 * @param body The request body text, or an empty string when the request had no body.
 */
data class RecordedRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: String
) {
    /** The query string of the URL, without the leading question mark. */
    val query: String
        get() = url.substringAfter('?', missingDelimiterValue = "")

    /** The path of the URL, without the query string. */
    val path: String
        get() = url.substringAfter("://").substringAfter('/', "").substringBefore('?').let { "/$it" }
}

/**
 * An HTTP requester that records every request and replays configured responses.
 *
 * The requester removes the need for real network access in tests and lets a test assert the
 * exact method, URL, headers and body of a request, including the signed header set.
 */
class FakeHttpRequester : HttpRequester {

    private val responses = mutableListOf<PlannedResponse>()
    private val stubs = mutableMapOf<String, PlannedResponse>()
    private val recorded = mutableListOf<RecordedRequest>()
    private val unplanned = mutableListOf<String>()

    /** Requests that were issued when no response had been planned, which indicates a test bug. */
    val unplannedRequests: List<String>
        get() = unplanned.toList()

    /** Every request that was issued, in order. */
    val requests: List<RecordedRequest>
        get() = recorded.toList()

    /** The most recent request. */
    val lastRequest: RecordedRequest
        get() = recorded.lastOrNull() ?: error("No request was issued.")

    /**
     * Plans a response for the next unmatched request.
     *
     * Responses are consumed in the order they were planned, so a test can script a sequence
     * such as an authorisation chain. Prefer [stub] when the response depends on the endpoint
     * rather than on the order, because a queue silently misaligns when a step is inserted.
     *
     * @param statusCode The response status code.
     * @param body The response body.
     * @param location The `Location` header, when present.
     * @return This requester, to allow chaining.
     */
    fun planResponse(
        statusCode: Int = 200,
        body: String = "",
        location: String? = null
    ): FakeHttpRequester {
        responses.add(PlannedResponse(statusCode, body, location))

        return this
    }

    /**
     * Plans a successful JSON response.
     *
     * @param body The JSON body.
     * @return This requester, to allow chaining.
     */
    fun planJson(body: String): FakeHttpRequester = planResponse(200, body)

    /**
     * Stubs a response for a URL.
     *
     * A stub is never consumed, so it is independent of the order in which the workflow issues
     * its requests. The key is matched against the whole request URL first, then as a substring,
     * and the longest matching substring wins. Keying a stub by the whole URL is therefore the
     * only way to address an endpoint whose path is a prefix of another, such as `/Prizes` and
     * `/Prizes/report-available`.
     *
     * @param urlFragment The whole URL or a fragment that identifies the endpoint.
     * @param body The response body.
     * @param statusCode The response status code.
     * @return This requester, to allow chaining.
     */
    fun stub(
        urlFragment: String,
        body: String,
        statusCode: Int = 200
    ): FakeHttpRequester {
        stubs[urlFragment] = PlannedResponse(statusCode, body, null)

        return this
    }

    override fun execute(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: RequestBody?,
        followRedirects: Boolean
    ): HttpResult {
        recorded.add(
            RecordedRequest(
                method = method,
                url = url,
                headers = headers,
                body = body?.let { readBody(it) } ?: ""
            )
        )

        val stub = stubs[url] ?: stubs
            .filterKeys { fragment -> url.contains(fragment) }
            .maxByOrNull { entry -> entry.key.length }
            ?.value

        val planned = stub
            ?: responses.removeFirstOrNull()
            ?: run {
                unplanned.add("$method $url")
                throw ApiException("No response was planned for $method $url.")
            }

        if (planned.statusCode == NO_RESPONSE_STATUS) {
            throw ApiException("The request to $url failed.")
        }

        return HttpResult(
            statusCode = planned.statusCode,
            body = planned.body,
            // When redirects are followed, the real transport reports the URL it landed on, so a
            // planned Location becomes the final URL. This is what exposes the login challenge.
            finalUrl = planned.location ?: url,
            location = planned.location
        )
    }

    private fun readBody(body: RequestBody): String {
        val buffer = Buffer()
        body.writeTo(buffer)

        return buffer.readUtf8()
    }

    private data class PlannedResponse(
        val statusCode: Int,
        val body: String,
        val location: String?
    )

    private companion object {
        /** A status code that instructs the requester to raise a transport failure. */
        const val NO_RESPONSE_STATUS = 0
    }
}
