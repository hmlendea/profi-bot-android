package ro.nucilandia.profi.bot.network

/**
 * Decides whether the current connection permits a check-in.
 *
 * The policy is kept free of Android types so that the decision can be verified without a device
 * and so that the worker, the manual action, and the settings screen all apply the same rule.
 */
object CheckInNetworkPolicy {

    /**
     * Whether a check-in may proceed over the given connection.
     *
     * Without the mobile-data restriction any connection is accepted, because the scheduled work
     * already waits for connectivity. With the restriction the connection must be mobile data, so
     * every other kind of connection, including one whose kind could not be determined, is
     * refused rather than presumed acceptable.
     *
     * @param connectionType The current connection type.
     * @param mobileDataOnly Whether the check-ins are restricted to mobile data.
     * @return `true` when the check-in may proceed.
     */
    fun isPermitted(connectionType: ConnectionType, mobileDataOnly: Boolean): Boolean {
        if (!mobileDataOnly) {
            return true
        }

        return connectionType == ConnectionType.Cellular
    }

    /**
     * Describes the current connection for a refusal message.
     *
     * The description is a clause that completes a sentence, so it is written in the lower case
     * and it names the connection rather than a remedy, which keeps the message correct whichever
     * connection the device happens to be using.
     *
     * @param connectionType The current connection type.
     * @return The description of the connection.
     */
    fun connectionDescription(connectionType: ConnectionType): String = when (connectionType) {
        ConnectionType.Cellular -> "the device is connected to mobile data"
        ConnectionType.Wifi -> "the device is connected to Wi-Fi"
        ConnectionType.Ethernet -> "the device is connected through Ethernet"
        ConnectionType.Other -> "the device uses a connection that is neither mobile data nor Wi-Fi"
        ConnectionType.Unknown -> "the connection type could not be determined"
        ConnectionType.None -> "the device has no network connection"
    }
}
