package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * A collectible card returned by `GET /challenge/mobile-app/v3/cards`.
 */
data class CollectibleCard(
    @SerializedName("isActive") val isActive: Boolean = false,
    @SerializedName("cardId") val cardId: String? = null,
    @SerializedName("cardDetails") val cardDetails: CardDetails? = null
)

/**
 * Campaign details attached to a collectible card.
 */
data class CardDetails(
    @SerializedName("campaignId") val campaignId: String? = null,
    @SerializedName("activityId") val activityId: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("startDate") val startDate: String? = null,
    @SerializedName("endDate") val endDate: String? = null
)

/**
 * Response of `PUT /challenge/mobile-app/v3/cards/{activityId}/activate`.
 */
data class CardActivationResponse(
    @SerializedName("isActive") val isActive: Boolean = false
)
