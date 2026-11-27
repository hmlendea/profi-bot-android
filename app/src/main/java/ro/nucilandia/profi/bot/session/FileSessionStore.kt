package ro.nucilandia.profi.bot.session

import com.google.gson.Gson
import java.io.File
import java.io.IOException

/**
 * [SessionStore] that keeps one JSON file per account inside a directory.
 *
 * The directory belongs to the private application storage, so the operating system keeps the
 * files inaccessible to other applications. A write is staged in a temporary file and then
 * renamed, so an interrupted write cannot leave a truncated session behind.
 *
 * Caching is best effort: an unreadable or unwritable directory is reported and the workflow
 * continues by authenticating again, because a session that cannot be cached must not stop a
 * check-in.
 */
class FileSessionStore(
    private val directory: File,
    private val gson: Gson = Gson()
) : SessionStore {

    override fun load(accountIdentifier: String): AccountSession? {
        val sessionFile = resolveSessionFile(accountIdentifier) ?: return null

        if (!sessionFile.isFile) {
            return null
        }

        val session = runCatching {
            gson.fromJson(sessionFile.readText(Charsets.UTF_8), AccountSession::class.java)
        }.getOrElse { throwable ->
            android.util.Log.w(TAG, "The cached session could not be read.", throwable)

            null
        } ?: return null

        if (session.accountIdentifier != accountIdentifier) {
            android.util.Log.w(TAG, "The cached session belongs to a different account.")

            return null
        }

        return session
    }

    override fun save(session: AccountSession) {
        val sessionFile = resolveSessionFile(session.accountIdentifier)

        if (sessionFile == null) {
            android.util.Log.w(TAG, "The session was not cached because its account identifier is not usable.")

            return
        }

        try {
            if (!directory.isDirectory && !directory.mkdirs()) {
                android.util.Log.w(TAG, "The session directory could not be created.")

                return
            }

            replaceFileWith(sessionFile, gson.toJson(session))
        } catch (exception: IOException) {
            android.util.Log.w(TAG, "The session could not be cached.", exception)
        }
    }

    override fun invalidate(accountIdentifier: String) {
        val sessionFile = resolveSessionFile(accountIdentifier) ?: return

        if (sessionFile.isFile && !sessionFile.delete()) {
            android.util.Log.w(TAG, "The cached session could not be removed.")
        }
    }

    override fun clear() {
        directory.listFiles()?.forEach { file -> file.delete() }
    }

    private fun replaceFileWith(sourceFile: File, content: String) {
        val temporaryFile = File(directory, "${sourceFile.name}$TEMPORARY_FILE_SUFFIX")

        temporaryFile.writeText(content, Charsets.UTF_8)

        if (!temporaryFile.renameTo(sourceFile)) {
            // Some file systems refuse to replace an existing file through a rename.
            temporaryFile.copyTo(sourceFile, overwrite = true)
            temporaryFile.delete()
        }
    }

    /**
     * Resolves the file of an account.
     *
     * Only letters, digits, hyphens, and underscores are accepted in the identifier, so an
     * unexpected identifier cannot address a file outside the session directory.
     *
     * @param accountIdentifier The bot server identifier of the account.
     * @return The session file, or `null` when the identifier is not usable as a file name.
     */
    private fun resolveSessionFile(accountIdentifier: String): File? {
        val isUsableIdentifier = accountIdentifier.isNotBlank() && accountIdentifier.all { character ->
            character.isLetterOrDigit() || character == '-' || character == '_'
        }

        if (!isUsableIdentifier) {
            return null
        }

        return File(directory, "$FILE_NAME_PREFIX$accountIdentifier$FILE_NAME_SUFFIX")
    }

    private companion object {
        const val FILE_NAME_PREFIX = "session."
        const val FILE_NAME_SUFFIX = ".json"
        const val TEMPORARY_FILE_SUFFIX = ".tmp"
        const val TAG = "FileSessionStore"
    }
}