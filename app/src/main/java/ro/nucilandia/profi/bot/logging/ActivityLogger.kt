package ro.nucilandia.profi.bot.logging

import com.google.gson.Gson
import ro.nucilandia.profi.bot.settings.SettingsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * An entry of the in-application activity log.
 *
 * @param timestampMillis Time of the event in milliseconds since the epoch.
 * @param message The event description.
 * @param severity The severity of the event.
 */
data class ActivityLogEntry(
    val timestampMillis: Long = System.currentTimeMillis(),
    val message: String = "",
    val severity: ActivityLogSeverity = ActivityLogSeverity.Information
) {
    /** The event time formatted for display. */
    val formattedTimestamp: String
        get() = DISPLAY_FORMAT.format(Date(timestampMillis))

    private companion object {
        val DISPLAY_FORMAT: SimpleDateFormat
            get() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    }
}

/**
 * Severity of an activity log entry.
 */
enum class ActivityLogSeverity {
    Information,
    Warning,
    Error
}

/**
 * Bounded activity log kept in the private preferences of the application.
 *
 * The log exists so that a user can understand what the background scheduler did while the
 * application was not in the foreground. Messages never include credentials, tokens, or account
 * passwords.
 */
object ActivityLogger {

    private const val LOG_KEY = "activity_log"
    private const val MAXIMUM_ENTRIES = 100

    private val gson = Gson()

    /**
     * Records a message.
     *
     * @param message The message to record. It must not contain sensitive values.
     * @param severity The severity of the event.
     */
    fun log(message: String, severity: ActivityLogSeverity = ActivityLogSeverity.Information) {
        android.util.Log.println(severity.toPriority(), TAG, message)

        val entries = readEntries().toMutableList()
        entries.add(ActivityLogEntry(message = message, severity = severity))

        val boundedEntries = entries.takeLast(MAXIMUM_ENTRIES)

        writeEntries(boundedEntries)
    }

    /**
     * Reads the recorded entries, newest first.
     *
     * @return The recorded entries.
     */
    fun getEntries(): List<ActivityLogEntry> = readEntries().reversed()

    /** Removes every recorded entry. */
    fun clear() {
        writeEntries(emptyList())
    }

    private fun readEntries(): List<ActivityLogEntry> {
        val json = SettingsManager.readRawValue(LOG_KEY) ?: return emptyList()

        return try {
            gson.fromJson(json, Array<ActivityLogEntry>::class.java)?.toList() ?: emptyList()
        } catch (exception: RuntimeException) {
            android.util.Log.w(TAG, "The stored activity log could not be parsed.", exception)

            emptyList()
        }
    }

    private fun writeEntries(entries: List<ActivityLogEntry>) {
        SettingsManager.writeRawValue(LOG_KEY, gson.toJson(entries))
    }

    private fun ActivityLogSeverity.toPriority(): Int = when (this) {
        ActivityLogSeverity.Information -> android.util.Log.INFO
        ActivityLogSeverity.Warning -> android.util.Log.WARN
        ActivityLogSeverity.Error -> android.util.Log.ERROR
    }

    private const val TAG = "ActivityLogger"
}