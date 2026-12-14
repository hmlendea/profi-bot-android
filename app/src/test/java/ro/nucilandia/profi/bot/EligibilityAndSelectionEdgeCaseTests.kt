package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.checkin.EligibilityRefusal
import ro.nucilandia.profi.bot.checkin.classifyEligibility
import ro.nucilandia.profi.bot.checkin.isTransientRefusal

/**
 * Verifies eligibility classification and result factories exhaustively.
 */
class EligibilityAndSelectionEdgeCaseTests {

    @Test
    fun `the allowed value is matched case-insensitively in every casing`() {
        for (value in listOf("Allowed", "ALLOWED", "allowed", "AlLoWeD")) {
            assertEquals(value, EligibilityRefusal.None, classifyEligibility(value))
        }
    }

    @Test
    fun `a cooldown keyword is a recent check-in`() {
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("DisallowedDueToCooldown"))
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("account cooldown active"))
    }

    @Test
    fun `a spaced recent check-in phrase is recognised`() {
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("Disallowed due to recent check-in")
        )
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("RECENTCHECKIN")
        )
    }

    @Test
    fun `a recent check-in wins over address and daily keywords`() {
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("DisallowedDueToIpAddressRecentCheckIn")
        )
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("recentcheckin and daily limit and ipaddress")
        )
    }

    @Test
    fun `an address keyword wins over daily keywords`() {
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("DisallowedDueToIpAddressDailyLimit")
        )
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("DisallowedDueToAddressLimit")
        )
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("ip address limit exceeded")
        )
    }

    @Test
    fun `each daily keyword defers to the next day`() {
        for (value in listOf("daily", "limit", "exceeded", "expired", "blocked")) {
            val refusal = classifyEligibility("Disallowed:$value")

            assertEquals("Keyword $value", EligibilityRefusal.DailyLimit, refusal)
            assertFalse("Keyword $value", isTransientRefusal(refusal))
        }
    }

    @Test
    fun `unrecognised and empty refusals stay transient`() {
        for (value in listOf("", "Disallowed", "SomethingElse", "Denied")) {
            val refusal = classifyEligibility(value)

            assertEquals(value, EligibilityRefusal.None, refusal)
            assertTrue(value, isTransientRefusal(refusal))
        }
    }

    @Test
    fun `only none and recent check-in are transient`() {
        assertTrue(isTransientRefusal(EligibilityRefusal.None))
        assertTrue(isTransientRefusal(EligibilityRefusal.RecentCheckIn))
        assertFalse(isTransientRefusal(EligibilityRefusal.DailyLimit))
        assertFalse(isTransientRefusal(EligibilityRefusal.AddressLimit))
    }

    @Test
    fun `a skipped result can defer to the next day`() {
        val result = ro.nucilandia.profi.bot.checkin.CheckInResult.skipped("later", deferToNextDay = true)

        assertFalse(result.isSuccessful)
        assertTrue(result.deferToNextDay)
        assertEquals("later", result.message)
    }

    @Test
    fun `a failed result can defer to the next day`() {
        val result = ro.nucilandia.profi.bot.checkin.CheckInResult.failed("nope", deferToNextDay = true)

        assertFalse(result.isSuccessful)
        assertTrue(result.deferToNextDay)
    }

    @Test
    fun `results default to not deferring`() {
        assertFalse(ro.nucilandia.profi.bot.checkin.CheckInResult.skipped("x").deferToNextDay)
        assertFalse(ro.nucilandia.profi.bot.checkin.CheckInResult.failed("x").deferToNextDay)
        assertFalse(ro.nucilandia.profi.bot.checkin.CheckInResult.succeeded("x").deferToNextDay)
    }

    @Test
    fun `direct construction keeps every field`() {
        val result = ro.nucilandia.profi.bot.checkin.CheckInResult(
            isSuccessful = true,
            message = "done",
            deferToNextDay = true
        )

        assertTrue(result.isSuccessful)
        assertEquals("done", result.message)
        assertTrue(result.deferToNextDay)
    }
}
