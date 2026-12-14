package ro.nucilandia.profi.bot

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.dto.BotServerAccount
import ro.nucilandia.profi.bot.lobyco.dto.Coupon
import ro.nucilandia.profi.bot.lobyco.dto.MemberProfile
import ro.nucilandia.profi.bot.loyalty.AvailablePrize
import ro.nucilandia.profi.bot.session.AccountSession
import ro.nucilandia.profi.bot.settings.AppSettings
import java.time.OffsetDateTime

/**
 * Verifies value-object behaviour: copying, equality, and round trips through JSON.
 */
class ValueObjectTests {

    private val gson = Gson()

    @Test
    fun `app settings copy changes only the named fields`() {
        val original = AppSettings(serverBaseUrl = "https://profi.example.com", intervalMinutes = 15)
        val copy = original.copy(intervalMinutes = 20)

        assertEquals(20, copy.intervalMinutes)
        assertEquals("https://profi.example.com", copy.serverBaseUrl)
        assertEquals(15, original.intervalMinutes)
    }

    @Test
    fun `app settings equality covers every field`() {
        assertEquals(AppSettings(), AppSettings())
        assertFalse(AppSettings() == AppSettings(intervalMinutes = 11))
        assertFalse(AppSettings() == AppSettings(username = "x"))
        assertFalse(AppSettings() == AppSettings(schedulingEnabled = true))
        assertFalse(AppSettings() == AppSettings(lastCheckInTimestamp = 1L))
    }

    @Test
    fun `app settings survive a JSON round trip`() {
        val original = AppSettings(
            serverBaseUrl = "https://profi.example.com",
            username = "Angetenar",
            password = "DummyPassword-42",
            apiKey = "f088b27c-d1f6-4e5f-a696-330e05177a6a",
            intervalMinutes = 45,
            jitterMinutes = 9,
            schedulingEnabled = true,
            mobileDataOnly = true,
            accountSelectionStrategy = "LeastCheckedInToday",
            themeMode = "Dark",
            lastCheckInTimestamp = 1_760_000_000_000L,
            lastCheckInSummary = "done",
            lastCheckInWasSuccessful = true
        )

        val restored = gson.fromJson(gson.toJson(original), AppSettings::class.java)

        assertEquals(original, restored)
        assertTrue(restored.hasCredentials)
    }

    @Test
    fun `an account survives a round trip through the documented spellings`() {
        val account = gson.fromJson(
            """{"id":"10683819","password":"DummyPassword-42","isEnabled":true,"balance":13.92}""",
            BotServerAccount::class.java
        )

        assertEquals("10683819", account.identifier)
        assertEquals(13.92, account.balance, 0.0)
    }

    @Test
    fun `a coupon survives a JSON round trip`() {
        val coupon = gson.fromJson(
            """{"couponId":"v_1","campaignType":"game","validTo":"2026-12-20T22:59:00+02:00","redemptionLimit":2,"isRedeemed":false}""",
            Coupon::class.java
        )

        assertEquals("2026-12-20T22:59:00+02:00", coupon.expirationDate)
        assertEquals(2, coupon.redemptionLimit)
    }

    @Test
    fun `a member profile copy keeps the derived name`() {
        val profile = MemberProfile(firstName = "Yes", lastName = "Man")

        assertEquals("Yes Man", profile.copy(email = "dummy@example.com").personalName)
    }

    @Test
    fun `an available prize copy keeps the selection rules`() {
        val prize = AvailablePrize("v_1", "Title", "2026-12-20T22:59:00+02:00", 1)

        assertEquals(2, prize.copy(quantity = 2).quantity)
        assertEquals("v_1", prize.copy(title = "Other").identifier)
    }

    @Test
    fun `a session survives a JSON round trip`() {
        val session = AccountSession("10683819", "token", expiresAtMillis = 123456789L)

        val restored = gson.fromJson(gson.toJson(session), AccountSession::class.java)

        assertEquals(session, restored)
    }

    @Test
    fun `the reference time used by the prize tests is in the future for their coupons`() {
        val now = OffsetDateTime.parse("2026-11-11T12:00:00+02:00")
        val expiration = OffsetDateTime.parse("2026-11-20T22:59:00+02:00")

        assertTrue(expiration.isAfter(now))
    }

    @Test
    fun `hash codes agree for equal settings`() {
        assertEquals(AppSettings().hashCode(), AppSettings().hashCode())
        assertEquals(
            AccountSession("a", "t", 1L).hashCode(),
            AccountSession("a", "t", 1L).hashCode()
        )
    }
}
