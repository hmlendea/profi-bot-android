package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Bot server error payload returned through the exception-handling middleware.
 *
 * The `code` value is interpreted by `ApiException`, which owns the code comparison and the
 * distinction between a rejected credential and an ordinary request failure.
 */
data class BotServerErrorResponse(
    @SerializedName("success") val isSuccessful: Boolean = false,
    @SerializedName("message") val message: String? = null,
    @SerializedName("code") val code: String? = null
)
