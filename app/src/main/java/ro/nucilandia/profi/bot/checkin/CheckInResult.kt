package ro.nucilandia.profi.bot.checkin

/**
 * Outcome of a check-in attempt.
 *
 * @param isSuccessful Whether a check-in was actually recorded.
 * @param message A summary suitable for the activity log and the user interface.
 * @param deferToNextDay Whether the next attempt should skip the remaining intervals of the current
 * day, which is set when the bot server refused the check-in for a reason that cannot clear before
 * the calendar date changes.
 */
data class CheckInResult(
    val isSuccessful: Boolean,
    val message: String,
    val deferToNextDay: Boolean = false
) {
    companion object {
        /**
         * Creates a result for a check-in that did not run.
         *
         * @param message The reason the check-in did not run.
         * @param deferToNextDay Whether the next attempt should wait for the next day.
         * @return The result.
         */
        fun skipped(message: String, deferToNextDay: Boolean = false): CheckInResult =
            CheckInResult(
                isSuccessful = false,
                message = message,
                deferToNextDay = deferToNextDay
            )

        /**
         * Creates a result for a failed check-in.
         *
         * @param message The failure description.
         * @param deferToNextDay Whether the next attempt should wait for the next day.
         * @return The result.
         */
        fun failed(message: String, deferToNextDay: Boolean = false): CheckInResult =
            CheckInResult(
                isSuccessful = false,
                message = message,
                deferToNextDay = deferToNextDay
            )

        /**
         * Creates a result for a completed check-in.
         *
         * @param message The success description.
         * @return The result.
         */
        fun succeeded(message: String): CheckInResult =
            CheckInResult(isSuccessful = true, message = message)
    }
}