package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `POST /api/web/v1/session?login_challenge=...`.
 */
data class LoginResponse(
    @SerializedName("redirectTo") val redirectTo: String? = null
)
