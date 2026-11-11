package ro.nucilandia.profi.bot.checkin

/**
 * Outcome of a check-in attempt.
 *
 * @param isSuccessful Whether a check-in was actually recorded.
 * @param message A summary suitable for the activity log and the user interface.
 */
data class CheckInResult(
    val isSuccessful: Boolean,
    val message: String
) {
    companion object {
        /**
         * Creates a result for a check-in that did not run.
         *
         * @param message The reason the check-in did not run.
         * @return The result.
         */
        fun skipped(message: String): CheckInResult =
            CheckInResult(isSuccessful = false, message = message)

        /**
         * Creates a result for a failed check-in.
         *
         * @param message The failure description.
         * @return The result.
         */
        fun failed(message: String): CheckInResult =
            CheckInResult(isSuccessful = false, message = message)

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