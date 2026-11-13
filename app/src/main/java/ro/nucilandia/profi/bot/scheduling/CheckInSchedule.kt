package ro.nucilandia.profi.bot.scheduling

import ro.nucilandia.profi.bot.settings.AppSettings

/**
 * Derives the delay until the next scheduled check-in.
 *
 * The interval is the configured base interval plus a uniform random offset within the configured
 * jitter, which spreads the check-ins so that they do not repeat at the same minute every day.
 * The result is clamped to the allowed interval bounds that the server's rate limits tolerate.
 */
object CheckInSchedule {

    /**
     * Computes the delay for the next check-in.
     *
     * @param settings The configured settings.
     * @param randomOffsetMinutes Jitter chosen uniformly in `[-jitterMinutes, jitterMinutes]`.
     * @return The delay in minutes, clamped to the allowed bounds.
     */
    fun computeDelayMinutes(settings: AppSettings, randomOffsetMinutes: Int): Int =
        (settings.intervalMinutes + randomOffsetMinutes)
            .coerceIn(settings.minimumIntervalMinutes, settings.maximumIntervalMinutes)

    /**
     * Computes the delay for the next check-in using a random jitter.
     *
     * @param settings The configured settings.
     * @param randomSource Source of random numbers, injectable for tests.
     * @return The delay in minutes.
     */
    fun computeRandomDelayMinutes(
        settings: AppSettings,
        randomSource: kotlin.random.Random = kotlin.random.Random.Default
    ): Int {
        val jitterBound = settings.jitterMinutes.coerceAtLeast(0)

        if (jitterBound == 0) {
            return computeDelayMinutes(settings, 0)
        }

        val randomOffsetMinutes = randomSource.nextInt(
            from = -jitterBound,
            until = jitterBound + 1
        )

        return computeDelayMinutes(settings, randomOffsetMinutes)
    }

    /**
     * Computes the delay until the first check-in opportunity of the next calendar day.
     *
     * A refusal that is tied to the calendar date does not clear while the date is unchanged, so a
     * run that meets one is deferred to the next day instead of being retried at the next interval.
     * The delay is the time until the next day's window opens, spread by the same random jitter that
     * an ordinary interval carries so that the daily start does not settle on a fixed minute. It is
     * never shorter than one minute, so a run that starts just before midnight cannot schedule
     * itself into the past.
     *
     * The calendar day is the one that the reference client and the bot server both use, which is
     * the Romania/Bucharest zone rather than the device zone. The instant is converted into that
     * zone before its date is read, because reading the date in the instant's own zone would place
     * a late-evening run on the wrong day and produce a delay that points into the past.
     *
     * @param settings The configured settings.
     * @param dayStartMinuteOfDay The minute of the day at which the next day's window opens, which
     * defaults to midnight.
     * @param randomSource Source of random numbers, injectable for tests.
     * @param now The current instant, injectable for tests.
     * @return The delay in minutes until the next day's first opportunity.
     */
    fun computeDelayUntilNextDayMinutes(
        settings: AppSettings,
        dayStartMinuteOfDay: Int = 0,
        randomSource: kotlin.random.Random = kotlin.random.Random.Default,
        now: java.time.ZonedDateTime = java.time.ZonedDateTime.now(SCHEDULE_ZONE)
    ): Long {
        val zonedNow = now.withZoneSameInstant(SCHEDULE_ZONE)
        val startOfToday = zonedNow.toLocalDate().atStartOfDay(SCHEDULE_ZONE)
        val nextStart = startOfToday
            .plusDays(1)
            .plusMinutes(dayStartMinuteOfDay.toLong())

        val minutesUntilStart = java.time.Duration.between(zonedNow, nextStart).toMinutes()
        val randomOffsetMinutes = randomJitterMinutes(settings, randomSource)

        return (minutesUntilStart + randomOffsetMinutes).coerceAtLeast(MINIMUM_DAILY_DELAY_MINUTES)
    }

    /** Chooses the random offset that an interval carries. */
    private fun randomJitterMinutes(
        settings: AppSettings,
        randomSource: kotlin.random.Random
    ): Int {
        val jitterBound = settings.jitterMinutes.coerceAtLeast(0)

        if (jitterBound == 0) {
            return 0
        }

        return randomSource.nextInt(from = -jitterBound, until = jitterBound + 1)
    }

    /** The zone whose calendar day the bot server and the reference client use. */
    private val SCHEDULE_ZONE: java.time.ZoneId = java.time.ZoneId.of("Europe/Bucharest")
    /** The shortest delay that a deferred run may wait, so that it never targets the past. */
    private const val MINIMUM_DAILY_DELAY_MINUTES = 1L
}