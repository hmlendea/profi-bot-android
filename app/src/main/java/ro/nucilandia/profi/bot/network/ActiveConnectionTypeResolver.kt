package ro.nucilandia.profi.bot.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Reports the kind of connection that the device currently uses.
 *
 * The resolver reads the transports of the active network rather than the deprecated connection
 * types, because the transports distinguish mobile data from a local network on every supported
 * Android version.
 */
object ActiveConnectionTypeResolver {

    /**
     * Resolves the current connection type.
     *
     * A device with no connectivity service, an unreadable state, or no active network is
     * reported as undetermined or absent rather than as mobile data, so that a restriction to
     * mobile data never permits a check-in on the strength of a failed query.
     *
     * @param context Any context.
     * @return The connection type.
     */
    fun resolve(context: Context): ConnectionType {
        val connectivityManager = context.applicationContext
            .getSystemService(ConnectivityManager::class.java)
            ?: return ConnectionType.Unknown

        val networkCapabilities = try {
            connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
        } catch (exception: SecurityException) {
            android.util.Log.w(TAG, "The active network could not be inspected.", exception)

            return ConnectionType.Unknown
        } ?: return ConnectionType.None

        return classifyConnection(
            ConnectionTransports(
                hasCellular = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                hasWifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                hasEthernet = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            )
        )
    }

    private const val TAG = "ActiveConnectionType"
}
