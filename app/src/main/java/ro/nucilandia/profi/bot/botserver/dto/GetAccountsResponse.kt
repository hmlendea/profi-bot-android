package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /Users/{username}/accounts`.
 */
data class GetAccountsResponse(
    @SerializedName("accounts") val accounts: List<BotServerAccount> = emptyList()
)
