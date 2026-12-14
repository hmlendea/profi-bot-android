package ro.nucilandia.profi.bot

import com.google.gson.Gson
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
 * Verifies the on-disk session cache beyond the basic store and load behaviour.
 */
class FileSessionStoreEdgeCaseTests {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `a saved session keeps the expiry time`() {
        val store = createStore()
        val expiry = System.currentTimeMillis() + 600_000L

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN, expiresAtMillis = expiry))

        assertEquals(expiry, store.load(ACCOUNT_IDENTIFIER)?.expiresAtMillis)
    }

    @Test
    fun `the stored file is one JSON document per account`() {
        val store = createStore()

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(OTHER_ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        val fileNames = directory().listFiles().orEmpty().map { file -> file.name }.sorted()

        assertEquals(
            listOf("session.$ACCOUNT_IDENTIFIER.json", "session.$OTHER_ACCOUNT_IDENTIFIER.json"),
            fileNames
        )
    }

    @Test
    fun `no temporary file is left behind after saving`() {
        val store = createStore()

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))

        assertFalse(directory().listFiles().orEmpty().any { file -> file.name.endsWith(".tmp") })
    }

    @Test
    fun `saving replaces the contents without leaving a stale temporary file`() {
        val store = createStore()

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        assertEquals(1, directory().listFiles().orEmpty().size)
        assertEquals(OTHER_ACCESS_TOKEN, store.load(ACCOUNT_IDENTIFIER)?.accessToken)
    }

    @Test
    fun `an identifier with a path separator is rejected`() {
        val store = createStore()

        store.save(AccountSession("a/b", ACCESS_TOKEN))

        assertNull(store.load("a/b"))
        assertTrue(directory().listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `an identifier with a colon is rejected`() {
        val store = createStore()

        store.save(AccountSession("a:b", ACCESS_TOKEN))

        assertNull(store.load("a:b"))
    }

    @Test
    fun `a blank identifier is rejected`() {
        val store = createStore()

        store.save(AccountSession("", ACCESS_TOKEN))
        store.invalidate("")

        assertNull(store.load(""))
    }

    @Test
    fun `an identifier with a dot is rejected`() {
        val store = createStore()

        store.save(AccountSession("..", ACCESS_TOKEN))

        assertNull(store.load(".."))
    }

    @Test
    fun `a hyphenated and underscored identifier is accepted`() {
        val store = createStore()

        store.save(AccountSession("acc-1_2", ACCESS_TOKEN))

        assertEquals(ACCESS_TOKEN, store.load("acc-1_2")?.accessToken)
    }

    @Test
    fun `an identifier of only digits is accepted`() {
        val store = createStore()

        store.save(AccountSession("10683819", ACCESS_TOKEN))

        assertEquals(ACCESS_TOKEN, store.load("10683819")?.accessToken)
    }

    @Test
    fun `invalidating a missing account is harmless`() {
        val store = createStore()

        store.invalidate(UNRELATED_ACCOUNT_IDENTIFIER)

        assertNull(store.load(UNRELATED_ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `clearing an empty directory is harmless`() {
        val store = createStore()

        store.clear()

        assertTrue(directory().listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `an empty JSON document loads as an unusable session`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        directory().listFiles().orEmpty().forEach { file -> file.writeText("{}") }

        // An empty document has no account identifier, so it does not belong to the account
        // that named the file and is not returned.
        assertNull(store.load(ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `a session with a mismatched account is not returned`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        directory().listFiles().orEmpty().forEach { file ->
            file.writeText(Gson().toJson(AccountSession(OTHER_ACCOUNT_IDENTIFIER, ACCESS_TOKEN)))
        }

        assertNull(store.load(ACCOUNT_IDENTIFIER))
    }

    @Test
    fun `an unreadable file for one account does not affect another`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(OTHER_ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        directory().resolve("session.$ACCOUNT_IDENTIFIER.json").writeText("{ broken")

        assertNull(store.load(ACCOUNT_IDENTIFIER))
        assertEquals(OTHER_ACCESS_TOKEN, store.load(OTHER_ACCOUNT_IDENTIFIER)?.accessToken)
    }

    @Test
    fun `clearing removes every account file`() {
        val store = createStore()
        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))
        store.save(AccountSession(OTHER_ACCOUNT_IDENTIFIER, OTHER_ACCESS_TOKEN))

        store.clear()

        assertTrue(directory().listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `a directory that does not yet exist is created on save`() {
        val missingDirectory = temporaryFolder.root.resolve("missing-sessions")
        val store = FileSessionStore(missingDirectory, Gson())

        store.save(AccountSession(ACCOUNT_IDENTIFIER, ACCESS_TOKEN))

        assertTrue(missingDirectory.isDirectory)
        assertEquals(ACCESS_TOKEN, store.load(ACCOUNT_IDENTIFIER)?.accessToken)
    }

    private fun createStore(): FileSessionStore =
        temporaryFolder.root.resolve(DIRECTORY_NAME).apply { mkdirs() }
            .let { directory -> FileSessionStore(directory, Gson()) }

    private fun directory(): java.io.File = temporaryFolder.root.resolve(DIRECTORY_NAME)

    private companion object {
        const val DIRECTORY_NAME = "sessions"
        const val ACCOUNT_IDENTIFIER = "10683819"
        const val OTHER_ACCOUNT_IDENTIFIER = "10734420"
        const val UNRELATED_ACCOUNT_IDENTIFIER = "10858143"
        const val ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.first.signature"
        const val OTHER_ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.second.signature"
    }
}
