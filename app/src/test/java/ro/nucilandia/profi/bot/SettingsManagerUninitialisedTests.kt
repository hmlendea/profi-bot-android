package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.settings.SettingsManager

/**
 * Verifies the settings manager before it is initialised.
 *
 * The manager has no reset hook, so these tests only assert the pre-initialisation contract,
 * which is the state a fresh process starts in and the state every fallback path relies on.
 */
class SettingsManagerUninitialisedTests {

    @Test
    fun `the settings fall back to defaults before initialisation`() {
        assertFalse(SettingsManager.getSettings().hasCredentials)
        assertEquals(10, SettingsManager.getSettings().intervalMinutes)
    }

    @Test
    fun `a raw value is absent before initialisation`() {
        assertEquals(null, SettingsManager.readRawValue("anything"))
    }

    @Test
    fun `saving before initialisation is a harmless no-op`() {
        SettingsManager.saveSettings(
            ro.nucilandia.profi.bot.settings.AppSettings(serverBaseUrl = "https://profi.example.com")
        )

        assertFalse(SettingsManager.getSettings().hasCredentials)
    }

    @Test
    fun `recording a result before initialisation is a harmless no-op`() {
        SettingsManager.recordCheckInResult("summary", isSuccessful = true, timestampMillis = 123L)

        assertEquals("", SettingsManager.getSettings().lastCheckInSummary)
    }

    @Test
    fun `clearing before initialisation is a harmless no-op`() {
        SettingsManager.clearSettings()

        assertFalse(SettingsManager.getSettings().hasCredentials)
    }

    @Test
    fun `writing a raw value before initialisation is a harmless no-op`() {
        SettingsManager.writeRawValue("key", "value")

        assertEquals(null, SettingsManager.readRawValue("key"))
    }
}
