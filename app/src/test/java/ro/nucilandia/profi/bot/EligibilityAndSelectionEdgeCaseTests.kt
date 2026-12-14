package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy
import ro.nucilandia.profi.bot.checkin.EligibilityRefusal
import ro.nucilandia.profi.bot.checkin.classifyEligibility
import ro.nucilandia.profi.bot.checkin.isTransientRefusal
import ro.nucilandia.profi.bot.checkin.selectAccount
import ro.nucilandia.profi.bot.botserver.dto.BotServerAccount
import kotlin.random.Random

/**
 * Verifies eligibility classification, account selection, and result factories exhaustively.
 */
class EligibilityAndSelectionEdgeCaseTests {

    @Test
    fun `the allowed value is matched case-insensitively in every casing`() {
        for (value in listOf("Allowed", "ALLOWED", "allowed", "AlLoWeD")) {
            assertEquals(value, EligibilityRefusal.None, classifyEligibility(value))
        }
    }

    @Test
    fun `a cooldown keyword is a recent check-in`() {
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("DisallowedDueToCooldown"))
        assertEquals(EligibilityRefusal.RecentCheckIn, classifyEligibility("account cooldown active"))
    }

    @Test
    fun `a spaced recent check-in phrase is recognised`() {
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("Disallowed due to recent check-in")
        )
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("RECENTCHECKIN")
        )
    }

    @Test
    fun `a recent check-in wins over address and daily keywords`() {
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("DisallowedDueToIpAddressRecentCheckIn")
        )
        assertEquals(
            EligibilityRefusal.RecentCheckIn,
            classifyEligibility("recentcheckin and daily limit and ipaddress")
        )
    }

    @Test
    fun `an address keyword wins over daily keywords`() {
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("DisallowedDueToIpAddressDailyLimit")
        )
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("DisallowedDueToAddressLimit")
        )
        assertEquals(
            EligibilityRefusal.AddressLimit,
            classifyEligibility("ip address limit exceeded")
        )
    }

    @Test
    fun `each daily keyword defers to the next day`() {
        for (value in listOf("daily", "limit", "exceeded", "expired", "blocked")) {
            val refusal = classifyEligibility("Disallowed:$value")

            assertEquals("Keyword $value", EligibilityRefusal.DailyLimit, refusal)
            assertFalse("Keyword $value", isTransientRefusal(refusal))
        }
    }

    @Test
    fun `unrecognised and empty refusals stay transient`() {
        for (value in listOf("", "Disallowed", "SomethingElse", "Denied")) {
            val refusal = classifyEligibility(value)

            assertEquals(value, EligibilityRefusal.None, refusal)
            assertTrue(value, isTransientRefusal(refusal))
        }
    }

    @Test
    fun `only none and recent check-in are transient`() {
        assertTrue(isTransientRefusal(EligibilityRefusal.None))
        assertTrue(isTransientRefusal(EligibilityRefusal.RecentCheckIn))
        assertFalse(isTransientRefusal(EligibilityRefusal.DailyLimit))
        assertFalse(isTransientRefusal(EligibilityRefusal.AddressLimit))
    }

    @Test
    fun `every stored strategy name resolves to itself`() {
        for (strategy in AccountSelectionStrategy.entries) {
            assertEquals(strategy, AccountSelectionStrategy.fromStoredName(strategy.name))
        }
    }

    @Test
    fun `strategy names are matched exactly`() {
        assertEquals(AccountSelectionStrategy.Random, AccountSelectionStrategy.fromStoredName("random"))
        assertEquals(AccountSelectionStrategy.Random, AccountSelectionStrategy.fromStoredName(" Random"))
        assertEquals(AccountSelectionStrategy.Random, AccountSelectionStrategy.fromStoredName(""))
        assertEquals(AccountSelectionStrategy.Random, AccountSelectionStrategy.fromStoredName("Random "))
    }

    @Test
    fun `a highest-balance tie keeps the first richest account`() {
        val account = selectAccount(
            listOf(
                account("first", balance = 10.0),
                account("second", balance = 10.0),
                account("third", balance = 5.0)
            ),
            AccountSelectionStrategy.HighestBalance
        )

        assertEquals("first", account?.identifier)
    }

    @Test
    fun `a single eligible account is selected by every strategy`() {
        val only = account("only")

        for (strategy in AccountSelectionStrategy.entries) {
            assertEquals(
                strategy.name,
                "only",
                selectAccount(listOf(only), strategy, Random(7))?.identifier
            )
        }
    }

    @Test
    fun `a whitespace-only password account is ineligible`() {
        val selected = selectAccount(
            listOf(account("blank", balance = 99.0, password = "   "), account("ok", balance = 1.0)),
            AccountSelectionStrategy.HighestBalance
        )

        assertEquals("ok", selected?.identifier)
    }

    @Test
    fun `an account reachable only by phone number is eligible`() {
        val phoneOnly = BotServerAccount(
            id = "phone",
            password = "DummyPassword-42",
            balance = 99.0,
            isEnabled = true,
            phoneNumber = "+40 (722) 512 537"
        )

        assertEquals(
            "phone",
            selectAccount(listOf(phoneOnly), AccountSelectionStrategy.HighestBalance)?.identifier
        )
    }

    @Test
    fun `an account with a blank email and no phone is ineligible`() {
        val noLogin = BotServerAccount(
            id = "none",
            password = "DummyPassword-42",
            isEnabled = true,
            emailAddress = " ",
            phoneNumber = ""
        )

        assertNull(selectAccount(listOf(noLogin), AccountSelectionStrategy.Random))
    }

    @Test
    fun `the least-checked-in pool of one account is that account`() {
        val selected = selectAccount(
            listOf(account("a", checkInsToday = 5), account("b", checkInsToday = 0)),
            AccountSelectionStrategy.LeastRecentlyCheckedIn,
            Random(3)
        )

        assertEquals("b", selected?.identifier)
    }

    @Test
    fun `ineligible accounts do not widen the least-checked-in pool`() {
        val accounts = (1..10).map { index ->
            account(index.toString(), checkInsToday = index - 1, isEnabled = index > 5)
        }
        val randomSource = Random(99)

        repeat(100) {
            val selected = selectAccount(
                accounts, AccountSelectionStrategy.LeastRecentlyCheckedIn, randomSource
            )

            assertTrue(
                "Selected ${selected?.identifier}",
                selected?.identifier in setOf("6", "7")
            )
        }
    }

    @Test
    fun `negative balances still select the highest`() {
        val selected = selectAccount(
            listOf(account("deep", balance = -50.0), account("shallow", balance = -1.0)),
            AccountSelectionStrategy.HighestBalance
        )

        assertEquals("shallow", selected?.identifier)
    }

    @Test
    fun `a skipped result can defer to the next day`() {
        val result = ro.nucilandia.profi.bot.checkin.CheckInResult.skipped("later", deferToNextDay = true)

        assertFalse(result.isSuccessful)
        assertTrue(result.deferToNextDay)
        assertEquals("later", result.message)
    }

    @Test
    fun `a failed result can defer to the next day`() {
        val result = ro.nucilandia.profi.bot.checkin.CheckInResult.failed("nope", deferToNextDay = true)

        assertFalse(result.isSuccessful)
        assertTrue(result.deferToNextDay)
    }

    @Test
    fun `results default to not deferring`() {
        assertFalse(ro.nucilandia.profi.bot.checkin.CheckInResult.skipped("x").deferToNextDay)
        assertFalse(ro.nucilandia.profi.bot.checkin.CheckInResult.failed("x").deferToNextDay)
        assertFalse(ro.nucilandia.profi.bot.checkin.CheckInResult.succeeded("x").deferToNextDay)
    }

    @Test
    fun `direct construction keeps every field`() {
        val result = ro.nucilandia.profi.bot.checkin.CheckInResult(
            isSuccessful = true,
            message = "done",
            deferToNextDay = true
        )

        assertTrue(result.isSuccessful)
        assertEquals("done", result.message)
        assertTrue(result.deferToNextDay)
    }

    private fun account(
        identifier: String,
        balance: Double = 0.0,
        password: String = "DummyPassword-42",
        isEnabled: Boolean = true,
        checkInsToday: Int = 0
    ): BotServerAccount = BotServerAccount(
        id = identifier,
        password = password,
        balance = balance,
        isEnabled = isEnabled,
        emailAddress = "dummy@example.com",
        successfulCheckInsToday = checkInsToday
    )
}
