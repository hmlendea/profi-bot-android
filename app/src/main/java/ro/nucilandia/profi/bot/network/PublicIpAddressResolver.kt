package ro.nucilandia.profi.bot.network

/**
 * Resolves the public IP address reported to the bot server.
 *
 * The server records the address with every check-in and rejects check-ins that exceed the
 * per-address limits, so the value must be the public address of the network the device uses.
 * The result is cached because the address rarely changes and the resolver is consulted before
 * each check-in.
 */
class PublicIpAddressResolver(
    private val transport: HttpTransport,
    private val resolverUrl: String = DEFAULT_RESOLVER_URL,
    private val fallbackAddress: String = FALLBACK_ADDRESS
) {

    private var cachedAddress: String? = null

    /**
     * Resolves the public IP address.
     *
     * @return The public IP address, or the fallback address when it cannot be resolved.
     */
    fun resolve(): String {
        cachedAddress?.let { address -> return address }

        val address = runCatching {
            val response = transport.execute(resolverUrl, "GET")

            response.body.trim().takeIf { it.isNotBlank() && response.isSuccessful }
        }.getOrNull() ?: fallbackAddress

        cachedAddress = address

        return address
    }

    /** Clears the cached address so that the next call resolves it again. */
    fun invalidate() {
        cachedAddress = null
    }

    companion object {
        /** Resolver used by the reference client. */
        const val DEFAULT_RESOLVER_URL = "https://api.ipify.org"

        /** Address used when the public address cannot be resolved. */
        const val FALLBACK_ADDRESS = "0.0.0.0"
    }
}