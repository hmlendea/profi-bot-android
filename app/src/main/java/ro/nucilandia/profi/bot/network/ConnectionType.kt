package ro.nucilandia.profi.bot.network

/**
 * The kind of connection that currently carries the application traffic.
 *
 * The distinction exists because a check-in can be restricted to mobile data, which the
 * connectivity API expresses through transports rather than through a connection type of its own.
 */
enum class ConnectionType {
    /** A mobile network, which is the only connection that counts as mobile data. */
    Cellular,

    /** A wireless local network. */
    Wifi,

    /** A wired local network. */
    Ethernet,

    /** A connection whose transport is neither mobile data nor a local network, such as a VPN. */
    Other,

    /** The connection could not be inspected, so its kind is undetermined. */
    Unknown,

    /** There is no active connection at all. */
    None
}

/**
 * The transports that the active network reports.
 *
 * The capability object of a network can hold several transports at once, so the transports are
 * modelled as a set of flags that the classification then reduces to a single connection type.
 * A tunnel is deliberately absent: Android does not expose the transport that a tunnel carries,
 * so a tunnelled connection reports none of the flags and is classified as an ordinary other
 * connection rather than being presumed to be either kind.
 */
data class ConnectionTransports(
    val hasCellular: Boolean = false,
    val hasWifi: Boolean = false,
    val hasEthernet: Boolean = false
)

/**
 * Reduces the reported transports to the connection type that the policy reasons about.
 *
 * Mobile data takes precedence over every other transport, because a network that reports it
 * charges the mobile data allowance that the check-in is meant to use. A local network follows,
 * and a network that reports none of the known transports is reported as an ordinary other
 * connection rather than being presumed to be any particular kind.
 *
 * @param transports The transports reported by the active network.
 * @return The connection type.
 */
fun classifyConnection(transports: ConnectionTransports): ConnectionType = when {
    transports.hasCellular -> ConnectionType.Cellular
    transports.hasEthernet -> ConnectionType.Ethernet
    transports.hasWifi -> ConnectionType.Wifi
    else -> ConnectionType.Other
}
