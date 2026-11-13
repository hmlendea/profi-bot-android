package ro.nucilandia.profi.bot.loyalty

import ro.nucilandia.profi.bot.lobyco.dto.Coupon
import java.time.OffsetDateTime
import java.util.UUID
/**
 * A prize that is still available to an account.
 *
 * @param identifier Identifier of the prize coupon.
 * @param title Display title of the prize.
 * @param expirationDate Expiration date as a round-trip ISO timestamp.
 * @param quantity Number of items in the prize.
 */
data class AvailablePrize(
    val identifier: String,
    val title: String,
    val expirationDate: String,
    val quantity: Int
) {
    companion object {
        private const val GAME_CAMPAIGN_TYPE = "game"
        private const val MEMBER_OFFER_CAMPAIGN_TYPE = "memberOffer"
        private const val MEMBER_OFFER_CAMPAIGN_TYPE_ALTERNATIVE = "member-offer"
        private const val PRIZE_CAMPAIGN_KEYWORD = "prize"
        private const val MIX_AND_MATCH_CAMPAIGN_KEYWORD = "mixmatch"

        /**
         * Selects the coupons that represent prizes still available to the member.
         *
         * The reference client excludes redeemed coupons, coupons without a title, member
         * offers, expired coupons, and point-of-sale coupons that are not game prizes.
         *
         * @param coupons The coupons returned by the coupons endpoint.
         * @param now The reference time used to discard expired coupons.
         * @return The available prizes.
         */
        fun fromCoupons(
            coupons: List<Coupon>,
            now: OffsetDateTime = OffsetDateTime.now()
        ): List<AvailablePrize> = coupons.mapNotNull { coupon -> fromCoupon(coupon, now) }

        private fun fromCoupon(coupon: Coupon, now: OffsetDateTime): AvailablePrize? {
            // Only coupons explicitly reported as not redeemed are outstanding prizes.
            if (coupon.isRedeemed != false) {
                return null
            }

            val title = coupon.campaignContent?.title?.takeIf { it.isNotBlank() } ?: return null
            val couponIdentifier = coupon.couponId?.takeIf { it.isNotBlank() } ?: return null
            val expirationDate = coupon.expirationDate?.takeIf { it.isNotBlank() } ?: return null
            val quantity = coupon.redemptionLimit ?: return null

            if (!isPrizeCampaign(coupon, title)) {
                return null
            }

            if (!isNotExpired(expirationDate, now)) {
                return null
            }

            return AvailablePrize(
                identifier = couponIdentifier,
                title = title,
                expirationDate = expirationDate,
                quantity = quantity
            )
        }

        private fun isPrizeCampaign(coupon: Coupon, title: String): Boolean {
            val campaignType = coupon.campaignType.orEmpty()

            if (campaignType == MEMBER_OFFER_CAMPAIGN_TYPE ||
                campaignType == MEMBER_OFFER_CAMPAIGN_TYPE_ALTERNATIVE
            ) {
                return false
            }

            val isLaunchableCampaign = campaignType.isBlank() ||
                campaignType.equals(GAME_CAMPAIGN_TYPE, ignoreCase = true) ||
                campaignType.contains(PRIZE_CAMPAIGN_KEYWORD, ignoreCase = true) ||
                campaignType.contains(MIX_AND_MATCH_CAMPAIGN_KEYWORD, ignoreCase = true)

            if (!isLaunchableCampaign) {
                return false
            }

            if (!campaignType.equals(GAME_CAMPAIGN_TYPE, ignoreCase = true) &&
                !coupon.posCouponId.isNullOrBlank()
            ) {
                return false
            }

            return title.isNotBlank()
        }

        private fun isNotExpired(expirationDate: String, now: OffsetDateTime): Boolean =
            runCatching { OffsetDateTime.parse(expirationDate) }
                .map { expiration -> expiration.isAfter(now) }
                .getOrDefault(false)
    }
}

/**
 * Selects the most recently activated prize that has not yet been redeemed.
 *
 * The reference client inspects the coupons after a won game and picks the coupon with the
 * latest activation time that still carries an identifier, an expiration date, and a quantity.
 */
object PendingPrize {

    /**
     * Selects the pending prize from the coupons.
     *
     * @param coupons The coupons returned by the coupons endpoint.
     * @param now The reference time.
     * @return The pending prize, or `null` when no coupon qualifies.
     */
    fun fromCoupons(coupons: List<Coupon>, now: OffsetDateTime = OffsetDateTime.now()): AvailablePrize? {
        var selectedPrize: AvailablePrize? = null
        var latestActivationTime = ""

        for (coupon in coupons) {
            if (coupon.isRedeemed != false) {
                continue
            }

            val title = coupon.campaignContent?.title?.takeIf { it.isNotBlank() } ?: continue
            val couponIdentifier = coupon.couponId?.takeIf { it.isNotBlank() } ?: continue
            val expirationDate = coupon.expirationDate?.takeIf { it.isNotBlank() } ?: continue
            val quantity = coupon.redemptionLimit ?: continue
            val activationTime = coupon.activationTime.orEmpty()

            if (activationTime < latestActivationTime) {
                continue
            }

            if (!isNotExpired(expirationDate, now)) {
                continue
            }

            selectedPrize = AvailablePrize(
                identifier = couponIdentifier,
                title = title,
                expirationDate = expirationDate,
                quantity = quantity
            )
            latestActivationTime = activationTime
        }

        return selectedPrize
    }

    private fun isNotExpired(expirationDate: String, now: OffsetDateTime): Boolean =
        runCatching { OffsetDateTime.parse(expirationDate) }
            .map { expiration -> expiration.isAfter(now) }
            .getOrDefault(false)
}

/**
 * A prize record pending submission to the bot server.
 *
 * @param identifier Identifier of the prize coupon.
 * @param title Display title of the prize.
 * @param expirationDate Expiration date as a round-trip ISO timestamp.
 * @param quantity Number of items in the prize.
 * @param wasDerivedFromFallback Whether the record was built from the game URL because the
 * coupon could not be found.
 */
data class PrizeRecord(
    val identifier: String,
    val title: String,
    val expirationDate: String,
    val quantity: Int,
    val wasDerivedFromFallback: Boolean = false
)

/**
 * Whether a prize identifier is accepted by the bot server.
 *
 * The server validates every recorded prize identifier as a GUID and rejects the prize
 * otherwise, while the coupon identifiers returned by the Profi coupons endpoint are not GUIDs.
 * Prize identifiers are therefore checked before a request is attempted.
 */
fun isRecordablePrizeIdentifier(prizeIdentifier: String): Boolean =
    runCatching { UUID.fromString(prizeIdentifier) }.isSuccess

/**
 * Builds a prize record when the coupon lookup does not find the won prize.
 *
 * The server validates the prize identifier as a GUID and discards the prize otherwise, so a
 * fallback record is created only from an identifier that is already a GUID. The reference
 * client instead invents a random identifier, which the server rejects, so that behaviour is
 * deliberately not reproduced.
 */
object FallbackPrizeFactory {

    private const val EXPIRATION_DAYS = 7L
    private const val UNKNOWN_PRIZE_TITLE = "Unknown prize"

    /**
     * Builds a fallback prize record for a prize that the server already knows about.
     *
     * @param prizeIdentifier The prize identifier, which must be a GUID.
     * @param now The reference time.
     * @return The fallback prize record, or `null` when the identifier is not a GUID.
     */
    fun build(prizeIdentifier: String, now: OffsetDateTime = OffsetDateTime.now()): PrizeRecord? {
        val identifier = runCatching { UUID.fromString(prizeIdentifier) }.getOrNull()
            ?: return null

        return PrizeRecord(
            identifier = identifier.toString(),
            title = UNKNOWN_PRIZE_TITLE,
            expirationDate = now.plusDays(EXPIRATION_DAYS).toString(),
            quantity = FALLBACK_QUANTITY,
            wasDerivedFromFallback = true
        )
    }

    /**
     * Derives the prize title from a game URL.
     *
     * The last path segment is used, a leading numeric date prefix is removed, and the remaining
     * hyphen-separated words are capitalised.
     *
     * @param gameUrl The game URL.
     * @return The derived title.
     */
    fun extractTitle(gameUrl: String): String {
        val lastSegment = gameUrl
            .substringBefore('?')
            .trimEnd('/')
            .substringAfterLast('/')
        val withoutDatePrefix = DATE_PREFIX_PATTERN.replace(lastSegment, "")
        val words = withoutDatePrefix.split('-').filter { it.isNotBlank() }

        return words.joinToString(separator = " ") { word -> word.replaceFirstChar { it.uppercase() } }
    }

    private val DATE_PREFIX_PATTERN = Regex("^\\d+-\\d+-")
    private const val FALLBACK_QUANTITY = 1
}