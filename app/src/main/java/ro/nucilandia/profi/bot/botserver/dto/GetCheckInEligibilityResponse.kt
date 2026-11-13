package ro.nucilandia.profi.bot.botserver.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /CheckIns/eligibility`.
 */
data class GetCheckInEligibilityResponse(
    @SerializedName("eligibility") val eligibility: String = ""
) {
    companion object {
        /** The check-in may proceed. */
        const val ALLOWED = "Allowed"
    }

    /** Whether the server permits the check-in for the account, QR code, and IP address. */
    val isAllowed: Boolean
        get() = eligibility == ALLOWED
}
