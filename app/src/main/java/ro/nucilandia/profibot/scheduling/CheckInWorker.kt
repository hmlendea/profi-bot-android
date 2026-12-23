package ro.nucilandia.profibot.scheduling

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ro.nucilandia.profibot.R
import ro.nucilandia.profibot.botserver.BotServerClient
import ro.nucilandia.profibot.checkin.CheckInResult
import ro.nucilandia.profibot.checkin.CheckInWorkflow
import ro.nucilandia.profibot.logging.ActivityLogSeverity
import ro.nucilandia.profibot.logging.ActivityLogger
import ro.nucilandia.profibot.network.ActiveConnectionTypeResolver
import ro.nucilandia.profibot.network.CheckInNetworkPolicy
import ro.nucilandia.profibot.network.HttpTransport
import ro.nucilandia.profibot.network.PublicIpAddressResolver
import ro.nucilandia.profibot.notification.CheckInNotifier
import ro.nucilandia.profibot.settings.SettingsManager

/**
 * Executes a single scheduled check-in.
 *
 * The worker always reschedules the following run, whatever the outcome, so that a failed or
 * skipped attempt does not stop the schedule. It never retries immediately because the server
 * enforces per-account and per-address cooldowns.
 */
class CheckInWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val settings = SettingsManager.getSettings()

        if (!settings.hasCredentials || !settings.schedulingEnabled) {
            ActivityLogger.log("The scheduled check-in was skipped because the scheduler is disabled.")

            return Result.success()
        }

        val currentSettings = refreshServerSettings(settings)
        val blockedConnectionDescription = describeBlockedConnection(currentSettings.mobileDataOnly)

        if (blockedConnectionDescription != null) {
            ActivityLogger.log(
                applicationContext.getString(
                    R.string.check_in_restricted_to_mobile_data,
                    blockedConnectionDescription
                ),
                ActivityLogSeverity.Warning
            )

            rescheduleIfStillEnabled(deferToNextDay = false)

            return Result.success()
        }

        val transport = HttpTransport()
        val workflow = CheckInWorkflow(
            botServerClient = BotServerClient(transport),
            ipAddressResolver = PublicIpAddressResolver(transport),
            transport = transport
        )

        val result = try {
            workflow.run(currentSettings)
        } catch (exception: kotlinx.coroutines.CancellationException) {
            // Cancellation must propagate so that WorkManager can stop the worker cleanly.
            throw exception
        } catch (exception: Exception) {
            CheckInResult.failed(exception.message ?: exception.javaClass.simpleName)
        }

        publish(result)

        rescheduleIfStillEnabled(deferToNextDay = result.deferToNextDay)

        return Result.success()
    }

    /**
     * Records and reports the outcome of a run.
     *
     * @param result The outcome of the run.
     */
    private fun publish(result: CheckInResult) {
        SettingsManager.recordCheckInResult(
            summary = result.message,
            isSuccessful = result.isSuccessful,
            timestampMillis = System.currentTimeMillis()
        )

        ActivityLogger.log(
            result.message,
            if (result.isSuccessful) ActivityLogSeverity.Information else ActivityLogSeverity.Warning
        )

        CheckInNotifier.notify(applicationContext, result)
    }

    /**
     * Reschedules the next run while the scheduler is still enabled and the credentials remain.
     *
     * The scheduler may have been disabled or the credentials cleared while the run was in
     * flight, in which case the following run must not be registered. A run that the server
     * refused for a reason that cannot clear before the calendar date changes is deferred to the
     * next day instead of the next interval.
     *
     * @param deferToNextDay Whether the next attempt should wait for the next day.
     */
    private fun rescheduleIfStillEnabled(deferToNextDay: Boolean) {
        val currentSettings = SettingsManager.getSettings()

        if (!currentSettings.hasCredentials || !currentSettings.schedulingEnabled) {
            return
        }

        if (deferToNextDay) {
            CheckInScheduler.scheduleNextDay(applicationContext, currentSettings)

            return
        }

        CheckInScheduler.scheduleNextRandomised(applicationContext, currentSettings)
    }

    /**
     * Skips the run when the configured network restriction excludes the current connection.
     *
     * No check-in is recorded and no notification is published, because nothing was attempted and
     * an attempt interval produces far too many notifications to be useful. The schedule is
     * re-armed over the ordinary randomised delay instead, so the check-in resumes shortly after
     * the device returns to a permitted connection, while a device that stays on the refused
     * connection is not woken more often than the configured interval.
     *
     * @param mobileDataOnly Whether the check-ins are restricted to mobile data.
     * @return The description of the refused connection, or `null` when the run may proceed.
     */
    private suspend fun refreshServerSettings(settings: ro.nucilandia.profibot.settings.AppSettings): ro.nucilandia.profibot.settings.AppSettings {
        val transport = HttpTransport()

        return try {
            val response = BotServerClient(transport).getUserSettings(
                settings.serverBaseUrl,
                settings.apiKey,
                settings.username
            )
            settings.copy(
                intervalMinutes = response.intervalMinutes,
                jitterMinutes = response.jitterMinutes,
                mobileDataOnly = response.mobileDataOnly,
                accountSelectionStrategy = response.accountSelectionStrategy,
                language = response.localisation
            ).also(SettingsManager::saveSettings)
        } catch (exception: Exception) {
            ActivityLogger.log("The bot server settings could not be retrieved; using the last synced settings.")
            settings
        }
    }

    private fun describeBlockedConnection(mobileDataOnly: Boolean): String? {
        val connectionType = ActiveConnectionTypeResolver.resolve(applicationContext)

        if (CheckInNetworkPolicy.isPermitted(connectionType, mobileDataOnly)) {
            return null
        }

        return CheckInNetworkPolicy.connectionDescription(connectionType)
    }
}