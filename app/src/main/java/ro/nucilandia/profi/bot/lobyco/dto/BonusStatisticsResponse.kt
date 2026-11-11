package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /bonus/mobile-app/v1/statistics`.
 */
data class BonusStatisticsResponse(
    @SerializedName("totalAmount") val totalAmount: MonetaryValue? = null
)
