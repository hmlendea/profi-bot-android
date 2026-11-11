package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /bonus/mobile-app/v1/account`.
 */
data class BonusAccountResponse(
    @SerializedName("availableBalance") val availableBalance: MonetaryValue? = null,
    @SerializedName("reservedBalance") val reservedBalance: MonetaryValue? = null,
    @SerializedName("expiringBalance") val expiringBalance: MonetaryValue? = null
)

/**
 * Currency amount returned by the bonus endpoints.
 */
data class MonetaryValue(
    @SerializedName("currency") val currency: String? = null,
    @SerializedName("value") val value: Double = 0.0
)
