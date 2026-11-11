package ro.nucilandia.profi.bot.lobyco.dto

import com.google.gson.annotations.SerializedName

/**
 * Response of `GET /payment/mobile-app/v1/checkin/code`.
 *
 * A successful scan returns the payment location, which is then polled through the state
 * endpoint. A rejected scan instead carries a message, a message title, and a message body.
 */
data class CheckInScanResponse(
    @SerializedName("paymentLocation") val paymentLocation: String? = null,
    @SerializedName("message") val message: String? = null,
    @SerializedName("messageTitle") val messageTitle: String? = null,
    @SerializedName("messageBody") val messageBody: String? = null
) {
    /** The response text recorded by the bot server. */
    val responseText: String
        get() = "$message / $messageTitle / $messageBody"
}

/**
 * Response of `GET /payment/mobile-app/v1/checkin/state`.
 */
data class CheckInStateResponse(
    @SerializedName("message") val message: String? = null,
    @SerializedName("messageTitle") val messageTitle: String? = null,
    @SerializedName("messageBody") val messageBody: String? = null
) {
    /** The response text recorded by the bot server. */
    val responseText: String
        get() = "$message / $messageTitle / $messageBody"
}
