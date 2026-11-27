package ro.nucilandia.profi.bot.session

/**
 * Cached authentication session of one account.
 *
 * @param accountIdentifier The bot server identifier of the account that owns the session.
 * @param accessToken The OAuth access token issued by the identity provider.
 * @param expiresAtMillis The expiry time in milliseconds since the epoch, or `0` when the identity
 * provider did not state one.
 */
data class AccountSession(
    val accountIdentifier: String = "",
    val accessToken: String = "",
    val expiresAtMillis: Long = 0L
) {
    /** Whether the session holds a token that can still be used. */
    val isUsable: Boolean
        get() = accessToken.isNotBlank() && !isExpired()

    /**
     * Whether the session can no longer be used.
     *
     * @param nowMillis The current time in milliseconds since the epoch.
     * @return `true` when the token has expired or is about to expire.
     */
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAtMillis > 0L && nowMillis >= expiresAtMillis - EXPIRY_MARGIN_MILLIS

    private companion object {
        /** The margin that discards a token shortly before it actually expires. */
        const val EXPIRY_MARGIN_MILLIS = 60_000L
    }
}