package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.session.SessionManager

/**
 * Verifies the session manager before it is initialised.
 *
 * The manager has no reset hook, so these tests only assert the pre-initialisation contract,
 * which is the same state a fresh process starts in.
 */
class SessionManagerTests {

    @Test
    fun `the store is absent before initialisation`() {
        assertNull(SessionManager.getStore())
    }

    @Test
    fun `clearing before initialisation is harmless`() {
        SessionManager.clear()

        assertNull(SessionManager.getStore())
    }
}
