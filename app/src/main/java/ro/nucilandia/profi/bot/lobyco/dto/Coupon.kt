package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * A coupon returned by `GET /integration-product-price/mobile-app/v2/coupons`.
 *
 * The same model describes promotional prizes and game prizes. A coupon that carries a
 * `posCouponId` was created at a point of sale and is not an outstanding prize.
 */
data class Coupon(
    @SerializedName("couponId") val couponId: String? = null,
    @SerializedName("campaignId") val campaignId: String? = null,
    @SerializedName("campaignType") val campaignType: String? = null,
    @SerializedName("campaignContent") val campaignContent: CampaignContent? = null,
    @SerializedName("activationTime") val activationTime: String? = null,
    @SerializedName("validTo") val expirationDate: String? = null,
    @SerializedName("redemptionLimit") val redemptionLimit: Int? = null,
    @SerializedName("posCouponId") val posCouponId: String? = null,
    @SerializedName("isRedeemed") val isRedeemed: Boolean? = null,
    @SerializedName("isActivated") val isActivated: Boolean = false
)

/**
 * Localised content attached to a coupon.
 */
data class CampaignContent(
    @SerializedName("title") val title: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("imageUrl") val imageUrl: String? = null,
    @SerializedName("termsAndConditions") val termsAndConditions: String? = null
)
