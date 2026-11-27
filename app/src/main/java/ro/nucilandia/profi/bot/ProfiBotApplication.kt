package ro.nucilandia.profi.bot

import android.app.Application
import ro.nucilandia.profi.bot.scheduling.CheckInScheduler
import ro.nucilandia.profi.bot.session.SessionManager
import ro.nucilandia.profi.bot.settings.SettingsManager

/**
 * Application entry point.
 *
 * It initialises the settings store before any component reads it and re-registers the check-in
 * schedule so that an update or a process restart keeps the scheduler alive.
 */
class ProfiBotApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        SettingsManager.init(this)
        SessionManager.init(this)
        CheckInScheduler.refresh(this)
    }
}