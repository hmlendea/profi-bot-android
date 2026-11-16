package ro.nucilandia.profi.bot.checkin

import ro.nucilandia.profi.bot.botserver.dto.BotServerAccount
import kotlin.math.ceil

/**
 * How the workflow chooses which account to act on.
 *
 * The reference client acts on a single account that its configuration names, while this application
 * discovers every enabled account of the user and picks one per run. The strategy decides which.
 */
enum class AccountSelectionStrategy {
    /** Picks an account at random, which is the default and the reference-equivalent spread. */
    Random,

    /** Picks the account with the largest available balance. */
    HighestBalance,

    /**
     * Picks a random account among the least checked-in accounts of the current day.
     *
     * The candidates are the accounts with the fewest successful check-ins today, capped to the
     * top tenth of the eligible accounts, rounded up.
     */
    LeastRecentlyCheckedIn;

    companion object {
        /**
         * Resolves a stored strategy name.
         *
         * An unknown name, including one from a version that no longer exists, resolves to the
         * default rather than failing, so an unreadable setting cannot stop the schedule.
         *
         * @param storedName The persisted name.
         * @return The strategy, never `null`.
         */
        fun fromStoredName(storedName: String?): AccountSelectionStrategy =
            entries.firstOrNull { strategy -> strategy.name == storedName } ?: Random
    }
}

/**
 * Selects the account that the next run should act on.
 *
 * Only accounts that are enabled and that can be authenticated are eligible, because an account
 * without a login identifier or without a password cannot complete the workflow. An empty result
 * therefore means that no account can be used, not that the selection failed.
 *
 * @param accounts Every account that the bot server reported for the user.
 * @param strategy The configured selection strategy.
 * @param randomSource Source of random numbers, injectable for tests.
 * @return The selected account, or `null` when no account is eligible.
 */
fun selectAccount(
    accounts: List<BotServerAccount>,
    strategy: AccountSelectionStrategy,
    randomSource: kotlin.random.Random = kotlin.random.Random.Default
): BotServerAccount? {
    val eligibleAccounts = accounts.filter { account ->
        account.isEnabled && account.loginIdentifier != null && account.password.isNotBlank()
    }

    if (eligibleAccounts.isEmpty()) {
        return null
    }

    return when (strategy) {
        AccountSelectionStrategy.Random ->
            eligibleAccounts[randomSource.nextInt(eligibleAccounts.size)]

        AccountSelectionStrategy.HighestBalance -> eligibleAccounts
            .maxBy { account -> account.balance }

        AccountSelectionStrategy.LeastRecentlyCheckedIn -> {
            val candidateCount = ceil(eligibleAccounts.size * LEAST_CHECKED_IN_CANDIDATE_FRACTION)
                .toInt()
                .coerceAtLeast(1)
            // Shuffling first breaks ties at the pool boundary at random instead of favouring the
            // order in which the server happened to list the accounts.
            val candidates = eligibleAccounts
                .shuffled(randomSource)
                .sortedBy { account -> account.successfulCheckInsToday }
                .take(candidateCount)

            candidates[randomSource.nextInt(candidates.size)]
        }
    }
}

/** The share of the eligible accounts that form the least-checked-in candidate pool. */
private const val LEAST_CHECKED_IN_CANDIDATE_FRACTION = 0.1