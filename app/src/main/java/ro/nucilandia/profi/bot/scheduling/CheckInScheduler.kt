package ro.nucilandia.profi.bot.scheduling

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import ro.nucilandia.profi.bot.settings.AppSettings
import ro.nucilandia.profi.bot.settings.SettingsManager
import java.util.concurrent.TimeUnit

/**
 * Schedules the periodic check-in work.
 *
 * The interval plus a random jitter is applied to a unique one-time work request. A periodic
 * request cannot express the jitter, and re-enqueuing a one-time request after every run keeps
 * the delay random while preserving the "replace" semantics that avoid duplicate work.
 */
object CheckInScheduler {

    private const val UNIQUE_WORK_NAME = "profi_bot_check_in"

    /**
     * Delay before the first run after the schedule is armed.
     *
     * Enabling the scheduler must answer promptly, so the first run is not offset by a full
     * interval. A restart re-arms the schedule the same way, because the previous run time is
     * not persisted and assuming a full interval has elapsed is preferable to assuming that a
     * run should happen immediately.
     */
    private const val INITIAL_DELAY_MINUTES = 1L

    /**
     * (Re)schedules the periodic check-in work if the settings enable it, otherwise cancels it.
     *
     * @param context Any application context.
     */
    fun refresh(context: Context) {
        val settings = SettingsManager.getSettings()

        if (!settings.hasCredentials || !settings.schedulingEnabled) {
            cancel(context)

            return
        }

        scheduleNext(context, INITIAL_DELAY_MINUTES)
    }

    /**
     * Re-arms the schedule after the device restarts or the application is updated.
     *
     * WorkManager cannot be relied upon to keep an elapsed one-time delay across a restart, so
     * the schedule is registered again instead of being assumed to be intact.
     *
     * @param context Any application context.
     */
    fun resume(context: Context) {
        refresh(context)
    }

    /**
     * Schedules the next check-in after a randomised delay.
     *
     * @param context Any application context.
     * @param delayMinutes The delay in minutes before the next run.
     */
    fun scheduleNext(context: Context, delayMinutes: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request: OneTimeWorkRequest = OneTimeWorkRequestBuilder<CheckInWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * Schedules the next check-in using a freshly randomised delay.
     *
     * @param context Any application context.
     * @param settings The current settings.
     */
    fun scheduleNextRandomised(context: Context, settings: AppSettings) {
        val delayMinutes = CheckInSchedule.computeRandomDelayMinutes(settings).toLong()

        scheduleNext(context, delayMinutes)
    }

    /**
     * Schedules the first check-in of the next calendar day.
     *
     * This is used when the bot server refused the check-in for a reason that cannot clear before the
     * date changes, so that the remaining intervals of the day do not repeat a refusal that is known
     * in advance.
     *
     * @param context Any application context.
     * @param settings The current settings.
     */
    fun scheduleNextDay(context: Context, settings: AppSettings) {
        scheduleNext(context, CheckInSchedule.computeDelayUntilNextDayMinutes(settings))
    }

    /**
     * Cancels any pending check-in work.
     *
     * @param context Any application context.
     */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}