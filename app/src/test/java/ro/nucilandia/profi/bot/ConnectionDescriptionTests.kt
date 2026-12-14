package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.CheckInNetworkPolicy
import ro.nucilandia.profi.bot.network.ConnectionType

/**
 * Verifies the exact wording of every connection description used in refusal messages.
 */
class ConnectionDescriptionTests {

    @Test
    fun `the cellular description`() {
        assertEquals(
            "the device is connected to mobile data",
            CheckInNetworkPolicy.connectionDescription(ConnectionType.Cellular)
        )
    }

    @Test
    fun `the Wi-Fi description`() {
        assertEquals(
            "the device is connected to Wi-Fi",
            CheckInNetworkPolicy.connectionDescription(ConnectionType.Wifi)
        )
    }

    @Test
    fun `the Ethernet description`() {
        assertEquals(
            "the device is connected through Ethernet",
            CheckInNetworkPolicy.connectionDescription(ConnectionType.Ethernet)
        )
    }

    @Test
    fun `the other description`() {
        assertEquals(
            "the device uses a connection that is neither mobile data nor Wi-Fi",
            CheckInNetworkPolicy.connectionDescription(ConnectionType.Other)
        )
    }

    @Test
    fun `the unknown description`() {
        assertEquals(
            "the connection type could not be determined",
            CheckInNetworkPolicy.connectionDescription(ConnectionType.Unknown)
        )
    }

    @Test
    fun `the none description`() {
        assertEquals(
            "the device has no network connection",
            CheckInNetworkPolicy.connectionDescription(ConnectionType.None)
        )
    }

    @Test
    fun `every description is a lower-case clause without a trailing period`() {
        for (connectionType in ConnectionType.entries) {
            val description = CheckInNetworkPolicy.connectionDescription(connectionType)

            assertTrue(description.first().isLowerCase())
            assertFalse(description.endsWith("."))
            assertTrue(description.isNotBlank())
        }
    }

    @Test
    fun `an unrestricted run is permitted over every connection kind`() {
        for (connectionType in ConnectionType.entries) {
            assertTrue(
                connectionType.name,
                CheckInNetworkPolicy.isPermitted(connectionType, mobileDataOnly = false)
            )
        }
    }

    @Test
    fun `a restricted run permits only cellular`() {
        for (connectionType in ConnectionType.entries) {
            assertEquals(
                connectionType.name,
                connectionType == ConnectionType.Cellular,
                CheckInNetworkPolicy.isPermitted(connectionType, mobileDataOnly = true)
            )
        }
    }
}
