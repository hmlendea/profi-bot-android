package ro.nucilandia.profi.bot.botserver

import ro.nucilandia.profi.bot.hmac.HmacSigner
import ro.nucilandia.profi.bot.time.Timestamps
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

/**
 * Builds the security headers required by the bot server for every request.
 *
 * The server accepts the API key as the bearer token and validates a request HMAC derived from
 * the ordered request fields. `NuciAPI.Middleware.Security` also validates these headers:
 * - `Authorization`, `X-Client-Id`, `X-Request-Id`, and `X-Timestamp` are mandatory.
 * - The timestamp format is `yyyy-MM-dd HH:mm Z`, which yields a numeric offset such as `+0200`.
 * - Signed requests additionally carry the percent-encoded `X-HMAC`.
 */
object BotServerHeaders {

    private const val BEARER_PREFIX = "Bearer "
    private const val CLIENT_IDENTIFIER_PREFIX = "profi-bot-android"

    private const val AUTHORIZATION_HEADER = "Authorization"
    private const val CLIENT_IDENTIFIER_HEADER = "X-Client-Id"
    private const val REQUEST_IDENTIFIER_HEADER = "X-Request-Id"
    private const val TIMESTAMP_HEADER = "X-Timestamp"
    private const val HMAC_HEADER = "X-HMAC"

    private const val IDENTIFIER_HASH_LENGTH = 32
    private const val UNSIGNED_BYTE_MASK = 0xFF

    /**
     * Builds the mandatory headers for a request.
     *
     * @param apiKey Bot server user API key used as the bearer token.
     * @param clientIdentifier Client identifier, which is stable per device and account.
     * @param timestamp The request timestamp.
     * @return The mutable header map, without the HMAC header.
     */
    fun build(
        apiKey: String,
        clientIdentifier: String,
        timestamp: String = Timestamps.now()
    ): MutableMap<String, String> = mutableMapOf(
        AUTHORIZATION_HEADER to "$BEARER_PREFIX$apiKey",
        CLIENT_IDENTIFIER_HEADER to clientIdentifier,
        REQUEST_IDENTIFIER_HEADER to UUID.randomUUID().toString().uppercase(),
        TIMESTAMP_HEADER to timestamp
    )

    /**
     * Adds the request HMAC to an existing header map.
     *
     * @param headers The header map produced by [build].
     * @param fieldValues Ordered request field values covered by the signature.
     * @param accountPassword Account password used as the HMAC shared secret.
     */
    fun sign(
        headers: MutableMap<String, String>,
        fieldValues: List<String?>,
        accountPassword: String
    ) {
        headers[HMAC_HEADER] = HmacSigner.generateToken(fieldValues, accountPassword)
    }

    /**
     * Builds the client identifier used to identify this installation to the server.
     *
     * The API key is hashed so that the identifier stays stable per user without exposing it.
     *
     * @param apiKey Bot server user API key.
     * @return A stable client identifier.
     */
    fun buildClientIdentifier(apiKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(apiKey.toByteArray(StandardCharsets.UTF_8))
        val hexadecimalIdentifier = digest
            .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and UNSIGNED_BYTE_MASK) }
            .take(IDENTIFIER_HASH_LENGTH)

        return "${CLIENT_IDENTIFIER_PREFIX}_$hexadecimalIdentifier"
    }
}
