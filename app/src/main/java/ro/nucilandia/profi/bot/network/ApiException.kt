package ro.nucilandia.profi.bot.network

/**
 * Failure raised when a remote endpoint rejects a request or cannot be reached.
 *
 * @param message A message suitable for the user interface.
 * @param statusCode The HTTP status code, or `0` when no response was received.
 * @param errorCode The machine-readable error code supplied by the server, when available.
 * @param cause The underlying exception, when the failure wrapped one.
 */
class ApiException(
    message: String,
    val statusCode: Int = 0,
    val errorCode: String? = null,
    cause: Throwable? = null
) : Exception(message, cause) {

    /** Whether the request failed because the credentials were rejected. */
    val isAuthenticationFailure: Boolean
        get() = statusCode == UNAUTHORISED_STATUS ||
            statusCode == FORBIDDEN_STATUS ||
            errorCode == CODE_AUTHENTICATION_FAILURE ||
            errorCode == CODE_UNAUTHORISED

    private companion object {
        const val UNAUTHORISED_STATUS = 401
        const val FORBIDDEN_STATUS = 403

        const val CODE_AUTHENTICATION_FAILURE = "AUTHENTICATION_FAILURE"
        const val CODE_UNAUTHORISED = "UNAUTHORISED"
    }
}