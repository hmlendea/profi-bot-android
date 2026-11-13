package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.dto.BotServerAccount
import ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy
import ro.nucilandia.profi.bot.checkin.selectAccount
import kotlin.random.Random

/**
 * Verifies how the account for a run is chosen.
 *
 * The reference client acts on a single configured account, while this application discovers every
 * enabled account of the user, so the selection must exclude the accounts that cannot complete the
 * workflow and must honour the configured strategy.
 */
class AccountSelectionTests {

    @Test
    fun `an unknown stored strategy falls back to random`() {
        assertEquals(
            AccountSelectionStrategy.Random,
            AccountSelectionStrategy.fromStoredName("SomethingRemoved")
        )
        assertEquals(
            AccountSelectionStrategy.Random,
            AccountSelectionStrategy.fromStoredName(null)
        )
    }

    @Test
    fun `a stored strategy name is resolved`() {
        assertEquals(
            AccountSelectionStrategy.HighestBalance,
            AccountSelectionStrategy.fromStoredName("HighestBalance")
        )
        assertEquals(
            AccountSelectionStrategy.LeastRecentlyCheckedIn,
            AccountSelectionStrategy.fromStoredName("LeastRecentlyCheckedIn")
        )
    }

    @Test
    fun `the highest balance strategy picks the richest account`() {
        val account = selectAccount(
            accounts = listOf(
                account(identifier = "1", balance = 4.5),
                account(identifier = "2", balance = 27.75),
                account(identifier = "3", balance = 13.0)
            ),
            strategy = AccountSelectionStrategy.HighestBalance
        )

        assertEquals("2", account?.identifier)
    }

    @Test
    fun `the least recently checked in strategy picks the oldest account`() {
        val account = selectAccount(
            accounts = listOf(
                account(identifier = "1", lastCheckIn = "2026-11-13 09:00 +0200"),
                account(identifier = "2", lastCheckIn = "2026-11-01 07:15 +0200"),
                account(identifier = "3", lastCheckIn = "2026-11-10 18:30 +0200")
            ),
            strategy = AccountSelectionStrategy.LeastRecentlyCheckedIn
        )

        assertEquals("2", account?.identifier)
    }

    @Test
    fun `an account that has never been checked in is the oldest`() {
        val account = selectAccount(
            accounts = listOf(
                account(identifier = "1", lastCheckIn = "2026-11-13 09:00 +0200"),
                account(identifier = "2", lastCheckIn = null)
            ),
            strategy = AccountSelectionStrategy.LeastRecentlyCheckedIn
        )

        assertEquals("2", account?.identifier)
    }

    @Test
    fun `a disabled account is never selected`() {
        val account = selectAccount(
            accounts = listOf(
                account(identifier = "1", balance = 99.0, isEnabled = false),
                account(identifier = "2", balance = 1.0)
            ),
            strategy = AccountSelectionStrategy.HighestBalance
        )

        assertEquals("2", account?.identifier)
    }

    @Test
    fun `an account without a password is never selected`() {
        val account = selectAccount(
            accounts = listOf(
                account(identifier = "1", balance = 99.0, password = ""),
                account(identifier = "2", balance = 1.0)
            ),
            strategy = AccountSelectionStrategy.HighestBalance
        )

        assertEquals("2", account?.identifier)
    }

    @Test
    fun `an account without a login identifier is never selected`() {
        val account = selectAccount(
            accounts = listOf(
                account(identifier = "1", balance = 99.0, hasLogin = false),
                account(identifier = "2", balance = 1.0)
            ),
            strategy = AccountSelectionStrategy.HighestBalance
        )

        assertEquals("2", account?.identifier)
    }

    @Test
    fun `no eligible account yields no selection`() {
        assertNull(
            selectAccount(
                accounts = listOf(account(identifier = "1", isEnabled = false)),
                strategy = AccountSelectionStrategy.Random
            )
        )
        assertNull(selectAccount(emptyList(), AccountSelectionStrategy.Random))
    }

    @Test
    fun `the random strategy always picks one of the eligible accounts`() {
        val accounts = (1..5).map { index -> account(identifier = index.toString()) }
        val randomSource = Random(seed = 9876)

        repeat(200) {
            val selected = selectAccount(accounts, AccountSelectionStrategy.Random, randomSource)

            assertTrue(
                "The selected identifier ${selected?.identifier} was not eligible.",
                accounts.any { candidate -> candidate.identifier == selected?.identifier }
            )
        }
    }

    private fun account(
        identifier: String,
        balance: Double = 0.0,
        isEnabled: Boolean = true,
        password: String = USER_PASSWORD,
        lastCheckIn: String? = null,
        hasLogin: Boolean = true
    ): BotServerAccount = BotServerAccount(
        id = identifier,
        password = password,
        balance = balance,
        isEnabled = isEnabled,
        emailAddress = if (hasLogin) LOGIN else null,
        lastSuccessfulCheckInTimestamp = lastCheckIn
    )

    private companion object {
        const val LOGIN = "bicajeanu_horia@yahoo.ro"
        const val USER_PASSWORD = "968d821a-c239-487f-bb5b-e63e47cafff6"
    }
}