package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.nucilandia.profi.bot.settings.AppSettings
import ro.nucilandia.profi.bot.theme.ThemeMode

/**
 * Verifies how the configured presentation is resolved.
 *
 * A stored theme mode must survive a restart, and an unknown or absent value must fall back to
 * following the system rather than failing, so that an unreadable setting does not stop the
 * application from starting.
 */
class ThemeModeTests {

    @Test
    fun `an unknown stored theme mode falls back to the system`() {
        assertEquals(ThemeMode.System, ThemeMode.fromStoredName("SomethingRemoved"))
        assertEquals(ThemeMode.System, ThemeMode.fromStoredName(null))
    }

    @Test
    fun `a stored theme mode name is resolved`() {
        assertEquals(ThemeMode.Light, ThemeMode.fromStoredName("Light"))
        assertEquals(ThemeMode.Dark, ThemeMode.fromStoredName("Dark"))
    }

    @Test
    fun `the default theme mode follows the system`() {
        assertEquals(ThemeMode.System, AppSettings().resolvedThemeMode)
    }

    @Test
    fun `a pinned theme mode is retained`() {
        assertEquals(ThemeMode.Dark, AppSettings(themeMode = "Dark").resolvedThemeMode)
        assertEquals(ThemeMode.Light, AppSettings(themeMode = "Light").resolvedThemeMode)
    }
}
