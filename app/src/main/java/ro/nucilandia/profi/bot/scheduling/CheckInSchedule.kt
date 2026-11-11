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
}