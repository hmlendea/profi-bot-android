package ro.nucilandia.profi.bot.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Thin blocking HTTP transport shared by the bot server and Lobyco clients.
 *
 * Redirects are followed by default, which resolves the OAuth identity-provider chain to its
 * callback. Pass `followRedirects = false` to observe an individual hop. Cookies are retained
 * for the lifetime of the transport because the identity provider requires the session cookie
 * it issues during the authorisation request when the credentials are submitted.
 * Callers are responsible for dispatching off the main thread.
 */
class HttpTransport(
    private val client: OkHttpClient = defaultClient()
) : HttpRequester {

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
    override fun execute(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: RequestBody?,
        followRedirects: Boolean
    ): HttpResult {
        val parsedUrl = url.toHttpUrlOrNull()
            ?: throw ApiException("The request URL is not valid: $url")

        // OkHttp rejects a null body for a method that requires one, so an empty body is
        // supplied for the activation endpoints that carry no content but are not bodyless
        // methods such as GET and HEAD.
        val effectiveBody = body ?: if (requiresRequestBody(method)) EMPTY_BODY else null

        val requestBuilder = Request.Builder()
            .url(parsedUrl)
            .method(method, effectiveBody)

        for ((headerName, headerValue) in headers) {
            requestBuilder.header(headerName, headerValue)
        }

        val effectiveClient = if (followRedirects) client else client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        try {
            effectiveClient.newCall(requestBuilder.build()).execute().use { response ->
                return HttpResult(
                    statusCode = response.code,
                    body = response.body?.string().orEmpty(),
                    finalUrl = response.request.url.toString(),
                    location = response.header("Location"),
                    cookies = response.headers("Set-Cookie")
                )
            }
        } catch (exception: IOException) {
            throw ApiException("The request to $url failed: ${exception.message}", cause = exception)
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 20L
        private const val READ_TIMEOUT_SECONDS = 60L
        private const val WRITE_TIMEOUT_SECONDS = 60L
        private const val CALL_TIMEOUT_SECONDS = 120L

        private val EMPTY_BODY = ByteArray(0).toRequestBody(null)

        /**
         * Whether a method requires a request body.
         *
         * @param method The HTTP method.
         * @return `true` when the method must carry a body, even if it is empty.
         */
        fun requiresRequestBody(method: String): Boolean = when (method.uppercase()) {
            "POST", "PUT", "PATCH", "PROPPATCH", "REPORT" -> true
            else -> false
        }

        /**
         * An empty request body, used when a method requires one but the request has no content.
         *
         * @return The empty body.
         */
        fun emptyBody(): RequestBody = EMPTY_BODY

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .cookieJar(InMemoryCookieJar)
            .build()
    }
}

/**
 * Retains cookies in memory for the lifetime of the application process.
 *
 * Only the identity-provider session cookies are stored, and they are never written to disk.
 */
private object InMemoryCookieJar : CookieJar {

    private val cookiesByHost = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val storedCookies = cookiesByHost.getOrPut(url.host) { mutableListOf() }

        for (cookie in cookies) {
            storedCookies.removeAll { stored -> stored.name == cookie.name }
            storedCookies.add(cookie)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val storedCookies = cookiesByHost[url.host] ?: return emptyList()

        return storedCookies.filter { cookie -> cookie.matches(url) }
    }
}

/**
 * Immutable HTTP response snapshot.
 *
 * @param statusCode The response status code.
 * @param body The response body text.
 * @param finalUrl The URL that produced the response after any followed redirects.
 * @param location The `Location` header, when present.
 * @param cookies The `Set-Cookie` headers, when present.
 */
data class HttpResult(
    val statusCode: Int,
    val body: String,
    val finalUrl: String = "",
    val location: String? = null,
    val cookies: List<String> = emptyList()
) {
    /** Whether the status code denotes success. */
    val isSuccessful: Boolean
        get() = statusCode in 200..299
}