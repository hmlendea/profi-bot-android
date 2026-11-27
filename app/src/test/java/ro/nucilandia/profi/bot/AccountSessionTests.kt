package ro.nucilandia.profi.bot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.session.AccountSession

/**
 * Verifies the usability rules of a cached account session.
 */
class AccountSessionTests {

    @Test
    fun `a session without an expiry is usable`() {
        val session = AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN, expiresAtMillis = 0L)

        assertTrue(session.isUsable)
        assertFalse(session.isExpired())
    }

    @Test
    fun `a session without a token is not usable`() {
        assertFalse(AccountSession(ACCOUNT_IDENTIFIER, "", expiresAtMillis = 0L).isUsable)
        assertFalse(AccountSession(ACCOUNT_IDENTIFIER, " ", expiresAtMillis = 0L).isUsable)
    }

    @Test
    fun `a session that has not expired is usable`() {
        val currentTimeMillis = System.currentTimeMillis()
        val session = AccountSession(
            ACCOUNT_IDENTIFIER,
            ACCESS_TOKEN,
            expiresAtMillis = currentTimeMillis + 120_000L
        )

        assertTrue(session.isUsable)
        assertFalse(session.isExpired(nowMillis = currentTimeMillis))
    }

    @Test
    fun `an elapsed session is not usable`() {
        val session = AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN, expiresAtMillis = 2_000L)

        assertTrue(session.isExpired(nowMillis = 2_000L))
    }

    @Test
    fun `a session inside the expiry margin is not usable`() {
        val session = AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN, expiresAtMillis = 2_000L)

        // The margin is one minute, so a session that expires within it is already discarded.
        assertTrue(session.isExpired(nowMillis = 2_000L - 30_000L))
    }

    private companion object {
        const val ACCOUNT_IDENTIFIER = "10683819"
        const val ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.payload.signature"
    }
}