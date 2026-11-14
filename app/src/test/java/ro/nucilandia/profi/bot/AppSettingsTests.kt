package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.checkin.CheckInResult
import ro.nucilandia.profi.bot.settings.AppSettings

/**
 * Verifies the settings model rules and the check-in result factories.
 */
class AppSettingsTests {

    @Test
    fun `complete credentials are recognised`() {
        val settings = AppSettings(
            serverBaseUrl = "https://profi.example.com",
            username = "hori",
            password = "968d821a-c239-487f-bb5b-e63e47cafff6",
            apiKey = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        )

        assertTrue(settings.hasCredentials)
    }

    @Test
    fun `a blank server URL prevents sign-in`() {
        val settings = AppSettings(
            serverBaseUrl = "   ",
            username = "hori",
            password = "968d821a-c239-487f-bb5b-e63e47cafff6",
            apiKey = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        )

        assertFalse(settings.hasCredentials)
    }

    @Test
    fun `a blank API key prevents sign-in`() {
        val settings = AppSettings(
            serverBaseUrl = "https://profi.example.com",
            username = "hori",
            password = "968d821a-c239-487f-bb5b-e63e47cafff6",
            apiKey = ""
        )

        assertFalse(settings.hasCredentials)
    }

    @Test
    fun `an absent password prevents sign-in`() {
        val settings = AppSettings(
            serverBaseUrl = "https://profi.example.com",
            username = "hori",
            apiKey = "f088b27c-d1f6-4e5f-a696-330e05177a6a"
        )

        assertFalse(settings.hasCredentials)
    }

    @Test
    fun `the default settings have no credentials`() {
        assertFalse(AppSettings().hasCredentials)
    }

    @Test
    fun `the mobile-data restriction is disabled by default`() {
        assertFalse(AppSettings().mobileDataOnly)
    }

    @Test
    fun `the mobile-data restriction is retained when it is set`() {
        assertTrue(AppSettings(mobileDataOnly = true).mobileDataOnly)
    }

    @Test
    fun `a check-in that never ran has no completion time`() {
        assertEquals("", AppSettings().formatLastCheckInTimestamp())
    }

    @Test
    fun `the completion time is formatted for display`() {
        val settings = AppSettings(lastCheckInTimestamp = COMPLETION_TIME_MILLIS)

        assertTrue(settings.formatLastCheckInTimestamp().isNotBlank())
    }

    @Test
    fun `a skipped check-in is not successful`() {
        val result = CheckInResult.skipped("The scheduler is disabled.")

        assertFalse(result.isSuccessful)
        assertEquals("The scheduler is disabled.", result.message)
    }

    @Test
    fun `a failed check-in is not successful and keeps its message`() {
        val result = CheckInResult.failed("No enabled account is available for this user.")

        assertFalse(result.isSuccessful)
        assertEquals("No enabled account is available for this user.", result.message)
    }

    @Test
    fun `a completed check-in is successful and keeps its message`() {
        val result = CheckInResult.succeeded("The check-in was completed for Yes Man.")

        assertTrue(result.isSuccessful)
        assertEquals("The check-in was completed for Yes Man.", result.message)
    }

    private companion object {
        const val COMPLETION_TIME_MILLIS = 1_760_000_000_000L
    }
}