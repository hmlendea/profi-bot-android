package ro.nucilandia.profi.bot.session

import android.content.Context
import java.io.File

/**
 * Provides the session store used by the application.
 *
 * The manager is initialised once by the application object before any other component reads it,
 * in the same way as the settings store.
 */
object SessionManager {

    private const val DIRECTORY_NAME = "sessions"

    private var store: SessionStore? = null

    /**
     * Initialises the manager.
     *
     * @param context Any application context.
     */
    fun init(context: Context) {
        store = FileSessionStore(File(context.applicationContext.filesDir, DIRECTORY_NAME))
    }

    /**
     * Retrieves the session store.
     *
     * @return The store, or `null` when the manager has not been initialised.
     */
    fun getStore(): SessionStore? = store

    /** Removes every stored session, which is what signing out does. */
    fun clear() {
        store?.clear()
    }
}