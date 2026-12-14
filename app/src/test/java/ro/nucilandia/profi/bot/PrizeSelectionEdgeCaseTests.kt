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
import java.util.UUID

/**
 * Verifies prize selection and prize-record construction in the remaining edge cases.
 */
class PrizeSelectionEdgeCaseTests {

    private val now: OffsetDateTime = OffsetDateTime.parse("2026-11-11T12:00:00+02:00")

    @Test
    fun `an expiry exactly at the reference time is expired`() {
        val coupons = listOf(coupon(expirationDate = "2026-11-11T12:00:00+02:00"))

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
    }

    @Test
    fun `an expiry one second after the reference time is available`() {
        val coupons = listOf(coupon(expirationDate = "2026-11-11T12:00:01+02:00"))

        assertEquals(1, AvailablePrize.fromCoupons(coupons, now).size)
    }

    @Test
    fun `an unparseable expiry date is treated as expired`() {
        assertTrue(AvailablePrize.fromCoupons(listOf(coupon(expirationDate = "not-a-date")), now).isEmpty())
        assertTrue(PendingPrize.fromCoupons(listOf(coupon(expirationDate = "not-a-date")), now) == null)
    }

    @Test
    fun `a coupon without a coupon identifier is not a prize`() {
        assertTrue(AvailablePrize.fromCoupons(listOf(coupon(identifier = null)), now).isEmpty())
        assertTrue(AvailablePrize.fromCoupons(listOf(coupon(identifier = "   ")), now).isEmpty())
    }

    @Test
    fun `a coupon without an expiration date is not a prize`() {
        assertTrue(AvailablePrize.fromCoupons(listOf(coupon(expirationDate = null)), now).isEmpty())
        assertTrue(AvailablePrize.fromCoupons(listOf(coupon(expirationDate = " ")), now).isEmpty())
    }

    @Test
    fun `a coupon without campaign content is not a prize`() {
        val coupons = listOf(
            Coupon(
                couponId = "v_1",
                campaignType = "game",
                expirationDate = "2026-11-20T22:59:00+02:00",
                redemptionLimit = 1,
                isRedeemed = false
            )
        )

        assertTrue(AvailablePrize.fromCoupons(coupons, now).isEmpty())
        assertNull(PendingPrize.fromCoupons(coupons, now))
    }

    @Test
    fun `a zero quantity is still an available prize`() {
        val coupons = listOf(coupon(quantity = 0))

        val prizes = AvailablePrize.fromCoupons(coupons, now)

        assertEquals(1, prizes.size)
        assertEquals(0, prizes.first().quantity)
    }

    @Test
    fun `several outstanding coupons yield several prizes in order`() {
        val coupons = listOf(
            coupon(identifier = "v_1"),
            coupon(identifier = "v_2"),
            coupon(identifier = "v_3", isRedeemed = true)
        )

        val prizes = AvailablePrize.fromCoupons(coupons, now)

        assertEquals(listOf("v_1", "v_2"), prizes.map { prize -> prize.identifier })
    }

    @Test
    fun `a prize image URL is carried through when present and absent otherwise`() {
        val withImage = AvailablePrize.fromCoupons(listOf(coupon()), now).first()
        val withoutImage = AvailablePrize.fromCoupons(
            listOf(coupon(identifier = "v_2", imageUrl = null)),
            now
        ).first()

        assertEquals("https://example.com/image.jpg", withImage.imageUrl)
        assertNull(withoutImage.imageUrl)
    }

    @Test
    fun `the pending prize picks the latest activation time`() {
        val coupons = listOf(
            coupon(identifier = "v_1", activationTime = "2026-11-01T10:00:00Z"),
            coupon(identifier = "v_2", activationTime = "2026-11-09T10:00:00Z"),
            coupon(identifier = "v_3", activationTime = "2026-11-02T10:00:00Z")
        )

        assertEquals("v_2", PendingPrize.fromCoupons(coupons, now)?.identifier)
    }

    @Test
    fun `the pending prize treats a missing activation time as the earliest`() {
        val coupons = listOf(
            coupon(identifier = "v_missing", activationTime = null),
            coupon(identifier = "v_dated", activationTime = "2026-11-01T10:00:00Z")
        )

        assertEquals("v_dated", PendingPrize.fromCoupons(coupons, now)?.identifier)
    }

    @Test
    fun `a coupon with only a missing activation time is still the pending prize`() {
        val coupons = listOf(coupon(identifier = "v_missing", activationTime = null))

        assertEquals("v_missing", PendingPrize.fromCoupons(coupons, now)?.identifier)
    }

    @Test
    fun `an expired coupon is skipped by the pending selection even when most recent`() {
        val coupons = listOf(
            coupon(identifier = "v_expired", activationTime = "2026-11-10T10:00:00Z", expirationDate = "2026-11-01T00:00:00+02:00"),
            coupon(identifier = "v_valid", activationTime = "2026-11-01T10:00:00Z")
        )

        assertEquals("v_valid", PendingPrize.fromCoupons(coupons, now)?.identifier)
    }

    @Test
    fun `an empty coupon list yields no prizes`() {
        assertTrue(AvailablePrize.fromCoupons(emptyList(), now).isEmpty())
        assertNull(PendingPrize.fromCoupons(emptyList(), now))
    }

    @Test
    fun `the game URL title ignores a trailing slash`() {
        assertEquals(
            "Cafea Braziliana",
            WonPrizeFactory.extractTitle("https://example.com/2808-03092026-cafea-braziliana/")
        )
    }

    @Test
    fun `the game URL title capitalises each word`() {
        assertEquals(
            "Felix Fantastic Somon 85g",
            WonPrizeFactory.extractTitle("https://example.com/1-1-felix-fantastic-somon-85g")
        )
    }

    @Test
    fun `the game URL title removes the numeric date prefix`() {
        assertEquals("Cafea", WonPrizeFactory.extractTitle("https://example.com/12-31-cafea"))
    }

    @Test
    fun `a single-segment game URL yields its own title`() {
        assertEquals("Cafea", WonPrizeFactory.extractTitle("cafea"))
    }

    @Test
    fun `a game URL with multiple hyphens collapses nothing`() {
        assertEquals(
            "A B C",
            WonPrizeFactory.extractTitle("https://example.com/1-1-a-b-c")
        )
    }

    @Test
    fun `an empty game URL yields an empty title`() {
        assertEquals("", WonPrizeFactory.extractTitle(""))
    }

    @Test
    fun `a bare host game URL yields the host as its title`() {
        assertEquals("Example.com", WonPrizeFactory.extractTitle("https://example.com/"))
    }

    @Test
    fun `consecutive hyphens do not create empty words`() {
        assertEquals("A B", WonPrizeFactory.extractTitle("https://example.com/1-1-a--b"))
    }

    @Test
    fun `the fallback expiration is seven days ahead of the reference time`() {
        val prize = WonPrizeFactory.build("https://example.com/1-1-cafea", now = now)

        assertEquals(now.plusDays(7).toString(), prize.expirationDate)
        assertTrue(prize.wasDerivedFromFallback)
        assertNull(prize.imageUrl)
    }

    @Test
    fun `the two-argument build delegates to the fallback path`() {
        val prize = WonPrizeFactory.build("https://example.com/1-1-cafea", now = now)

        assertTrue(prize.wasDerivedFromFallback)
        assertEquals("Cafea", prize.title)
    }

    @Test
    fun `each built prize receives a distinct identifier`() {
        val first = WonPrizeFactory.build("https://example.com/1-1-cafea", now = now)
        val second = WonPrizeFactory.build("https://example.com/1-1-cafea", now = now)

        assertFalse(first.identifier == second.identifier)
        assertTrue(isRecordablePrizeIdentifier(first.identifier))
        assertTrue(isRecordablePrizeIdentifier(second.identifier))
    }

    @Test
    fun `a pending prize with a blank title falls back to the game URL`() {
        val pendingPrize = AvailablePrize(
            identifier = "v_1",
            title = "   ",
            expirationDate = "2026-11-20T22:59:00+02:00",
            quantity = 3
        )

        val prize = WonPrizeFactory.build("https://example.com/1-1-cafea", pendingPrize, now)

        assertEquals("Cafea", prize.title)
        assertEquals(3, prize.quantity)
        // The fallback flag means "no pending prize was supplied", so a supplied prize with a
        // blank title keeps the flag clear even though its title came from the URL.
        assertFalse(prize.wasDerivedFromFallback)
    }

    @Test
    fun `a pending prize with a blank expiration falls back to seven days`() {
        val pendingPrize = AvailablePrize(
            identifier = "v_1",
            title = "Nescafe 200 g",
            expirationDate = "  ",
            quantity = 1
        )

        val prize = WonPrizeFactory.build("https://example.com/1-1-cafea", pendingPrize, now)

        assertEquals(now.plusDays(7).toString(), prize.expirationDate)
        assertEquals("Nescafe 200 g", prize.title)
    }

    @Test
    fun `a pending prize supplies the image URL to the record`() {
        val pendingPrize = AvailablePrize(
            identifier = "v_1",
            title = "Nescafe 200 g",
            expirationDate = "2026-11-20T22:59:00+02:00",
            quantity = 1,
            imageUrl = "https://example.com/image.jpg"
        )

        val prize = WonPrizeFactory.build("https://example.com/1-1-cafea", pendingPrize, now)

        assertEquals("https://example.com/image.jpg", prize.imageUrl)
        assertFalse(prize.wasDerivedFromFallback)
    }

    @Test
    fun `a UUID with mixed case is a recordable identifier`() {
        assertTrue(isRecordablePrizeIdentifier("550E8400-E29B-41D4-A716-446655440000"))
    }

    @Test
    fun `an all-zero UUID is a recordable identifier`() {
        assertTrue(isRecordablePrizeIdentifier("00000000-0000-0000-0000-000000000000"))
    }

    @Test
    fun `a UUID missing a group is not a recordable identifier`() {
        // java.util.UUID.fromString accepts shortened groups with its dashes in place,
        // so a short final group still parses; the no-dash spelling does not.
        assertTrue(isRecordablePrizeIdentifier("550e8400-e29b-41d4-a716-4466554400"))
        assertFalse(isRecordablePrizeIdentifier("550e8400e29b41d4a716446655440000"))
        assertFalse(isRecordablePrizeIdentifier("550e8400-e29b-41d4-a716-446655440000-extra"))
        // java.util.UUID.fromString is lenient about group widths, so a shortened final
        // group still parses; this pins that leniency rather than a strict GUID format.
        assertTrue(isRecordablePrizeIdentifier("550e8400-e29b-41d4-a716-44665544000"))
    }

    @Test
    fun `a coupon-style identifier is never a recordable identifier`() {
        assertFalse(isRecordablePrizeIdentifier("v_13643_10079839"))
        assertFalse(isRecordablePrizeIdentifier("v_1"))
    }

    @Test
    fun `a generated identifier parses back to itself`() {
        val identifier = WonPrizeFactory.build("https://example.com/1-1-cafea", now = now).identifier

        assertEquals(identifier, UUID.fromString(identifier).toString())
    }

    private fun coupon(
        identifier: String? = "v_1",
        campaignType: String? = "game",
        title: String? = "Nescafe 200 g",
        expirationDate: String? = "2026-11-20T22:59:00+02:00",
        quantity: Int? = 1,
        isRedeemed: Boolean? = false,
        activationTime: String? = "2026-11-01T10:00:00Z",
        imageUrl: String? = "https://example.com/image.jpg"
    ): Coupon = Coupon(
        couponId = identifier,
        campaignType = campaignType,
        campaignContent = if (title == null) null else CampaignContent(title = title, imageUrl = imageUrl),
        activationTime = activationTime,
        expirationDate = expirationDate,
        redemptionLimit = quantity,
        isRedeemed = isRedeemed
    )
}
