package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.scheduling.CheckInSchedule
import ro.nucilandia.profi.bot.settings.AppSettings
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * Verifies the randomised interval derivation beyond the basic bounds.
 */
class CheckInScheduleEdgeCaseTests {

    @Test
    fun `the delay is the base interval when the offset is zero`() {
        assertEquals(
            42,
            CheckInSchedule.computeDelayMinutes(AppSettings(intervalMinutes = 42, jitterMinutes = 5), 0)
        )
    }

    @Test
    fun `each offset in the jitter range stays within the interval bounds`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 10)

        for (offset in -10..10) {
            val delay = CheckInSchedule.computeDelayMinutes(settings, offset)

            assertTrue("Offset $offset produced $delay", delay in 50..70)
        }
    }

    @Test
    fun `an offset larger than the jitter is clamped to the effective bounds`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 10)

        assertEquals(50, CheckInSchedule.computeDelayMinutes(settings, -100))
        assertEquals(70, CheckInSchedule.computeDelayMinutes(settings, 100))
    }

    @Test
    fun `a jitter larger than the interval keeps the minimum allowed interval`() {
        val settings = AppSettings(intervalMinutes = 6, jitterMinutes = 100)

        assertEquals(
            AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES,
            CheckInSchedule.computeDelayMinutes(settings, -50)
        )
    }

    @Test
    fun `a negative configured jitter is rejected`() {
        // The effective bounds invert when the jitter is negative, and the clamped
        // computation rejects the empty range; the settings screen rejects a negative
        // jitter before saving, so this path is unreachable from the application.
        val settings = AppSettings(intervalMinutes = 30, jitterMinutes = -5)

        val failure = runCatching {
            CheckInSchedule.computeRandomDelayMinutes(settings, Random(1))
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `a negative jitter inverts the effective bounds`() {
        val settings = AppSettings(intervalMinutes = 30, jitterMinutes = -5)

        assertEquals(35, settings.minimumIntervalMinutes)
        assertEquals(25, settings.maximumIntervalMinutes)
    }

    @Test
    fun `a random offset of zero is rejected when the jitter is negative`() {
        val settings = AppSettings(intervalMinutes = 30, jitterMinutes = -5)

        val failure = runCatching {
            CheckInSchedule.computeDelayMinutes(settings, 0)
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `a single-minute jitter can produce three distinct delays`() {
        val settings = AppSettings(intervalMinutes = 10, jitterMinutes = 1)
        val observed = mutableSetOf<Int>()
        val randomSource = Random(seed = 4)

        repeat(200) {
            observed.add(CheckInSchedule.computeRandomDelayMinutes(settings, randomSource))
        }

        assertEquals(setOf(9, 10, 11), observed)
    }

    @Test
    fun `the next-day delay uses the configured jitter when it is positive`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 5)
        val now = ZonedDateTime.of(2026, 11, 13, 9, 0, 0, 0, SCHEDULE_ZONE)
        val delays = mutableSetOf<Long>()

        repeat(200) {
            delays.add(
                CheckInSchedule.computeDelayUntilNextDayMinutes(
                    settings = settings,
                    randomSource = Random.Default,
                    now = now
                )
            )
        }

        // 15 hours = 900 minutes, plus or minus up to five minutes of jitter.
        assertTrue(delays.all { delay -> delay in 895L..905L })
        assertTrue(delays.size > 1)
    }

    @Test
    fun `the next-day delay with zero jitter is exactly the time to midnight`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        val now = ZonedDateTime.of(2026, 11, 13, 18, 30, 0, 0, SCHEDULE_ZONE)

        assertEquals(
            5 * 60L + 30L,
            CheckInSchedule.computeDelayUntilNextDayMinutes(settings = settings, now = now)
        )
    }

    @Test
    fun `the next-day delay honours a nonzero day start minute`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        val now = ZonedDateTime.of(2026, 11, 13, 23, 0, 0, 0, SCHEDULE_ZONE)

        // 60 minutes to midnight plus a 30-minute day start.
        assertEquals(
            90L,
            CheckInSchedule.computeDelayUntilNextDayMinutes(
                settings = settings,
                dayStartMinuteOfDay = 30,
                now = now
            )
        )
    }

    @Test
    fun `a midnight-adjacent run never returns a delay below one minute`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        val now = ZonedDateTime.of(2026, 11, 13, 23, 59, 59, 0, SCHEDULE_ZONE)

        assertEquals(1L, CheckInSchedule.computeDelayUntilNextDayMinutes(settings = settings, now = now))
    }

    @Test
    fun `the next-day delay is measured from the supplied instant forward`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        val early = ZonedDateTime.of(2026, 11, 13, 1, 0, 0, 0, SCHEDULE_ZONE)
        val late = ZonedDateTime.of(2026, 11, 13, 22, 0, 0, 0, SCHEDULE_ZONE)

        val earlyDelay = CheckInSchedule.computeDelayUntilNextDayMinutes(settings = settings, now = early)
        val lateDelay = CheckInSchedule.computeDelayUntilNextDayMinutes(settings = settings, now = late)

        assertTrue(earlyDelay > lateDelay)
        assertEquals(23 * 60L, earlyDelay)
        assertEquals(2 * 60L, lateDelay)
    }

    @Test
    fun `the next-day delay converts across time zones before reading the date`() {
        val settings = AppSettings(intervalMinutes = 60, jitterMinutes = 0)
        // 22:00 UTC in November is midnight in Bucharest, so the next day has just begun.
        val now = ZonedDateTime.of(2026, 11, 13, 22, 0, 0, 0, ZoneId.of("UTC"))

        assertEquals(
            24 * 60L,
            CheckInSchedule.computeDelayUntilNextDayMinutes(settings = settings, now = now)
        )
    }

    @Test
    fun `the effective bounds grow with a larger interval`() {
        val settings = AppSettings(intervalMinutes = 120, jitterMinutes = 20)

        assertEquals(100, settings.minimumIntervalMinutes)
        assertEquals(140, settings.maximumIntervalMinutes)
    }

    @Test
    fun `the maximum interval is clamped to the allowed maximum`() {
        val settings = AppSettings(intervalMinutes = 1400, jitterMinutes = 100)

        assertEquals(
            AppSettings.MAXIMUM_ALLOWED_INTERVAL_MINUTES,
            settings.maximumIntervalMinutes
        )
    }

    @Test
    fun `the minimum interval never falls below the allowed minimum`() {
        val settings = AppSettings(intervalMinutes = 1, jitterMinutes = 100)

        assertEquals(
            AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES,
            settings.minimumIntervalMinutes
        )
    }

    @Test
    fun `a randomised delay is never outside the configured bounds`() {
        val settings = AppSettings(intervalMinutes = 15, jitterMinutes = 7)
        val randomSource = Random(2024)

        repeat(500) {
            val delay = CheckInSchedule.computeRandomDelayMinutes(settings, randomSource)

            assertTrue(delay in settings.minimumIntervalMinutes..settings.maximumIntervalMinutes)
        }
    }

    @Test
    fun `a randomised delay is reproducible for the same seed`() {
        val settings = AppSettings(intervalMinutes = 30, jitterMinutes = 5)

        val first = (1..30).map { CheckInSchedule.computeRandomDelayMinutes(settings, Random(555)) }
        val second = (1..30).map { CheckInSchedule.computeRandomDelayMinutes(settings, Random(555)) }

        assertEquals(first, second)
    }

    @Test
    fun `an unrestricted jitter of zero is deterministic`() {
        val settings = AppSettings(intervalMinutes = 30, jitterMinutes = 0)

        assertFalse(
            CheckInSchedule.computeRandomDelayMinutes(settings, Random(9)) !=
                CheckInSchedule.computeRandomDelayMinutes(settings, Random(11))
        )
    }

    private companion object {
        val SCHEDULE_ZONE: ZoneId = ZoneId.of("Europe/Bucharest")
    }
}
