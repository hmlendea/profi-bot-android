package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * The game returned by `GET /game/mobile-app/v1/games/current`.
 *
 * The endpoint returns a single game object, or HTTP 204 when no game is available today.
 */
data class Game(
    @SerializedName("gameId") val gameId: Long = 0,
    @SerializedName("gameType") val gameType: String? = null,
    @SerializedName("allowedAttempts") val allowedAttempts: Int = 0,
    @SerializedName("gameUrl") val gameUrl: String? = null
)

/**
 * Response of `POST /game/mobile-app/v1/games/{gameId}/start`.
 *
 * The returned URL carries the win flag and the redirect URL that completes the game.
 */
data class StartGameResponse(
    @SerializedName("gameUrl") val gameUrl: String? = null
)

/**
 * Response of `GET /member/mobile-app/v1/members`.
 */
data class MemberProfile(
    @SerializedName("memberId") val memberId: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("phone") val phone: String? = null
) {
    /** The personal name, or `null` when the profile has no name parts. */
    val personalName: String?
        get() {
            val nameParts = listOfNotNull(firstName, lastName).filter { it.isNotBlank() }

            return nameParts.takeIf { it.isNotEmpty() }?.joinToString(separator = " ")
        }
}
