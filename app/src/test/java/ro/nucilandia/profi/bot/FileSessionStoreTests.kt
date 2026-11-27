package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.nucilandia.profi.bot.session.AccountSession
import ro.nucilandia.profi.bot.session.FileSessionStore

/**
 * Verifies the on-disk session cache.
 *
 * The cache must survive a process restart, must keep the accounts apart, and must never let an
 * unexpected account identifier address a file outside its directory.
 */
class FileSessionStoreTests {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `a stored session is read back`() {
        val store = createStore()

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))

        assertEquals(ACCESS_TOKEN, store.load(ACCOUNT_IDENTIFIER)?.accessToken)
        assertEquals(ACCOUNT_IDENTIFIER, store.load(ACCOUNT_IDENTIFIER)?.accountIdentifier)
    }

    @Test
    fun `the session survives a new store instance`() {
        createStore().save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))

        assertEquals(ACCESS_TOKEN, createStore().load(ACCOUNT_IDENTIFIER)?.accessToken)
    }

    @Test
    fun `each account keeps its own session`() {
        val store = createStore()

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(OTHER_ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        assertEquals(ACCESS_TOKEN, store.load(ACCOUNT_IDENTIFIER)?.accessToken)
        assertEquals(OTHER_ACCESS_TOKEN, store.load(OTHER_ACCOUNT_IDENTIFIER)?.accessToken)
        assertNull(store.load(UNRELATED_ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `a saved session replaces the previous session of the account`() {
        val store = createStore()

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        assertEquals(OTHER_ACCESS_TOKEN, store.load(ACCOUNT_IDENTIFIER)?.accessToken)
    }

    @Test
    fun `invalidating removes only the requested account`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(OTHER_ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        store.invalidate(ACCOUNT_IDENTIFIER)

        assertNull(store.load(ACCOUNT_IDENTIFIER))
        assertEquals(OTHER_ACCESS_TOKEN, store.load(OTHER_ACCOUNT_IDENTIFIER)?.accessToken)
    }

    @Test
    fun `clearing removes every account`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(OTHER_ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        store.clear()

        assertNull(store.load(ACCOUNT_IDENTIFIER))
        assertNull(store.load(OTHER_ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `a missing session loads as absent`() {
        assertNull(createStore().load(UNRELATED_ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `an identifier that could address another directory is neither stored nor read`() {
        val store = createStore()

        store.save(AccountSession(UNSAFE_IDENTIFIER, ACCESS_TOKEN))
        store.invalidate(UNSAFE_IDENTIFIER)

        assertNull(store.load(UNSAFE_IDENTIFIER))
        assertFalse(directory().listFiles().orEmpty().any { file -> file.name.contains("..") })
    }

    @Test
    fun `an unreadable cached file loads as absent`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        directory().listFiles().orEmpty().forEach { file -> file.writeText("{ not json") }

        assertNull(store.load(ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `a file of another account is not returned`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))

        val firstFile = directory().listFiles().orEmpty().first()
        assertTrue(firstFile.renameTo(java.io.File(directory(), "session.$OTHER_ACCOUNT_IDENTIFIER.json")))

        assertNull(store.load(OTHER_ACCOUNT_IDENTIFIER))
        assertNull(store.load(ACCOUNT_IDENTIFIER))
    }

    private fun createStore(): FileSessionStore =
        FileSessionStore(directory(), com.google.gson.Gson())

    private fun directory(): java.io.File = temporaryFolder.root.resolve(DIRECTORY_NAME).apply { mkdirs() }

    private companion object {
        const val DIRECTORY_NAME = "sessions"
        const val ACCOUNT_IDENTIFIER = "10683819"
        const val OTHER_ACCOUNT_IDENTIFIER = "10734420"
        const val UNRELATED_ACCOUNT_IDENTIFIER = "10858143"
        const val UNSAFE_IDENTIFIER = "../../escape"
        const val ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.first.signature"
        const val OTHER_ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.second.signature"
    }
}