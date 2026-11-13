package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Account descriptor returned by the bot server.
 *
 * The collection response lists accounts under an `accounts` property and names the identifier
 * `id`, while the single-account response names it `accountId`. Both spellings are therefore
 * mapped, and [identifier] resolves whichever one the endpoint supplied.
 */
data class BotServerAccount(
    @SerializedName("id") val id: String? = null,
    @SerializedName("accountId") val accountId: String? = null,
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("phoneNumber") val phoneNumber: String? = null,
    @SerializedName("emailAddress") val emailAddress: String? = null,
    @SerializedName("password") val password: String = "",
    @SerializedName("name") val name: String? = null,
    @SerializedName("balance") val balance: Double = 0.0,
    @SerializedName("lifetimeBalance") val lifetimeBalance: Double = 0.0,
    @SerializedName("isEnabled") val isEnabled: Boolean = false,
    @SerializedName("availablePrizesCount") val availablePrizesCount: Int = 0,
    @SerializedName("successfulCheckInsToday") val successfulCheckInsToday: Int = 0,
    @SerializedName("lastSuccessfulCheckInTimestamp") val lastSuccessfulCheckInTimestamp: String? = null
) {
    /** The account identifier, whichever of the two transport spellings was supplied. */
    val identifier: String
        get() = id ?: accountId ?: ""

    /**
     * The login identifier used for the Lobyco identity provider.
     *
     * The server exposes an email address only for part of the accounts, so the phone number is
     * used as a fallback. Both are accepted by the identity provider.
     */
    val loginIdentifier: String?
        get() = emailAddress?.takeIf { it.isNotBlank() } ?: phoneNumber?.takeIf { it.isNotBlank() }
}
