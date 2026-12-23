package ro.nucilandia.profibot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /Users/{username}/settings`.
 */
data class GetUserSettingsResponse(
    @SerializedName("intervalMinutes") val intervalMinutes: Int = 10,
    @SerializedName("jitterMinutes") val jitterMinutes: Int = 3,
    @SerializedName("mobileDataOnly") val mobileDataOnly: Boolean = false,
    @SerializedName("accountSelectionStrategy") val accountSelectionStrategy: String = "Random",
    @SerializedName("localisation") val localisation: String = "ro"
)
