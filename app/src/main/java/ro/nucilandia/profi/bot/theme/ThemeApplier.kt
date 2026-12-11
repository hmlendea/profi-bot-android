package ro.nucilandia.profi.bot.theme

import androidx.appcompat.app.AppCompatDelegate

/**
 * Applies the configured theme mode to every screen of the application.
 *
 * The night mode is set on the delegate so that it takes effect for the activities that are
 * created afterwards, and a screen that is currently visible is recreated by the delegate when
 * the value changes.
 */
object ThemeApplier {

    /**
     * Applies a theme mode to the whole application.
     *
     * @param themeMode The mode to apply.
     */
    fun apply(themeMode: ThemeMode) {
        AppCompatDelegate.setDefaultNightMode(themeMode.toNightMode())
    }

    private fun ThemeMode.toNightMode(): Int = when (this) {
        ThemeMode.System -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        ThemeMode.Light -> AppCompatDelegate.MODE_NIGHT_NO
        ThemeMode.Dark -> AppCompatDelegate.MODE_NIGHT_YES
    }
}
