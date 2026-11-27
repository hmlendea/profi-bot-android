package ro.nucilandia.profi.bot.session

/**
 * Stores one authentication session per account.
 *
 * A workflow selects a different account for each run, so the sessions are kept per account
 * rather than in a single slot.
 */
interface SessionStore {

    /**
     * Reads the session of an account.
     *
     * @param accountIdentifier The bot server identifier of the account.
     * @return The stored session, or `null` when none is stored or it cannot be read.
     */
    fun load(accountIdentifier: String): AccountSession?

    /**
     * Stores the session of an account, replacing any previous session of that account.
     *
     * @param session The session to store.
     */
    fun save(session: AccountSession)

    /**
     * Removes the session of an account.
     *
     * @param accountIdentifier The bot server identifier of the account.
     */
    fun invalidate(accountIdentifier: String)

    /** Removes every stored session. */
    fun clear()
}