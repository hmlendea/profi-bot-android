package ro.nucilandia.profi.bot.checkin

/**
 * The kind of refusal that the bot server reported when it denied a check-in.
 *
 * The distinction exists because the server's own reason tells the scheduler whether waiting for the
 * next interval can help. A cooldown clears on its own, while a refusal that is tied to the calendar
 * date or to the account's own limits does not, so retrying within the same day only repeats the
 * refusal.
 */
enum class EligibilityRefusal {
    /** No refusal was reported, or the refusal does not name a known reason. */
    None,

    /**
     * The account or the address has checked in too recently.
     *
     * The cooldown expires on its own, so the next interval is the correct retry point.
     */
    RecentCheckIn,

    /**
     * The account has reached a limit that does not clear within the same day.
     *
     * A daily attempt cap, a terminal account state, and an exhausted allowance are all rescheduled
     * to the next day rather than retried at the next interval.
     */
    DailyLimit,

    /**
     * The refusal is tied to the address that the public IP address resolves to.
     *
     * An address-level cap is treated as a daily limit, because the address does not change between
     * runs on the same connection.
     */
    AddressLimit
}

/**
 * Classifies the eligibility text that the bot server reported.
 *
 * The server returns `Allowed` when the check-in may proceed and otherwise a reason such as
 * `DisallowedDueToAccountRecentCheckIn`. The reason is matched loosely on the words it contains, so
 * an unexpected casing or an added suffix does not silently become a daily limit.
 *
 * @param eligibility The value of the `eligibility` field.
 * @return The classification of the refusal.
 */
fun classifyEligibility(eligibility: String): EligibilityRefusal {
    if (eligibility.equals("Allowed", ignoreCase = true)) {
        return EligibilityRefusal.None
    }

    val normalised = eligibility.lowercase()

    return when {
        RECENT_CHECK_IN_KEYWORDS.any { keyword -> normalised.contains(keyword) } ->
            EligibilityRefusal.RecentCheckIn

        ADDRESS_KEYWORDS.any { keyword -> normalised.contains(keyword) } ->
            EligibilityRefusal.AddressLimit

        DAILY_LIMIT_KEYWORDS.any { keyword -> normalised.contains(keyword) } ->
            EligibilityRefusal.DailyLimit

        else -> EligibilityRefusal.None
    }
}

/**
 * Whether a refusal is expected to clear within the same day.
 *
 * A refusal that is not recognised is treated as transient, because rescheduling it to the next day
 * would turn an unfamiliar response into a whole day without attempts.
 *
 * @param refusal The refusal classification.
 * @return `true` when the next attempt should wait for the next interval.
 */
fun isTransientRefusal(refusal: EligibilityRefusal): Boolean =
    refusal == EligibilityRefusal.None || refusal == EligibilityRefusal.RecentCheckIn

/** Keywords that identify a cooldown which clears on its own. */
private val RECENT_CHECK_IN_KEYWORDS = listOf("recentcheckin", "recent check-in", "cooldown")

/** Keywords that identify a refusal tied to the account's daily limits. */
private val DAILY_LIMIT_KEYWORDS = listOf("daily", "limit", "exceeded", "expired", "blocked")

/** Keywords that identify a refusal tied to the reporting address. */
private val ADDRESS_KEYWORDS = listOf("ipaddress", "ip address", "address")