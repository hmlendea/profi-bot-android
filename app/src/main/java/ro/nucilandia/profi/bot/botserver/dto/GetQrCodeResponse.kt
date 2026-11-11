package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /QR`.
 */
data class GetQrCodeResponse(
    @SerializedName("id") val identifier: String = "",
    @SerializedName("url") val url: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("storeName") val storeName: String? = null,
    @SerializedName("storeType") val storeType: String? = null,
    @SerializedName("enabled") val isEnabled: Boolean = false,
    @SerializedName("comment") val comment: String? = null
)
