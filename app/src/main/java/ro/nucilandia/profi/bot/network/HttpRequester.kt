package ro.nucilandia.profi.bot.network

import okhttp3.RequestBody

/**
 * Contract for issuing HTTP requests.
 *
 * The clients depend on this contract rather than on [HttpTransport] directly, so that a test can
 * observe the exact method, URL, headers and body of every request without performing any
 * network access.
 */
interface HttpRequester {

    /**
     * Executes a request.
     *
     * @param url The absolute request URL.
     * @param method The HTTP method.
     * @param headers Request headers.
     * @param body The request body, or `null` for bodyless requests.
     * @param followRedirects Whether redirect responses are followed.
     * @return The response wrapper.
     * @throws ApiException When the request cannot be completed.
     */
    fun execute(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: RequestBody? = null,
        followRedirects: Boolean = true
    ): HttpResult
}
