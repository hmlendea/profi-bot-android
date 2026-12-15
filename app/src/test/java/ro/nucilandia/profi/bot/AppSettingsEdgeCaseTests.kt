package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.logging.ActivityLogSeverity
import ro.nucilandia.profi.bot.settings.AppSettings
import ro.nucilandia.profi.bot.theme.ThemeMode

/**
 * Verifies the settings-derived rules and the presentation resolution.
 */
class AppSettingsEdgeCaseTests {

    @Test
    fun `a complete set of credentials is required`() {
        val complete = AppSettings(
            serverBaseUrl = "https://profi.example.com",
            username = "Angetenar",
            password = "DummyPassword-42",
            apiKey = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        )

        assertTrue(complete.hasCredentials)

        assertFalse(complete.copy(serverBaseUrl = "").hasCredentials)
        assertFalse(complete.copy(username = "").hasCredentials)
        assertFalse(complete.copy(password = "").hasCredentials)
        assertFalse(complete.copy(apiKey = "").hasCredentials)
    }

    @Test
    fun `whitespace-only credentials are not accepted`() {
        val blank = AppSettings(
            serverBaseUrl = " ",
            username = " ",
            password = " ",
            apiKey = " "
        )

        assertFalse(blank.hasCredentials)
    }

    @Test
    fun `the default settings use the documented intervals`() {
        val settings = AppSettings()

        assertEquals(10, settings.intervalMinutes)
        assertEquals(3, settings.jitterMinutes)
        assertEquals(7, settings.minimumIntervalMinutes)
        assertEquals(13, settings.maximumIntervalMinutes)
    }

    @Test
    fun `the default settings follow the system theme and the random strategy`() {
        val settings = AppSettings()

        assertEquals(ThemeMode.System, settings.resolvedThemeMode)
        assertEquals(
            ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy.Random,
            settings.resolvedAccountSelectionStrategy
        )
    }

    @Test
    fun `the default settings do not schedule and are not restricted`() {
        val settings = AppSettings()

        assertFalse(settings.schedulingEnabled)
        assertFalse(settings.mobileDataOnly)
    }

    @Test
    fun `the default settings have no recorded check-in`() {
        val settings = AppSettings()

        assertEquals(0L, settings.lastCheckInTimestamp)
        assertEquals("", settings.lastCheckInSummary)
        assertFalse(settings.lastCheckInWasSuccessful)
    }

    @Test
    fun `the allowed bounds are the documented values`() {
        assertEquals(5, AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES)
        assertEquals(1440, AppSettings.MAXIMUM_ALLOWED_INTERVAL_MINUTES)
        assertEquals(720, AppSettings.MAXIMUM_ALLOWED_JITTER_MINUTES)
        assertEquals(10, AppSettings.DEFAULT_INTERVAL_MINUTES)
        assertEquals(3, AppSettings.DEFAULT_JITTER_MINUTES)
    }

    @Test
    fun `an interval equal to the minimum yields the minimum bound`() {
        val settings = AppSettings(intervalMinutes = 5, jitterMinutes = 3)

        assertEquals(5, settings.minimumIntervalMinutes)
        assertEquals(8, settings.maximumIntervalMinutes)
    }

    @Test
    fun `a maximum interval yields the maximum bound`() {
        val settings = AppSettings(intervalMinutes = 1440, jitterMinutes = 0)

        assertEquals(1440, settings.minimumIntervalMinutes)
        assertEquals(1440, settings.maximumIntervalMinutes)
    }

    @Test
    fun `a negative interval inverts the effective bounds`() {
        // The minimum is clamped up to the allowed minimum while the maximum is clamped
        // down only from above, so a wholly negative interval inverts the bounds; the
        // settings screen rejects such a value before saving.
        val settings = AppSettings(intervalMinutes = -10, jitterMinutes = 0)

        assertEquals(5, settings.minimumIntervalMinutes)
        assertEquals(-10, settings.maximumIntervalMinutes)
    }

    @Test
    fun `a blank theme name follows the system`() {
        assertEquals(ThemeMode.System, AppSettings(themeMode = "").resolvedThemeMode)
        assertEquals(ThemeMode.System, ThemeMode.fromStoredName(""))
    }

    @Test
    fun `theme names are matched exactly`() {
        assertEquals(ThemeMode.System, ThemeMode.fromStoredName("system"))
        assertEquals(ThemeMode.System, ThemeMode.fromStoredName(" Dark"))
        assertEquals(ThemeMode.Light, ThemeMode.fromStoredName("Light"))
        assertEquals(ThemeMode.Dark, ThemeMode.fromStoredName("Dark"))
    }

    @Test
    fun `every theme mode name resolves to itself`() {
        for (themeMode in ThemeMode.entries) {
            assertEquals(themeMode, ThemeMode.fromStoredName(themeMode.name))
        }
    }

    @Test
    fun `an unknown strategy name follows the random strategy`() {
        assertEquals(
            ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy.Random,
            AppSettings(accountSelectionStrategy = "Gone").resolvedAccountSelectionStrategy
        )
        assertEquals(
            ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy.Random,
            AppSettings(accountSelectionStrategy = "HighestBalance").resolvedAccountSelectionStrategy
        )
    }

    @Test
    fun `a strategy stored with the reference spelling resolves to least checked in`() {
        assertEquals(
            ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy.LeastCheckedInToday,
            AppSettings(accountSelectionStrategy = "LeastRecentlyCheckedIn")
                .resolvedAccountSelectionStrategy
        )
        assertEquals(
            ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy.LeastCheckedInToday,
            AppSettings(accountSelectionStrategy = "leastCheckedIn")
                .resolvedAccountSelectionStrategy
        )
    }

    @Test
    fun `a recorded timestamp is formatted`() {
        val settings = AppSettings(lastCheckInTimestamp = 1_760_000_000_000L)
        val formatted = settings.formatLastCheckInTimestamp()

        assertTrue(formatted.isNotBlank())
        assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$").matches(formatted))
    }

    @Test
    fun `a negative recorded timestamp is treated as absent`() {
        assertEquals("", AppSettings(lastCheckInTimestamp = -1L).formatLastCheckInTimestamp())
    }

    @Test
    fun `active connection description constants are lower case clauses`() {
        for (connectionType in ro.nucilandia.profi.bot.network.ConnectionType.entries) {
            val description = ro.nucilandia.profi.bot.network.CheckInNetworkPolicy
                .connectionDescription(connectionType)

            assertTrue(description.startsWith("the device") || description.startsWith("the connection"))
        }
    }

    @Test
    fun `the activity log severity carries its three documented levels`() {
        assertEquals(3, ActivityLogSeverity.entries.size)
        assertTrue(ActivityLogSeverity.entries.contains(ActivityLogSeverity.Information))
        assertTrue(ActivityLogSeverity.entries.contains(ActivityLogSeverity.Warning))
        assertTrue(ActivityLogSeverity.entries.contains(ActivityLogSeverity.Error))
    }

    @Test
    fun `an activity log entry has a formatted timestamp`() {
        val entry = ro.nucilandia.profi.bot.logging.ActivityLogEntry(
            timestampMillis = 1_760_000_000_000L,
            message = "The check-in was completed.",
            severity = ActivityLogSeverity.Information
        )

        assertTrue(entry.formattedTimestamp.isNotBlank())
        assertEquals("The check-in was completed.", entry.message)
    }

    @Test
    fun `an activity log entry defaults to an information message now`() {
        val entry = ro.nucilandia.profi.bot.logging.ActivityLogEntry()

        assertEquals("", entry.message)
        assertEquals(ActivityLogSeverity.Information, entry.severity)
        assertNotEquals(0L, entry.timestampMillis)
    }

    @Test
    fun `the donation URL is the shared funding destination`() {
        assertEquals("https://hmlendea.go.ro/funding", ProfiBotConstants.DONATION_URL)
    }
}
