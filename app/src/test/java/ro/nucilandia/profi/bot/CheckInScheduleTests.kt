package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.scheduling.CheckInSchedule
import ro.nucilandia.profi.bot.settings.AppSettings
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * Verifies the randomised check-in interval derivation.
 */
class CheckInScheduleTests {

    @Test
    fun `the default settings schedule every ten minutes`() {
        val settings = AppSettings()

        assertEquals(10, settings.intervalMinutes)
        assertEquals(3, settings.jitterMinutes)
    }

    @Test
    fun `the default schedule spans seven to thirteen minutes`() {
        val settings = AppSettings()

        assertEquals(7, settings.minimumIntervalMinutes)
        assertEquals(13, settings.maximumIntervalMinutes)
    }

    @Test
    fun `every default offset stays within three minutes of the interval`() {
        val settings = AppSettings()
        val randomSource = Random(seed = 4321)

        repeat(RANDOM_SAMPLE_SIZE) {
            val delay = CheckInSchedule.computeRandomDelayMinutes(settings, randomSource)

            assertTrue(
                "The delay $delay exceeded the default offset.",
                delay in DEFAULT_MINIMUM_INTERVAL_MINUTES..DEFAULT_MAXIMUM_INTERVAL_MINUTES
            )
        }
    }

    @Test
    fun `a positive offset delays the check-in`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 10)

        assertEquals(65, CheckInSchedule.computeDelayMinutes(settings, 5))
    }

    @Test
    fun `a negative offset advances the check-in`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 10)

        assertEquals(55, CheckInSchedule.computeDelayMinutes(settings, -5))
    }

    @Test
    fun `the delay never falls below the allowed minimum`() {
        val settings = AppSettings(intervalMinutes = 6, jitterMinutes = 10)

        assertEquals(
            AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES,
            CheckInSchedule.computeDelayMinutes(settings, -10)
        )
    }

    @Test
    fun `the delay never exceeds the allowed maximum`() {
        val settings = AppSettings(intervalMinutes = 1440, jitterMinutes = 60)

        assertEquals(
            AppSettings.MAXIMUM_ALLOWED_INTERVAL_MINUTES,
            CheckInSchedule.computeDelayMinutes(settings, 60)
        )
    }

    @Test
    fun `the effective bounds are clamped to the allowed range`() {
        val settings = AppSettings(intervalMinutes = 6, jitterMinutes = 10)

        assertTrue(settings.minimumIntervalMinutes >= AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES)
        assertEquals(16, settings.maximumIntervalMinutes)
    }

    @Test
    fun `a zero jitter always produces the base interval`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)

        assertEquals(60, CheckInSchedule.computeRandomDelayMinutes(settings))
    }

    @Test
    fun `every randomised delay falls within the configured bounds`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 10)
        val randomSource = Random(seed = 1234)

        repeat(RANDOM_SAMPLE_SIZE) {
            val delay = CheckInSchedule.computeRandomDelayMinutes(settings, randomSource)

            assertTrue(
                "The delay $delay exceeded the configured bounds.",
                delay in settings.minimumIntervalMinutes..settings.maximumIntervalMinutes
            )
        }
    }

    @Test
    fun `a deferred run waits until the next day rather than one interval`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        // 09:00 in the scheduling zone, so eighteen hours remain until midnight.
        val now = ZonedDateTime.of(2026, 11, 13, 9, 0, 0, 0, SCHEDULE_ZONE)

        val delay = CheckInSchedule.computeDelayUntilNextDayMinutes(
            settings = settings,
            dayStartMinuteOfDay = 0,
            now = now
        )

        assertEquals(15 * 60L, delay)
        assertTrue("The delay $delay did not exceed one interval.", delay > settings.maximumIntervalMinutes)
    }

    @Test
    fun `a deferred run just before midnight never targets the past`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        val now = ZonedDateTime.of(2026, 11, 13, 23, 59, 30, 0, SCHEDULE_ZONE)

        val delay = CheckInSchedule.computeDelayUntilNextDayMinutes(
            settings = settings,
            dayStartMinuteOfDay = 0,
            now = now
        )

        assertTrue("The delay $delay was not positive.", delay >= 1L)
    }

    @Test
    fun `the next day is measured in the scheduling zone`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        // 23:30 UTC is already the next calendar day in the scheduling zone during winter time.
        val now = ZonedDateTime.of(2026, 11, 13, 23, 30, 0, 0, ZoneId.of("UTC"))

        val delay = CheckInSchedule.computeDelayUntilNextDayMinutes(
            settings = settings,
            dayStartMinuteOfDay = 0,
            now = now
        )

        // The scheduling zone is two hours ahead in November, so 23:30 UTC is 01:30 on the 14th and
        // the next day begins in roughly 22 hours and 30 minutes.
        assertEquals(22 * 60L + 30L, delay)
    }

    private companion object {
        const val RANDOM_SAMPLE_SIZE = 200
        const val DEFAULT_MINIMUM_INTERVAL_MINUTES = 7
        const val DEFAULT_MAXIMUM_INTERVAL_MINUTES = 13

        /** The zone whose calendar day the schedule uses, matching the production constant. */
        val SCHEDULE_ZONE: ZoneId = ZoneId.of("Europe/Bucharest")
    }
}