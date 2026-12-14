package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy
import ro.nucilandia.profi.bot.checkin.EligibilityRefusal
import ro.nucilandia.profi.bot.checkin.classifyEligibility
import ro.nucilandia.profi.bot.network.ConnectionType
import ro.nucilandia.profi.bot.theme.ThemeMode

/**
 * Property-style sweeps over the small enumerations and classifiers of the application.
 */
class ClassificationSweepTests {

    @Test
    fun `every eligibility refusal round-trips through its keyword`() {
        val cases = mapOf(
            EligibilityRefusal.RecentCheckIn to listOf(
                "DisallowedDueToAccountRecentCheckIn",
                "DisallowedDueToIpAddressRecentCheckIn",
                "recentcheckin", "RECENT CHECK-IN", "cooldown period"
            ),
            EligibilityRefusal.AddressLimit to listOf(
                "DisallowedDueToIpAddressLimit", "ipaddress", "IP Address", "address limit"
            ),
            EligibilityRefusal.DailyLimit to listOf(
                "daily limit", "DailyLimit", "limit exceeded", "EXPIRED", "account blocked"
            ),
            EligibilityRefusal.None to listOf("", "Allowed", "allowed", "unknown", "Denied")
        )

        for ((expected, values) in cases) {
            for (value in values) {
                assertEquals("Value '$value'", expected, classifyEligibility(value))
            }
        }
    }

    @Test
    fun `classification precedence is recent then address then daily`() {
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("recentcheckin ipaddress daily")
        )
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("ipaddress daily excluded")
        )
    }

    @Test
    fun `transience matches the classification table`() {
        for (refusal in EligibilityRefusal.entries) {
            val expectedTransient = refusal == EligibilityRefusal.None || refusal == EligibilityRefusal.RecentCheckIn

            assertEquals(refusal.name, expectedTransient, ro.nucilandia.profi.bot.checkin.isTransientRefusal(refusal))
        }
    }

    @Test
    fun `stored names round-trip for every enumeration`() {
        for (strategy in AccountSelectionStrategy.entries) {
            assertEquals(strategy, AccountSelectionStrategy.fromStoredName(strategy.name))
        }
        for (themeMode in ThemeMode.entries) {
            assertEquals(themeMode, ThemeMode.fromStoredName(themeMode.name))
        }
    }

    @Test
    fun `unknown suffixes and prefixes fall back to the defaults`() {
        for (name in listOf("Random2", "XRandom", "Random ", " Random", "RANDOM")) {
            assertEquals(name, AccountSelectionStrategy.Random, AccountSelectionStrategy.fromStoredName(name))
        }
        for (name in listOf("System2", "XSystem", "system", "SYSTEM")) {
            assertEquals(name, ThemeMode.System, ThemeMode.fromStoredName(name))
        }
    }

    @Test
    fun `connection descriptions are pairwise distinct and stable`() {
        val descriptions = ConnectionType.entries.map { connectionType ->
            ro.nucilandia.profi.bot.network.CheckInNetworkPolicy.connectionDescription(connectionType)
        }

        assertEquals(descriptions.size, descriptions.toSet().size)
        assertNotEquals(descriptions[0], descriptions[1])
    }

    @Test
    fun `the connection count is six`() {
        assertEquals(6, ConnectionType.entries.size)
    }

    @Test
    fun `the eligibility refusal count is four`() {
        assertEquals(4, EligibilityRefusal.entries.size)
    }

    @Test
    fun `classification is case-insensitive for every keyword family`() {
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("RECENTCHECKIN"))
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("RecentCheckIn"))
        assertEquals(EligibilityRefusal.AddressLimit, classifyEligibility("IPADDRESS"))
        assertEquals(EligibilityRefusal.DailyLimit, classifyEligibility("DAILY"))
        assertEquals(EligibilityRefusal.DailyLimit, classifyEligibility("LiMiT"))
    }

    @Test
    fun `keywords embedded in longer words still match`() {
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("xxrecentcheckinyy"))
        assertEquals(EligibilityRefusal.DailyLimit, classifyEligibility("unlimiteddailyx"))
        assertFalse(ro.nucilandia.profi.bot.checkin.isTransientRefusal(classifyEligibility("xxblockedxx")))
    }
}
