package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /Users/{username}/accounts/next`.
 *
 * The server signs the response with the password of the selected account.
 */
data class GetNextAccountResponse(
    @SerializedName("account") val account: BotServerAccount? = null,
    @SerializedName("strategy") val strategy: String = "",
    @SerializedName("successfulCheckInsToday") val successfulCheckInsToday: Int = 0
)
