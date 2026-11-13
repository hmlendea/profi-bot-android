package ro.nucilandia.profi.bot.scheduling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ro.nucilandia.profi.bot.settings.SettingsManager

/**
 * Restores the check-in schedule after a reboot or an application update.
 *
 * WorkManager persists its queue, but a reboot invalidates the scheduled delay in practice, so
 * the receiver re-registers the unique work when the scheduler is enabled.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action

        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != ACTION_QUICKBOOT_POWERON &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        CheckInScheduler.resume(context.applicationContext)
    }

    private companion object {
        const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}