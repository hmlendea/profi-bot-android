package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.session.AccountSession

/**
 * Verifies the cached-session usability rules at every boundary of the expiry margin.
 */
class AccountSessionEdgeCaseTests {

    @Test
    fun `a session expiring exactly at the margin boundary is expired`() {
        val expiryMillis = 1_000_000L
        val session = AccountSession("acc", "token", expiresAtMillis = expiryMillis)

        // The margin is one minute, so the boundary itself is already unusable.
        assertTrue(session.isExpired(nowMillis = expiryMillis - 60_000L))
    }

    @Test
    fun `a session one millisecond past the margin boundary is usable`() {
        val expiryMillis = 1_000_000L
        val session = AccountSession("acc", "token", expiresAtMillis = expiryMillis)

        assertFalse(session.isExpired(nowMillis = expiryMillis - 60_001L))
        assertTrue(session.isUsableAt(nowMillis = expiryMillis - 60_001L))
    }

    @Test
    fun `a session at its expiry instant is expired`() {
        val session = AccountSession("acc", "token", expiresAtMillis = 5_000L)

        assertTrue(session.isExpired(nowMillis = 5_000L))
    }

    @Test
    fun `a session after its expiry is expired`() {
        val session = AccountSession("acc", "token", expiresAtMillis = 5_000L)

        assertTrue(session.isExpired(nowMillis = 5_001L))
    }

    @Test
    fun `a session without an expiry never expires`() {
        val session = AccountSession("acc", "token", expiresAtMillis = 0L)

        assertFalse(session.isExpired(nowMillis = Long.MAX_VALUE))
        assertFalse(session.isExpired(nowMillis = 0L))
    }

    @Test
    fun `a session with a negative expiry never expires`() {
        val session = AccountSession("acc", "token", expiresAtMillis = -1L)

        assertFalse(session.isExpired(nowMillis = Long.MAX_VALUE))
    }

    @Test
    fun `a blank token makes even a far-future session unusable`() {
        val futureExpiry = System.currentTimeMillis() + 86_400_000L

        assertFalse(AccountSession("acc", "", expiresAtMillis = futureExpiry).isUsable)
        assertFalse(AccountSession("acc", "   ", expiresAtMillis = futureExpiry).isUsable)
    }

    @Test
    fun `a token with surrounding whitespace is still usable`() {
        val session = AccountSession("acc", " token ", expiresAtMillis = 0L)

        assertTrue(session.isUsable)
    }

    @Test
    fun `a default session is unusable`() {
        assertFalse(AccountSession().isUsable)
    }

    @Test
    fun `a soon-expiring session is unusable even though it has not elapsed`() {
        val session = AccountSession(
            "acc",
            "token",
            expiresAtMillis = System.currentTimeMillis() + 30_000L
        )

        assertFalse(session.isUsable)
    }

    @Test
    fun `a distant session is usable`() {
        val session = AccountSession(
            "acc",
            "token",
            expiresAtMillis = System.currentTimeMillis() + 600_000L
        )

        assertTrue(session.isUsable)
    }

    @Test
    fun `equality reflects every field`() {
        val first = AccountSession("acc", "token", expiresAtMillis = 1L)
        val same = AccountSession("acc", "token", expiresAtMillis = 1L)
        val differentToken = AccountSession("acc", "other", expiresAtMillis = 1L)
        val differentAccount = AccountSession("other", "token", expiresAtMillis = 1L)

        assertEquals(first, same)
        assertEquals(first.hashCode(), same.hashCode())
        assertFalse(first == differentToken)
        assertFalse(first == differentAccount)
    }

    @Test
    fun `a session copy keeps the usability rules`() {
        val original = AccountSession("acc", "token", expiresAtMillis = 0L)

        assertTrue(original.copy().isUsable)
        assertFalse(original.copy(accessToken = "").isUsable)
    }

    private fun AccountSession.isUsableAt(nowMillis: Long): Boolean =
        accessToken.isNotBlank() && !isExpired(nowMillis)
}
