package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.lobyco.dto.CampaignContent
import ro.nucilandia.profi.bot.lobyco.dto.Coupon
import ro.nucilandia.profi.bot.loyalty.AvailablePrize
import ro.nucilandia.profi.bot.loyalty.PendingPrize
import ro.nucilandia.profi.bot.loyalty.WonPrizeFactory
import ro.nucilandia.profi.bot.loyalty.isRecordablePrizeIdentifier
import java.time.OffsetDateTime

/**
 * Verifies the prize selection that mirrors the reference `profi-bot` client.
 */
class PrizeSelectionTests {

    private val now: OffsetDateTime = OffsetDateTime.parse("2026-11-11T12:00:00+02:00")

    @Test
    fun `an outstanding coupon is recognised as an available prize`() {
        val coupons = listOf(
            createCoupon(
                couponIdentifier = "v_1",
                campaignType = "game",
                title = "Nescafe 200 g",
                expirationDate = "2026-11-20T22:59:00+02:00",
                quantity = 2
            )
        )

        val prizes = AvailablePrize.fromCoupons(coupons, now)

        assertEquals(1, prizes.size)
        assertEquals("v_1", prizes.first().identifier)
        assertEquals("Nescafe 200 g", prizes.first().title)
        assertEquals(2, prizes.first().quantity)
        assertEquals("https://example.com/image.jpg", prizes.first().imageUrl)
    }

    @Test
    fun `a prize campaign coupon is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", campaignType = "prize"))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a mix match campaign coupon is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", campaignType = "mixmatch"))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a coupon without a campaign type is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", campaignType = null))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a game campaign type is matched irrespective of case`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", campaignType = "GAME"))

        assertEquals(1, AvailablePrize.fromCoupons(coupons, now).size)
    }

    @Test
    fun `a redeemed coupon is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", isRedeemed = true))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a coupon without an explicit redemption state is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", isRedeemed = null))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a member offer is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", campaignType = "memberOffer"))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `an expired coupon is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", expirationDate = "2026-11-01T00:00:00+02:00"))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a point-of-sale identifier does not disqualify a game coupon`() {
        val coupons = listOf(
            createCoupon(couponIdentifier = "v_1", campaignType = "game", posCouponId = "pos-1")
        )

        assertEquals(1, AvailablePrize.fromCoupons(coupons, now).size)
    }

    @Test
    fun `a game coupon with a point-of-sale identifier remains an available prize`() {
        val coupons = listOf(
            createCoupon(couponIdentifier = "v_1", campaignType = "game", posCouponId = "pos-1")
        )

        assertEquals(1, AvailablePrize.fromCoupons(coupons, now).size)
    }

    @Test
    fun `a coupon without a title is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", title = null))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `a coupon without a quantity is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", quantity = null))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `the pending prize is the most recently activated eligible coupon`() {
        val coupons = listOf(
            createCoupon(couponIdentifier = "v_old", activationTime = "2026-11-01T10:00:00Z"),
            createCoupon(couponIdentifier = "v_new", activationTime = "2026-11-10T10:00:00Z"),
            createCoupon(couponIdentifier = "v_middle", activationTime = "2026-11-05T10:00:00Z")
        )

        val pendingPrize = PendingPrize.fromCoupons(coupons, now)

        assertEquals("v_new", pendingPrize?.identifier)
        assertEquals("https://example.com/image.jpg", pendingPrize?.imageUrl)
    }

    @Test
    fun `the pending prize ignores a more recent non-game coupon`() {
        val coupons = listOf(
            createCoupon(couponIdentifier = "v_game", activationTime = "2026-11-01T10:00:00Z"),
            createCoupon(
                couponIdentifier = "v_promo",
                campaignType = "memberOffer",
                activationTime = "2026-11-10T10:00:00Z"
            )
        )

        val pendingPrize = PendingPrize.fromCoupons(coupons, now)

        assertEquals("v_game", pendingPrize?.identifier)
    }

    @Test
    fun `no pending prize is reported when no coupon qualifies`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", isRedeemed = true))

        assertNull(PendingPrize.fromCoupons(coupons, now))
    }

    @Test
    fun `the fallback title derives from the game URL`() {
        val title = WonPrizeFactory.extractTitle(
            "https://gameplay.profi.lobyco.net/2808-03092026-felix-fantastic-somon-85g"
        )

        assertEquals("Felix Fantastic Somon 85g", title)
    }

    @Test
    fun `the fallback title ignores the query string`() {
        val title = WonPrizeFactory.extractTitle(
            "https://gameplay.profi.lobyco.net/2808-03092026-cafea-braziliana?win=true&redirectUrl=x"
        )

        assertEquals("Cafea Braziliana", title)
    }

    @Test
    fun `the fallback prize derives its title and expiration from the game URL`() {
        val prize = WonPrizeFactory.build("https://gameplay.profi.lobyco.net/2808-03092026-cafea-braziliana", now = now)

        assertTrue(prize.wasDerivedFromFallback)
        assertEquals("Cafea Braziliana", prize.title)
        assertEquals(1, prize.quantity)
        assertNull(prize.imageUrl)
        assertEquals(now.plusDays(7), OffsetDateTime.parse(prize.expirationDate))
    }

    @Test
    fun `the prize identifier is always a GUID the server accepts`() {
        // The server validates the record identifier with Guid.TryParse, while coupon
        // identifiers look like v_13643_10079839, so a generated identifier is always used.
        val prize = WonPrizeFactory.build("https://gameplay.profi.lobyco.net/cafea", now = now)

        assertTrue(isRecordablePrizeIdentifier(prize.identifier))
        assertTrue(isRecordablePrizeIdentifier(WonPrizeFactory.build("x", now = now).identifier))
    }

    @Test
    fun `the pending coupon supplies the title and expiration when present`() {
        val pendingPrize = AvailablePrize(
            identifier = "v_13643_10079839",
            title = "Nescafe 200 g",
            expirationDate = "2026-11-20T22:59:00+02:00",
            quantity = 2,
            imageUrl = "https://example.com/image.jpg"
        )

        val prize = WonPrizeFactory.build("https://gameplay.profi.lobyco.net/cafea", pendingPrize, now)

        assertEquals("Nescafe 200 g", prize.title)
        assertEquals("2026-11-20T22:59:00+02:00", prize.expirationDate)
        assertEquals(2, prize.quantity)
        assertEquals("https://example.com/image.jpg", prize.imageUrl)
        assertFalse(prize.wasDerivedFromFallback)
        assertTrue(isRecordablePrizeIdentifier(prize.identifier))
    }

    @Test
    fun `a coupon identifier is not valid as a record identifier`() {
        // Documents why the coupon identifier cannot be submitted as a prize record identifier.
        assertFalse(isRecordablePrizeIdentifier("v_13643_10079839"))
        assertFalse(isRecordablePrizeIdentifier(""))
        assertFalse(isRecordablePrizeIdentifier("not-a-guid"))
    }

    @Test
    fun `a GUID identifier is valid as a record identifier`() {
        assertTrue(isRecordablePrizeIdentifier(GUID_IDENTIFIER))
    }

    private fun createCoupon(
        couponIdentifier: String,
        campaignType: String? = "game",
        title: String? = "Nescafe 200 g",
        expirationDate: String? = "2026-11-20T22:59:00+02:00",
        quantity: Int? = 1,
        posCouponId: String? = null,
        isRedeemed: Boolean? = false,
        activationTime: String = "2026-11-01T10:00:00Z",
        imageUrl: String? = "https://example.com/image.jpg"
    ): Coupon = Coupon(
        couponId = couponIdentifier,
        campaignType = campaignType,
        campaignContent = title?.let { CampaignContent(title = it, imageUrl = imageUrl) },
        activationTime = activationTime,
        expirationDate = expirationDate,
        redemptionLimit = quantity,
        posCouponId = posCouponId,
        isRedeemed = isRedeemed
    )

    private companion object {
        const val GUID_IDENTIFIER = "550e8400-e29b-41d4-a716-446655440000"
    }
}