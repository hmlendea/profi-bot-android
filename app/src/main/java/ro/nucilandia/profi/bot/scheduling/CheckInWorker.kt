package ro.nucilandia.profi.bot.scheduling

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.checkin.CheckInResult
import ro.nucilandia.profi.bot.checkin.CheckInWorkflow
import ro.nucilandia.profi.bot.logging.ActivityLogSeverity
import ro.nucilandia.profi.bot.logging.ActivityLogger
import ro.nucilandia.profi.bot.network.HttpTransport
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.notification.CheckInNotifier
import ro.nucilandia.profi.bot.settings.SettingsManager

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

        val transport = HttpTransport()
        val workflow = CheckInWorkflow(
            botServerClient = BotServerClient(transport),
            ipAddressResolver = PublicIpAddressResolver(transport),
            transport = transport
        )

        val result = try {
            workflow.run(settings)
        } catch (exception: kotlinx.coroutines.CancellationException) {
            // Cancellation must propagate so that WorkManager can stop the worker cleanly.
            throw exception
        } catch (exception: Exception) {
            CheckInResult.failed(exception.message ?: exception.javaClass.simpleName)
        }

        publish(result)

        // The scheduler may have been disabled or the credentials cleared while the run was in
        // flight, in which case the following run must not be registered.
        val currentSettings = SettingsManager.getSettings()

        if (currentSettings.hasCredentials && currentSettings.schedulingEnabled) {
            if (result.deferToNextDay) {
                CheckInScheduler.scheduleNextDay(applicationContext, currentSettings)
            } else {
                CheckInScheduler.scheduleNextRandomised(applicationContext, currentSettings)
            }
        }

        return Result.success()
    }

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
}