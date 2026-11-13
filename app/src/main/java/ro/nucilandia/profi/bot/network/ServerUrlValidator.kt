package ro.nucilandia.profi.bot.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Validates the bot server base URL that the user enters.
 *
 * The application sends the bot server password, the user API key, and the account passwords to
 * this URL, so a cleartext `http://` endpoint would expose all of them to anyone on the network
 * path. Cleartext is therefore permitted only for loopback and private addresses, which is the
 * self-hosted case the application is built for.
 */
object ServerUrlValidator {

    private const val SECURE_SCHEME = "https"
    private const val CLEARTEXT_SCHEME = "http"
    private const val SCHEME_SEPARATOR = "://"

    private const val LOOPBACK_HOST = "localhost"
    private const val LOOPBACK_ADDRESS_V4 = "127."
    private const val IPV6_LOOPBACK = "::1"
    private const val PRIVATE_PREFIX_TEN = "10."
    private const val PRIVATE_PREFIX_ONE_NINETY_TWO = "192.168."
    private const val PRIVATE_PREFIX_ONE_SEVENTY_TWO = "172."

    private const val PRIVATE_MINIMUM_SECOND_OCTET = 16
    private const val PRIVATE_MAXIMUM_SECOND_OCTET = 31

    /**
     * The reason a URL cannot be used.
     *
     * @param messageResource String resource that explains the reason to the user.
     */
    enum class Failure(val messageResource: Int) {
        /** The value is empty. */
        Blank(ro.nucilandia.profi.bot.R.string.login_server_url_required),

        /** The value is not an absolute URL with a host. */
        Malformed(ro.nucilandia.profi.bot.R.string.login_server_url_malformed),

        /** The scheme is neither `http` nor `https`. */
        UnsupportedScheme(ro.nucilandia.profi.bot.R.string.login_server_url_unsupported_scheme),

        /** The scheme is `http` and the host is not a private or loopback address. */
        Insecure(ro.nucilandia.profi.bot.R.string.login_server_url_insecure),

        /** The URL carries a path or query, so it is not a base URL. */
        NotABaseUrl(ro.nucilandia.profi.bot.R.string.login_server_url_not_a_base_url)
    }

    /**
     * Validates a bot server base URL.
     *
     * @param rawUrl The value entered by the user.
     * @return The normalised URL, or the reason it cannot be used.
     */
    fun validate(rawUrl: String): ServerUrlValidation {
        val trimmedUrl = rawUrl.trim().trimEnd('/')

        if (trimmedUrl.isBlank()) {
            return ServerUrlValidation.Invalid(Failure.Blank)
        }

        // The scheme is inspected first because the URL parser rejects every scheme other than
        // http and https, which would otherwise be reported as a malformed URL rather than as an
        // unsupported scheme.
        val scheme = extractScheme(trimmedUrl)

        if (scheme == null) {
            return ServerUrlValidation.Invalid(Failure.Malformed)
        }

        if (scheme != SECURE_SCHEME && scheme != CLEARTEXT_SCHEME) {
            return ServerUrlValidation.Invalid(Failure.UnsupportedScheme)
        }

        val parsedUrl = trimmedUrl.toHttpUrlOrNull()
            ?: return ServerUrlValidation.Invalid(Failure.Malformed)

        val hasPathOrQuery = parsedUrl.encodedPath.trim('/').isNotEmpty() ||
            parsedUrl.query != null

        if (hasPathOrQuery) {
            return ServerUrlValidation.Invalid(Failure.NotABaseUrl)
        }

        if (scheme == CLEARTEXT_SCHEME && !isPrivateHost(parsedUrl.host)) {
            return ServerUrlValidation.Invalid(Failure.Insecure)
        }

        return ServerUrlValidation.Valid(trimmedUrl)
    }

    private fun extractScheme(url: String): String? {
        val separatorIndex = url.indexOf(SCHEME_SEPARATOR)

        if (separatorIndex <= 0) {
            return null
        }

        return url.substring(0, separatorIndex).lowercase()
    }

    /**
     * Whether a host refers to the local device or to a private network.
     *
     * The check is deliberately lexical so that it never triggers a name resolution.
     *
     * @param host The host component of the URL.
     * @return `true` when the host is loopback or within a private address range.
     */
    fun isPrivateHost(host: String): Boolean {
        val normalisedHost = host.trim().trim('[', ']').lowercase()

        if (normalisedHost == LOOPBACK_HOST || normalisedHost == IPV6_LOOPBACK) {
            return true
        }

        if (normalisedHost.startsWith(LOOPBACK_ADDRESS_V4)) {
            return true
        }

        if (normalisedHost.startsWith(PRIVATE_PREFIX_TEN) ||
            normalisedHost.startsWith(PRIVATE_PREFIX_ONE_NINETY_TWO)
        ) {
            return true
        }

        if (normalisedHost.startsWith(PRIVATE_PREFIX_ONE_SEVENTY_TWO)) {
            val secondOctet = normalisedHost
                .removePrefix(PRIVATE_PREFIX_ONE_SEVENTY_TWO)
                .substringBefore('.')
                .toIntOrNull()
                ?: return false

            return secondOctet in PRIVATE_MINIMUM_SECOND_OCTET..PRIVATE_MAXIMUM_SECOND_OCTET
        }

        return false
    }
}

/**
 * Result of validating a bot server base URL.
 */
sealed class ServerUrlValidation {

    /**
     * A usable base URL.
     *
     * @param url The normalised URL, without a trailing slash.
     */
    data class Valid(val url: String) : ServerUrlValidation()

    /**
     * A rejected base URL.
     *
     * @param failure The reason the URL cannot be used.
     */
    data class Invalid(val failure: ServerUrlValidator.Failure) : ServerUrlValidation()
}
