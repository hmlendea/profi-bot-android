package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.checkin.EligibilityRefusal
import ro.nucilandia.profi.bot.checkin.classifyEligibility
import ro.nucilandia.profi.bot.checkin.isTransientRefusal

/**
 * Verifies how an eligibility refusal is classified.
 *
 * The classification decides whether the next attempt waits for the ordinary interval or for the
 * next calendar day, so an unrecognised reason must stay transient rather than turning into a whole
 * day without attempts.
 */
class EligibilityTests {

    @Test
    fun `the allowed value is not a refusal`() {
        assertEquals(EligibilityRefusal.None, classifyEligibility("Allowed"))
    }

    @Test
    fun `a recent check-in is a cooldown that clears on its own`() {
        val refusal = classifyEligibility("DisallowedDueToAccountRecentCheckIn")

        assertEquals(EligibilityRefusal.RecentCheckIn, refusal)
        assertTrue(isTransientRefusal(refusal))
    }

    @Test
    fun `an address that checked in recently is also treated as a cooldown`() {
        val refusal = classifyEligibility("DisallowedDueToIpAddressRecentCheckIn")

        assertEquals(EligibilityRefusal.RecentCheckIn, refusal)
        assertTrue(isTransientRefusal(refusal))
    }

    @Test
    fun `a daily limit is deferred to the next day`() {
        val refusal = classifyEligibility("DisallowedDueToDailyCheckInLimit")

        assertEquals(EligibilityRefusal.DailyLimit, refusal)
        assertFalse(isTransientRefusal(refusal))
    }

    @Test
    fun `an address limit is deferred to the next day`() {
        val refusal = classifyEligibility("DisallowedDueToIpAddressLimit")

        assertEquals(EligibilityRefusal.AddressLimit, refusal)
        assertFalse(isTransientRefusal(refusal))
    }

    @Test
    fun `an unrecognised reason stays transient`() {
        val refusal = classifyEligibility("DisallowedDueToSomethingNew")

        assertEquals(EligibilityRefusal.None, refusal)
        assertTrue(isTransientRefusal(refusal))
    }

    @Test
    fun `the allowed value is matched without regard to case`() {
        assertEquals(EligibilityRefusal.None, classifyEligibility("allowed"))
    }
}