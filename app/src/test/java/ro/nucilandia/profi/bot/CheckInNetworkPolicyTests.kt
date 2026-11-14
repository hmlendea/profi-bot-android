package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.network.CheckInNetworkPolicy
import ro.nucilandia.profi.bot.network.ConnectionTransports
import ro.nucilandia.profi.bot.network.ConnectionType
import ro.nucilandia.profi.bot.network.classifyConnection

/**
 * Verifies the rule that decides whether the current connection permits a check-in.
 *
 * The rule is the only guard between the configured restriction and the network, so every
 * connection kind is covered on both sides of the setting, including the kinds that the resolver
 * reports when it cannot inspect the network.
 */
class CheckInNetworkPolicyTests {

    @Test
    fun `an unrestricted run proceeds over every connection`() {
        for (connectionType in ConnectionType.entries) {
            assertTrue(
                "The connection $connectionType was refused without a restriction.",
                CheckInNetworkPolicy.isPermitted(connectionType, mobileDataOnly = false)
            )
        }
    }

    @Test
    fun `a restricted run proceeds only over mobile data`() {
        assertTrue(CheckInNetworkPolicy.isPermitted(ConnectionType.Cellular, mobileDataOnly = true))

        val refusedConnections = ConnectionType.entries - ConnectionType.Cellular

        for (connectionType in refusedConnections) {
            assertFalse(
                "The connection $connectionType was permitted by a mobile-data restriction.",
                CheckInNetworkPolicy.isPermitted(connectionType, mobileDataOnly = true)
            )
        }
    }

    @Test
    fun `an undetermined connection is refused by a restriction`() {
        assertFalse(CheckInNetworkPolicy.isPermitted(ConnectionType.Unknown, mobileDataOnly = true))
        assertFalse(CheckInNetworkPolicy.isPermitted(ConnectionType.None, mobileDataOnly = true))
    }

    @Test
    fun `mobile data takes precedence over every other transport`() {
        assertEquals(
            ConnectionType.Cellular,
            classifyConnection(
                ConnectionTransports(hasCellular = true, hasWifi = true, hasEthernet = true)
            )
        )
    }

    @Test
    fun `a local network is classified when it carries no mobile data`() {
        assertEquals(
            ConnectionType.Ethernet,
            classifyConnection(ConnectionTransports(hasWifi = true, hasEthernet = true))
        )
        assertEquals(ConnectionType.Wifi, classifyConnection(ConnectionTransports(hasWifi = true)))
        assertEquals(ConnectionType.Ethernet, classifyConnection(ConnectionTransports(hasEthernet = true)))
    }

    @Test
    fun `a tunnel without a known underlying transport is classified as other`() {
        assertEquals(ConnectionType.Other, classifyConnection(ConnectionTransports()))
    }

    @Test
    fun `every connection kind has its own description`() {
        val descriptions = ConnectionType.entries.map { connectionType ->
            CheckInNetworkPolicy.connectionDescription(connectionType)
        }

        assertEquals(ConnectionType.entries.size, descriptions.toSet().size)

        for (description in descriptions) {
            assertTrue("The description of a connection is blank.", description.isNotBlank())
        }
    }
}
