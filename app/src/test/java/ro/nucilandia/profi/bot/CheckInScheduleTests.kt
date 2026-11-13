package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.scheduling.CheckInSchedule
import ro.nucilandia.profi.bot.settings.AppSettings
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

    private companion object {
        const val RANDOM_SAMPLE_SIZE = 200
        const val DEFAULT_MINIMUM_INTERVAL_MINUTES = 7
        const val DEFAULT_MAXIMUM_INTERVAL_MINUTES = 13
    }
}