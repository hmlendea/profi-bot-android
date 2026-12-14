package ro.nucilandia.profi.bot

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.botserver.dto.BotServerAccount
import ro.nucilandia.profi.bot.botserver.dto.BotServerErrorResponse
import ro.nucilandia.profi.bot.botserver.dto.GetAccountsResponse
import ro.nucilandia.profi.bot.botserver.dto.GetAvailablePrizesResponse
import ro.nucilandia.profi.bot.botserver.dto.GetCheckInEligibilityResponse
import ro.nucilandia.profi.bot.botserver.dto.GetNextAccountResponse
import ro.nucilandia.profi.bot.botserver.dto.GetQrCodeResponse
import ro.nucilandia.profi.bot.lobyco.dto.BonusAccountResponse
import ro.nucilandia.profi.bot.lobyco.dto.BonusStatisticsResponse
import ro.nucilandia.profi.bot.lobyco.dto.CardActivationResponse
import ro.nucilandia.profi.bot.lobyco.dto.CardDetails
import ro.nucilandia.profi.bot.lobyco.dto.CampaignContent
import ro.nucilandia.profi.bot.lobyco.dto.CheckInScanResponse
import ro.nucilandia.profi.bot.lobyco.dto.CheckInStateResponse
import ro.nucilandia.profi.bot.lobyco.dto.CollectibleCard
import ro.nucilandia.profi.bot.lobyco.dto.Coupon
import ro.nucilandia.profi.bot.lobyco.dto.CouponsResponse
import ro.nucilandia.profi.bot.lobyco.dto.Game
import ro.nucilandia.profi.bot.lobyco.dto.LoginResponse
import ro.nucilandia.profi.bot.lobyco.dto.MemberProfile
import ro.nucilandia.profi.bot.lobyco.dto.MonetaryValue
import ro.nucilandia.profi.bot.lobyco.dto.StartGameResponse
import ro.nucilandia.profi.bot.lobyco.dto.TokenResponse

/**
 * Verifies the JSON contract of every transport DTO, including defaults for missing fields.
 */
class DtoSerialisationTests {

    private val gson = Gson()

    @Test
    fun `an account parsed with the id spelling exposes it as the identifier`() {
        val accountJson = """
            {"id":"$ACCOUNT_ID","userId":"u1","phoneNumber":"+40 (722) 512 537",
            "emailAddress":"dummy@example.com","password":"DummyPassword-42","name":"Yes Man",
            "balance":13.92,"lifetimeBalance":56.75,"isEnabled":true,"availablePrizesCount":2,
            "successfulCheckInsToday":3,"lastSuccessfulCheckInTimestamp":"2026-11-11 09:00 +0200"}
        """.trimIndent()

        val account = gson.fromJson(accountJson, BotServerAccount::class.java)

        assertEquals(ACCOUNT_ID, account.identifier)
        assertEquals("u1", account.userId)
        assertEquals("+40 (722) 512 537", account.phoneNumber)
        assertEquals("dummy@example.com", account.emailAddress)
        assertEquals("DummyPassword-42", account.password)
        assertEquals("Yes Man", account.name)
        assertEquals(13.92, account.balance, 0.0)
        assertEquals(56.75, account.lifetimeBalance, 0.0)
        assertTrue(account.isEnabled)
        assertEquals(2, account.availablePrizesCount)
        assertEquals(3, account.successfulCheckInsToday)
        assertEquals("2026-11-11 09:00 +0200", account.lastSuccessfulCheckInTimestamp)
    }

    @Test
    fun `an account parsed with the accountId spelling exposes it as the identifier`() {
        val account = gson.fromJson("""{"accountId":"$ACCOUNT_ID"}""", BotServerAccount::class.java)

        assertEquals(ACCOUNT_ID, account.identifier)
    }

    @Test
    fun `the id spelling wins over the accountId spelling`() {
        val account = BotServerAccount(id = "first", accountId = "second")

        assertEquals("first", account.identifier)
    }

    @Test
    fun `an account without either spelling has an empty identifier`() {
        assertEquals("", BotServerAccount().identifier)
        assertEquals("", gson.fromJson("""{}""", BotServerAccount::class.java).identifier)
    }

    @Test
    fun `the login identifier prefers a non-blank email address`() {
        val account = BotServerAccount(emailAddress = "dummy@example.com", phoneNumber = "+40 (722) 512 537")

        assertEquals("dummy@example.com", account.loginIdentifier)
    }

    @Test
    fun `the login identifier falls back to the phone number`() {
        assertEquals(
            "+40 (722) 512 537",
            BotServerAccount(phoneNumber = "+40 (722) 512 537").loginIdentifier
        )
        assertEquals(
            "+40 (722) 512 537",
            BotServerAccount(emailAddress = "  ", phoneNumber = "+40 (722) 512 537").loginIdentifier
        )
        assertEquals(
            "+40 (722) 512 537",
            BotServerAccount(emailAddress = "", phoneNumber = "+40 (722) 512 537").loginIdentifier
        )
    }

    @Test
    fun `an account with neither contact has no login identifier`() {
        assertNull(BotServerAccount().loginIdentifier)
        assertNull(BotServerAccount(emailAddress = " ", phoneNumber = "").loginIdentifier)
    }

    @Test
    fun `a default account carries the documented defaults`() {
        val account = BotServerAccount()

        assertEquals("", account.password)
        assertEquals(0.0, account.balance, 0.0)
        assertEquals(0.0, account.lifetimeBalance, 0.0)
        assertFalse(account.isEnabled)
        assertEquals(0, account.availablePrizesCount)
        assertEquals(0, account.successfulCheckInsToday)
        assertNull(account.lastSuccessfulCheckInTimestamp)
    }

    @Test
    fun `unknown account fields are ignored`() {
        val account = gson.fromJson(
            """{"id":"$ACCOUNT_ID","futureField":[1,2,3]}""",
            BotServerAccount::class.java
        )

        assertEquals(ACCOUNT_ID, account.identifier)
    }

    @Test
    fun `an error response parses its fields`() {
        val error = gson.fromJson(
            """{"success":false,"message":"Forbidden.","code":"UNAUTHORISED"}""",
            BotServerErrorResponse::class.java
        )

        assertFalse(error.isSuccessful)
        assertEquals("Forbidden.", error.message)
        assertEquals("UNAUTHORISED", error.code)
    }

    @Test
    fun `an error response defaults to unsuccessful without a message`() {
        val error = gson.fromJson("""{}""", BotServerErrorResponse::class.java)

        assertFalse(error.isSuccessful)
        assertNull(error.message)
        assertNull(error.code)
    }

    @Test
    fun `an accounts response defaults to an empty list`() {
        assertTrue(gson.fromJson("""{}""", GetAccountsResponse::class.java).accounts.isEmpty())

        val response = gson.fromJson(
            """{"accounts":[{"id":"1"},{"id":"2"}]}""",
            GetAccountsResponse::class.java
        )

        assertEquals(listOf("1", "2"), response.accounts.map { account -> account.identifier })
    }

    @Test
    fun `a next account response parses its fields and defaults`() {
        val defaults = gson.fromJson("""{}""", GetNextAccountResponse::class.java)

        assertNull(defaults.account)
        assertEquals("", defaults.strategy)
        assertEquals(0, defaults.successfulCheckInsToday)

        val response = gson.fromJson(
            """{"account":{"id":"1"},"strategy":"LeastCheckedInToday","successfulCheckInsToday":2}""",
            GetNextAccountResponse::class.java
        )

        assertEquals("1", response.account?.identifier)
        assertEquals("LeastCheckedInToday", response.strategy)
        assertEquals(2, response.successfulCheckInsToday)
    }

    @Test
    fun `an available prizes response parses its fields and defaults`() {
        val response = gson.fromJson(
            """{"accountId":"$ACCOUNT_ID","availablePrizeIds":["a","b"],"count":2,"updatedCount":1}""",
            GetAvailablePrizesResponse::class.java
        )

        assertEquals(ACCOUNT_ID, response.accountId)
        assertEquals(listOf("a", "b"), response.availablePrizeIds)
        assertEquals(2, response.count)
        assertEquals(1, response.updatedCount)

        val empty = gson.fromJson("""{}""", GetAvailablePrizesResponse::class.java)

        assertNull(empty.accountId)
        assertTrue(empty.availablePrizeIds.isEmpty())
        assertEquals(0, empty.count)
        assertEquals(0, empty.updatedCount)
    }

    @Test
    fun `only the exact allowed eligibility is allowed`() {
        assertTrue(GetCheckInEligibilityResponse("Allowed").isAllowed)
        assertFalse(GetCheckInEligibilityResponse("allowed").isAllowed)
        assertFalse(GetCheckInEligibilityResponse("Allowed ").isAllowed)
        assertFalse(GetCheckInEligibilityResponse("DisallowedDueToAccountRecentCheckIn").isAllowed)
        assertFalse(GetCheckInEligibilityResponse("").isAllowed)
        assertEquals("Allowed", GetCheckInEligibilityResponse.ALLOWED)
        assertEquals("", GetCheckInEligibilityResponse().eligibility)
    }

    @Test
    fun `a QR code response parses every field and defaults`() {
        val qrCode = gson.fromJson(
            """{"id":"$QR_IDENTIFIER","url":"https://example.com/qr","description":"Front store",""" +
                """"storeName":"Profi City","storeType":"City","enabled":true,"comment":"Use daily"}""",
            GetQrCodeResponse::class.java
        )

        assertEquals(QR_IDENTIFIER, qrCode.identifier)
        assertEquals("https://example.com/qr", qrCode.url)
        assertEquals("Front store", qrCode.description)
        assertEquals("Profi City", qrCode.storeName)
        assertEquals("City", qrCode.storeType)
        assertTrue(qrCode.isEnabled)
        assertEquals("Use daily", qrCode.comment)

        val empty = GetQrCodeResponse()

        assertEquals("", empty.identifier)
        assertNull(empty.url)
        assertFalse(empty.isEnabled)
    }

    @Test
    fun `a bonus account response parses every balance and defaults to absent`() {
        val response = gson.fromJson(
            """{"availableBalance":{"currency":"LEI","value":13.92},""" +
                """"reservedBalance":{"currency":"LEI","value":1.5},""" +
                """"expiringBalance":{"currency":"LEI","value":2.25}}""",
            BonusAccountResponse::class.java
        )

        assertEquals("LEI", response.availableBalance?.currency)
        assertEquals(13.92, response.availableBalance?.value ?: -1.0, 0.0)
        assertEquals(1.5, response.reservedBalance?.value ?: -1.0, 0.0)
        assertEquals(2.25, response.expiringBalance?.value ?: -1.0, 0.0)

        val empty = BonusAccountResponse()

        assertNull(empty.availableBalance)
        assertNull(empty.reservedBalance)
        assertNull(empty.expiringBalance)
        assertEquals(0.0, MonetaryValue().value, 0.0)
        assertNull(MonetaryValue().currency)
    }

    @Test
    fun `a bonus statistics response parses the total amount`() {
        val response = gson.fromJson(
            """{"totalAmount":{"currency":"LEI","value":56.75}}""",
            BonusStatisticsResponse::class.java
        )

        assertEquals(56.75, response.totalAmount?.value ?: -1.0, 0.0)
        assertNull(BonusStatisticsResponse().totalAmount)
    }

    @Test
    fun `a scan response joins its message fields with empty fields left blank`() {
        assertEquals(
            "a / b / c",
            CheckInScanResponse(message = "a", messageTitle = "b", messageBody = "c").responseText
        )
        assertEquals(" /  / ", CheckInScanResponse().responseText)
        assertEquals(
            "locked /  / ",
            CheckInScanResponse(message = "locked").responseText
        )
        assertEquals("loc-1", CheckInScanResponse(paymentLocation = "loc-1").paymentLocation)
    }

    @Test
    fun `a state response joins its message fields the same way`() {
        assertEquals(
            "m / t / b",
            CheckInStateResponse(message = "m", messageTitle = "t", messageBody = "b").responseText
        )
        assertEquals(" / t / ", CheckInStateResponse(messageTitle = "t").responseText)
    }

    @Test
    fun `collectible cards parse their nested details`() {
        val card = gson.fromJson(
            """{"isActive":true,"cardId":"card-1","cardDetails":{"campaignId":"c1",""" +
                """"activityId":"act-1","title":"Collect","startDate":"2026-11-01","endDate":"2026-12-01"}}""",
            CollectibleCard::class.java
        )

        assertTrue(card.isActive)
        assertEquals("card-1", card.cardId)
        assertEquals("act-1", card.cardDetails?.activityId)
        assertEquals("c1", card.cardDetails?.campaignId)
        assertEquals("Collect", card.cardDetails?.title)
        assertEquals("2026-11-01", card.cardDetails?.startDate)
        assertEquals("2026-12-01", card.cardDetails?.endDate)

        val empty = CollectibleCard()

        assertFalse(empty.isActive)
        assertNull(empty.cardId)
        assertNull(empty.cardDetails)
        assertNull(CardDetails().activityId)
        assertFalse(CardActivationResponse().isActive)
        assertTrue(gson.fromJson("""{"isActive":true}""", CardActivationResponse::class.java).isActive)
    }

    @Test
    fun `a coupon parses the validTo spelling as its expiration date`() {
        val coupon = gson.fromJson(
            """{"couponId":"v_1","campaignId":"camp-1","campaignType":"game",""" +
                """"campaignContent":{"title":"Nescafe 200 g","description":"Desc",""" +
                """"imageUrl":"https://example.com/i.jpg","termsAndConditions":"Terms"},""" +
                """"activationTime":"2026-11-01T10:00:00Z","validTo":"2026-11-20T22:59:00+02:00",""" +
                """"redemptionLimit":2,"posCouponId":"pos-1","isRedeemed":false,"isActivated":true}""",
            Coupon::class.java
        )

        assertEquals("v_1", coupon.couponId)
        assertEquals("camp-1", coupon.campaignId)
        assertEquals("game", coupon.campaignType)
        assertEquals("Nescafe 200 g", coupon.campaignContent?.title)
        assertEquals("Desc", coupon.campaignContent?.description)
        assertEquals("https://example.com/i.jpg", coupon.campaignContent?.imageUrl)
        assertEquals("Terms", coupon.campaignContent?.termsAndConditions)
        assertEquals("2026-11-01T10:00:00Z", coupon.activationTime)
        assertEquals("2026-11-20T22:59:00+02:00", coupon.expirationDate)
        assertEquals(2, coupon.redemptionLimit)
        assertEquals("pos-1", coupon.posCouponId)
        assertEquals(false, coupon.isRedeemed)
        assertTrue(coupon.isActivated)
    }

    @Test
    fun `a coupon defaults leave its state unknown`() {
        val coupon = Coupon()

        assertNull(coupon.couponId)
        assertNull(coupon.campaignContent)
        assertNull(coupon.expirationDate)
        assertNull(coupon.redemptionLimit)
        assertNull(coupon.isRedeemed)
        assertFalse(coupon.isActivated)
        assertNull(CampaignContent().title)
        assertTrue(CouponsResponse().coupons.isEmpty())
    }

    @Test
    fun `a game parses its fields and defaults`() {
        val game = gson.fromJson(
            """{"gameId":1490,"gameType":"withLogistic","allowedAttempts":3,"gameUrl":"https://example.com/g"}""",
            Game::class.java
        )

        assertEquals(1490L, game.gameId)
        assertEquals("withLogistic", game.gameType)
        assertEquals(3, game.allowedAttempts)
        assertEquals("https://example.com/g", game.gameUrl)
        assertEquals(0L, Game().gameId)
        assertEquals("https://example.com/g", StartGameResponse(gameUrl = "https://example.com/g").gameUrl)
        assertNull(StartGameResponse().gameUrl)
    }

    @Test
    fun `a member profile joins its name parts`() {
        assertEquals("Yes Man", MemberProfile(firstName = "Yes", lastName = "Man").personalName)
        assertEquals("Yes", MemberProfile(firstName = "Yes").personalName)
        assertEquals("Man", MemberProfile(lastName = "Man").personalName)
        assertEquals("Yes Man", MemberProfile(firstName = "Yes", lastName = "Man", email = "dummy@example.com").personalName)
    }

    @Test
    fun `a member profile without name parts has no personal name`() {
        assertNull(MemberProfile().personalName)
        assertNull(MemberProfile(firstName = " ", lastName = "").personalName)
        assertEquals("dummy@example.com", MemberProfile(email = "dummy@example.com").email)
        assertEquals("+40 (722) 512 537", MemberProfile(phone = "+40 (722) 512 537").phone)
        assertEquals("m1", MemberProfile(memberId = "m1").memberId)
    }

    @Test
    fun `a login response parses the redirect`() {
        assertEquals(
            "https://example.com/redirect",
            gson.fromJson("""{"redirectTo":"https://example.com/redirect"}""", LoginResponse::class.java).redirectTo
        )
        assertNull(LoginResponse().redirectTo)
    }

    @Test
    fun `a token response parses the snake-case fields and defaults`() {
        val token = gson.fromJson(
            """{"access_token":"tok","token_type":"Bearer","expires_in":3600,""" +
                """"refresh_token":"ref","scope":"openid"}""",
            TokenResponse::class.java
        )

        assertEquals("tok", token.accessToken)
        assertEquals("Bearer", token.tokenType)
        assertEquals(3600L, token.expiresInSeconds)
        assertEquals("ref", token.refreshToken)
        assertEquals("openid", token.scope)

        val empty = TokenResponse()

        assertEquals("", empty.accessToken)
        assertEquals(0L, empty.expiresInSeconds)
        assertNull(empty.refreshToken)
    }

    private companion object {
        const val ACCOUNT_ID = "10683819"
        const val QR_IDENTIFIER = "2206827229657"
    }
}
