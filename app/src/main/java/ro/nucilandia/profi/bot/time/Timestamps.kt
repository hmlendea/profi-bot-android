package ro.nucilandia.profi.bot.time

import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Timestamp formats shared by the bot server and Lobyco integrations.
 *
 * The bot server parses the `X-Timestamp` header, check-in timestamps, and prize timestamps with
 * the invariant culture using the `yyyy-MM-dd HH:mm zzz` pattern, and parses prize expiration
 * dates as round-trip ISO timestamps.
 */
object Timestamps {

    private const val BOT_SERVER_PATTERN = "yyyy-MM-dd HH:mm Z"

    /**
     * Formats the current time the way the bot server parses request timestamps.
     *
     * @return The timestamp text, for example `2026-11-11 18:58 +0200`.
     */
    fun now(): String = SimpleDateFormat(BOT_SERVER_PATTERN, Locale.US).format(Date())
}