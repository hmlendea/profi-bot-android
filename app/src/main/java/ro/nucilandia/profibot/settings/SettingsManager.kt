package ro.nucilandia.profibot.settings

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import ro.nucilandia.profibot.checkin.AccountSelectionStrategy
import ro.nucilandia.profibot.theme.ThemeMode

/**
 * Settings persisted in the private shared preferences of the application.
 *
 * Passwords, API keys, and other credentials are kept in this file and are therefore excluded
 * from Android backup and device transfer, which the manifest declares.
 *
 * The default interval is ten minutes with a maximum random offset of three minutes, so a
 * scheduled check-in falls between seven and thirteen minutes after the previous one. Note that
 * the bot server also caps how many check-ins an account may perform per calendar day, which the
 * default server configuration sets to five; the eligible attempts therefore stop for the rest
 * of the day once that cap is reached, however short the interval is.
 */
data class AppSettings(
    var serverBaseUrl: String = "",
    var username: String = "",
    var password: String = "",
    var apiKey: String = "",
    var intervalMinutes: Int = DEFAULT_INTERVAL_MINUTES,
    var jitterMinutes: Int = DEFAULT_JITTER_MINUTES,
    var schedulingEnabled: Boolean = false,
    var mobileDataOnly: Boolean = false,
    var accountSelectionStrategy: String = AccountSelectionStrategy.Random.name,
    var language: String = DEFAULT_LANGUAGE,
    var themeMode: String = ThemeMode.System.name,
    var lastCheckInTimestamp: Long = 0L,
    var lastCheckInSummary: String = "",
    var lastCheckInWasSuccessful: Boolean = false
) {
    /** Whether the credentials required to reach the bot server are present. */
    val hasCredentials: Boolean
        get() = serverBaseUrl.isNotBlank() && username.isNotBlank() &&
            password.isNotBlank() && apiKey.isNotBlank()

    /** The strategy used to choose the account of each run. */
    val resolvedAccountSelectionStrategy: AccountSelectionStrategy
        get() = AccountSelectionStrategy.fromStoredName(accountSelectionStrategy)

    /** The presentation that the application uses, independent of the system-wide setting. */
    val resolvedThemeMode: ThemeMode
        get() = ThemeMode.fromStoredName(themeMode)

    /** The smallest interval, in minutes, between two scheduled check-ins. */
    val minimumIntervalMinutes: Int
        get() = (intervalMinutes - jitterMinutes).coerceAtLeast(MINIMUM_ALLOWED_INTERVAL_MINUTES)

    /** The largest interval, in minutes, between two scheduled check-ins. */
    val maximumIntervalMinutes: Int
        get() = (intervalMinutes + jitterMinutes).coerceAtMost(MAXIMUM_ALLOWED_INTERVAL_MINUTES)

    /**
     * Formats the completion time of the most recent check-in.
     *
     * @return The formatted time, or an empty string when no check-in has been recorded.
     */
    fun formatLastCheckInTimestamp(): String {
        if (lastCheckInTimestamp <= 0L) {
            return ""
        }

        return DISPLAY_TIMESTAMP_FORMAT.format(java.util.Date(lastCheckInTimestamp))
    }

    companion object {
        const val DEFAULT_INTERVAL_MINUTES = 10
        const val DEFAULT_JITTER_MINUTES = 3
        const val DEFAULT_LANGUAGE = "ro"
        const val MINIMUM_ALLOWED_INTERVAL_MINUTES = 5
        const val MAXIMUM_ALLOWED_INTERVAL_MINUTES = 1440
        const val MAXIMUM_ALLOWED_JITTER_MINUTES = 720

        private const val DISPLAY_TIMESTAMP_PATTERN = "yyyy-MM-dd HH:mm:ss"

        private val DISPLAY_TIMESTAMP_FORMAT: java.text.SimpleDateFormat
            get() = java.text.SimpleDateFormat(
                DISPLAY_TIMESTAMP_PATTERN,
                java.util.Locale.getDefault()
            )
    }
}

/**
 * Reads and writes the application settings.
 *
 * The settings manager is initialised once by the application object before any other component
 * reads them.
 */
object SettingsManager {

    private const val PREFERENCES_NAME = "ProfiBotPrefs"
    private const val SETTINGS_KEY = "settings"

    private var sharedPreferences: SharedPreferences? = null
    private val gson = Gson()

    /**
     * Initialises the manager.
     *
     * @param context Any application context.
     */
    fun init(context: Context) {
        sharedPreferences = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Reads the persisted settings.
     *
     * @return The stored settings, or defaults when nothing has been saved, when the stored value
     * cannot be parsed, or when the manager has not been initialised.
     */
    fun getSettings(): AppSettings {
        val json = sharedPreferences?.getString(SETTINGS_KEY, null) ?: return AppSettings()

        return try {
            gson.fromJson(json, AppSettings::class.java) ?: AppSettings()
        } catch (exception: RuntimeException) {
            android.util.Log.w(TAG, "The stored settings could not be parsed.", exception)

            AppSettings()
        }
    }

    /**
     * Persists the settings.
     *
     * @param settings The settings to store.
     */
    fun saveSettings(settings: AppSettings) {
        sharedPreferences?.edit()?.putString(SETTINGS_KEY, gson.toJson(settings))?.apply()
    }

    /** Removes every persisted setting, which signs the user out. */
    fun clearSettings() {
        sharedPreferences?.edit()?.clear()?.apply()
    }

    /**
     * Updates the recorded outcome of the most recent check-in.
     *
     * @param summary Human-readable summary of the attempt.
     * @param isSuccessful Whether the check-in succeeded.
     * @param timestampMillis The completion time in milliseconds since the epoch.
     */
    fun recordCheckInResult(summary: String, isSuccessful: Boolean, timestampMillis: Long) {
        val settings = getSettings()
        settings.lastCheckInSummary = summary
        settings.lastCheckInWasSuccessful = isSuccessful
        settings.lastCheckInTimestamp = timestampMillis

        saveSettings(settings)
    }

    /**
     * Reads a raw preference value.
     *
     * @param key The preference key.
     * @return The stored value, or `null` when it is absent or the manager is uninitialised.
     */
    fun readRawValue(key: String): String? = sharedPreferences?.getString(key, null)

    /**
     * Writes a raw preference value.
     *
     * @param key The preference key.
     * @param value The value to store.
     */
    fun writeRawValue(key: String, value: String) {
        sharedPreferences?.edit()?.putString(key, value)?.apply()
    }

    private const val TAG = "SettingsManager"
}