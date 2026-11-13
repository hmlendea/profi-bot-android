package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /integration-product-price/mobile-app/v2/coupons`.
 */
data class CouponsResponse(
    @SerializedName("coupons") val coupons: List<Coupon> = emptyList()
)
