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
 * Whether a prize record identifier is a GUID and therefore accepted by the bot server.
 *
 * The reference `play_game` invents an identifier with `uuid4` when it records a win, while the
 * reconciliation path forwards the identifier that the coupons endpoint reported, which has the
 * form `v_13643_10079839`. The server validates a recorded identifier and rejects anything that is
 * not a GUID; a device run recorded the rejection
 * `The prize identifier 'v_13643_10079839' is not a valid GUID.`. The two identifier namespaces
 * therefore never overlap, so reconciliation cannot match a coupon against a stored prize.
 *
 * @param prizeIdentifier The identifier that a prize record would carry.
 * @return `true` when the identifier is acceptable.
 */
fun isRecordablePrizeIdentifier(prizeIdentifier: String): Boolean =
    runCatching { UUID.fromString(prizeIdentifier) }.isSuccess

/**
 * Builds the prize record that is submitted to the bot server for a won game.
 *
 * This reproduces the reference `play_game` behaviour:
 * - the identifier is always a fresh `uuid4`, because the server rejects anything that is not a
 *   GUID and a coupon identifier therefore cannot be used;
 * - the title and expiration date come from the most recently activated coupon when one exists,
 *   and are otherwise derived from the game URL with an expiration seven days ahead.
 *
 * Only this path records a prize that the server will accept, so it is the only path that may
 * reach `POST /Prizes`.
 */
object WonPrizeFactory {

    private const val EXPIRATION_DAYS = 7L
    private const val DEFAULT_QUANTITY = 1

    /**
     * Builds the prize record for a won game.
     *
     * @param gameUrl The game URL, whose last path segment carries the prize title.
     * @param pendingPrize The most recently activated coupon, used for the title and expiration
     * date when present.
     * @param now The reference time.
     * @return The prize record.
     */
    fun build(
        gameUrl: String,
        pendingPrize: AvailablePrize? = null,
        now: OffsetDateTime = OffsetDateTime.now()
    ): PrizeRecord {
        val title = pendingPrize?.title?.takeIf { it.isNotBlank() } ?: extractTitle(gameUrl)
        val expirationDate = pendingPrize
            ?.expirationDate
            ?.takeIf { it.isNotBlank() }
            ?: now.plusDays(EXPIRATION_DAYS).toString()

        return PrizeRecord(
            identifier = UUID.randomUUID().toString(),
            title = title,
            expirationDate = expirationDate,
            quantity = pendingPrize?.quantity ?: DEFAULT_QUANTITY,
            wasDerivedFromFallback = pendingPrize == null
        )
    }

    /**
     * Builds a prize record when the coupon lookup does not find the won prize.
     *
     * @param gameUrl The game URL, whose last path segment carries the prize title.
     * @param now The reference time.
     * @return The prize record.
     */
    fun build(gameUrl: String, now: OffsetDateTime = OffsetDateTime.now()): PrizeRecord =
        build(gameUrl = gameUrl, pendingPrize = null, now = now)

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