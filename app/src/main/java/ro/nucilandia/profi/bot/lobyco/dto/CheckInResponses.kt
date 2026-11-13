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
        get() = buildResponseText(message, messageTitle, messageBody)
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
        get() = buildResponseText(message, messageTitle, messageBody)
}

/**
 * Joins the three message fields of a check-in response into the text that the bot server stores.
 *
 * The reference client interpolates the fields unconditionally, which is why a field the server
 * omitted is stored as the literal text `None`. A missing field is rendered as an empty string
 * here, so a partial response reads `PaymentLocation has been locked by another member` instead of
 * `PaymentLocation has been locked by another member / null / null`, while a complete response is
 * unchanged.
 *
 * @param message The message field.
 * @param messageTitle The message title field.
 * @param messageBody The message body field.
 * @return The joined response text.
 */
private fun buildResponseText(
    message: String?,
    messageTitle: String?,
    messageBody: String?
): String = listOf(message, messageTitle, messageBody)
    .joinToString(" / ") { field -> field.orEmpty() }
