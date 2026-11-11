package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.lobyco.dto.CampaignContent
import ro.nucilandia.profi.bot.lobyco.dto.Coupon
import ro.nucilandia.profi.bot.loyalty.AvailablePrize
import ro.nucilandia.profi.bot.loyalty.FallbackPrizeFactory
import ro.nucilandia.profi.bot.loyalty.PendingPrize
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
    fun `a point-of-sale coupon of a non-game campaign is not an available prize`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", posCouponId = "pos-1"))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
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
    }

    @Test
    fun `no pending prize is reported when no coupon qualifies`() {
        val coupons = listOf(createCoupon(couponIdentifier = "v_1", isRedeemed = true))

        assertNull(PendingPrize.fromCoupons(coupons, now))
    }

    @Test
    fun `the fallback title derives from the game URL`() {
        val title = FallbackPrizeFactory.extractTitle(
            "https://gameplay.profi.lobyco.net/2808-03092026-felix-fantastic-somon-85g"
        )

        assertEquals("Felix Fantastic Somon 85g", title)
    }

    @Test
    fun `the fallback title ignores the query string`() {
        val title = FallbackPrizeFactory.extractTitle(
            "https://gameplay.profi.lobyco.net/2808-03092026-cafea-braziliana?win=true&redirectUrl=x"
        )

        assertEquals("Cafea Braziliana", title)
    }

    @Test
    fun `the fallback prize expires seven days after the win`() {
        val prize = FallbackPrizeFactory.build("https://gameplay.profi.lobyco.net/cafea", now)

        assertTrue(prize.wasDerivedFromFallback)
        assertEquals(1, prize.quantity)
        assertEquals(now.plusDays(7), OffsetDateTime.parse(prize.expirationDate))
    }

    private fun createCoupon(
        couponIdentifier: String,
        campaignType: String? = "prize",
        title: String? = "Nescafe 200 g",
        expirationDate: String? = "2026-11-20T22:59:00+02:00",
        quantity: Int? = 1,
        posCouponId: String? = null,
        isRedeemed: Boolean? = false,
        activationTime: String = "2026-11-01T10:00:00Z"
    ): Coupon = Coupon(
        couponId = couponIdentifier,
        campaignType = campaignType,
        campaignContent = title?.let { CampaignContent(title = it) },
        activationTime = activationTime,
        expirationDate = expirationDate,
        redemptionLimit = quantity,
        posCouponId = posCouponId,
        isRedeemed = isRedeemed
    )
}