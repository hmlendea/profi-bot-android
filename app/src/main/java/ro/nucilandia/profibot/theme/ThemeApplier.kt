package ro.nucilandia.profibot.theme

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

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

    /** Applies the language stored for the user. */
    fun applyLanguage(language: String) {
        val locale = language.takeIf { it == "ro" || it == "en" } ?: "ro"
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(locale))
    }

    private fun ThemeMode.toNightMode(): Int = when (this) {
        ThemeMode.System -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        ThemeMode.Light -> AppCompatDelegate.MODE_NIGHT_NO
        ThemeMode.Dark -> AppCompatDelegate.MODE_NIGHT_YES
    }
}
