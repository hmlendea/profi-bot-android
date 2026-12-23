package ro.nucilandia.profibot

import android.app.Application
import ro.nucilandia.profibot.scheduling.CheckInScheduler
import ro.nucilandia.profibot.session.SessionManager
import ro.nucilandia.profibot.settings.SettingsManager
import ro.nucilandia.profibot.theme.ThemeApplier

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
        ThemeApplier.apply(SettingsManager.getSettings().resolvedThemeMode)
        ThemeApplier.applyLanguage(SettingsManager.getSettings().language)
        CheckInScheduler.refresh(this)
    }
}