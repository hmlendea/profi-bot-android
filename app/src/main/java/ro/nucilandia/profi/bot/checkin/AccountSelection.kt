package ro.nucilandia.profi.bot.checkin

/**
 * How the bot server chooses which account the next run should act on.
 *
 * The workflow sends the chosen strategy to the server endpoint
 * `GET /Users/{username}/accounts/next`, and the server applies it to the enabled accounts of
 * the user. The entry names are the names the server expects in the `strategy` query parameter.
 */
enum class AccountSelectionStrategy {
    /** Picks an enabled account at random. This is the default. */
    Random,

    /**
     * Picks the enabled account with the fewest successful check-ins today.
     *
     * Ties are broken by the lowest account identifier.
     */
    LeastCheckedInToday;

    companion object {
        /**
         * Resolves a stored strategy name.
         *
         * The spellings accepted by the reference client are mapped as well, so a value carried
         * over from a shared configuration still selects the strategy it named. An unknown name,
         * including one from a version that no longer exists, resolves to the default rather
         * than failing, so an unreadable setting cannot stop the schedule.
         *
         * @param storedName The persisted name.
         * @return The strategy, never `null`.
         */
        fun fromStoredName(storedName: String?): AccountSelectionStrategy {
            val normalisedName = storedName
                ?.replace("_", "")
                ?.replace("-", "")
                ?.trim()
                ?.lowercase()

            return when (normalisedName) {
                "leastcheckedin", "leastrecentlycheckedin", "leastcheckedintoday" ->
                    LeastCheckedInToday

                else -> Random
            }
        }
    }
}