package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /Prizes/available` and `POST /Prizes/report-available`.
 */
data class GetAvailablePrizesResponse(
    @SerializedName("accountId") val accountId: String? = null,
    @SerializedName("availablePrizeIds") val availablePrizeIds: List<String> = emptyList(),
    @SerializedName("count") val count: Int = 0,
    @SerializedName("updatedCount") val updatedCount: Int = 0
)
