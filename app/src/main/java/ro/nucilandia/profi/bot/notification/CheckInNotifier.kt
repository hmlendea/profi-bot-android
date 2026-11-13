package ro.nucilandia.profi.bot.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ro.nucilandia.profi.bot.MainActivity
import ro.nucilandia.profi.bot.R
import ro.nucilandia.profi.bot.checkin.CheckInResult

/**
 * Publishes the result of a scheduled check-in.
 *
 * The notification channel is created on demand so that the first scheduled run can report its
 * outcome even when the user never opened the application while it was registered.
 */
object CheckInNotifier {

    private const val CHANNEL_IDENTIFIER = "check_in_status"
    private const val NOTIFICATION_IDENTIFIER = 1001
    private const val TAG = "CheckInNotifier"

    /**
     * Shows the result of a scheduled check-in.
     *
     * The notification is published only when the user has granted the notification permission
     * and enabled notifications, and a rejected permission never fails the workflow.
     *
     * @param context Any application context.
     * @param result The outcome of the run.
     */
    fun notify(context: Context, result: CheckInResult) {
        val applicationContext = context.applicationContext
        createChannel(applicationContext)

        val notificationManager = NotificationManagerCompat.from(applicationContext)

        if (!notificationManager.areNotificationsEnabled()) {
            return
        }

        if (!hasNotificationPermission(applicationContext)) {
            return
        }

        // The small icon is rendered from its alpha channel alone, so the launcher foreground would
        // produce an almost empty status-bar glyph. The monochrome layer is a flat shape and is the
        // correct source for it.
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_IDENTIFIER)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(applicationContext.getString(R.string.app_name))
            .setContentText(result.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(result.message))
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    applicationContext,
                    0,
                    Intent(applicationContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    },
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .build()

        try {
            notificationManager.notify(NOTIFICATION_IDENTIFIER, notification)
        } catch (exception: SecurityException) {
            // The permission can be revoked between the check above and the call.
            android.util.Log.w(TAG, "The check-in result could not be published.", exception)
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }

        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun createChannel(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return

        val existingChannel = notificationManager.getNotificationChannel(CHANNEL_IDENTIFIER)

        if (existingChannel != null) {
            return
        }

        val channel = NotificationChannel(
            CHANNEL_IDENTIFIER,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_description)
        }

        notificationManager.createNotificationChannel(channel)
    }
}