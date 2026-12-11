package ro.nucilandia.profi.bot.theme

/**
 * How the application chooses between its light and its dark presentation.
 *
 * The reference project follows the system-wide setting only, while this application also lets
 * the user pin one presentation regardless of the system setting, which is why the mode is a
 * persisted and independently testable value.
 */
enum class ThemeMode {
    /** Follows the system-wide dark theme setting, which is the default. */
    System,

    /** Always uses the light presentation, regardless of the system-wide setting. */
    Light,

    /** Always uses the dark presentation, regardless of the system-wide setting. */
    Dark;

    companion object {
        /**
         * Resolves a stored theme mode name.
         *
         * An unknown name, including one from a version that no longer exists, resolves to the
         * default rather than failing, so an unreadable setting does not stop the application.
         *
         * @param storedName The persisted name.
         * @return The theme mode, never `null`.
         */
        fun fromStoredName(storedName: String?): ThemeMode =
            entries.firstOrNull { themeMode -> themeMode.name == storedName } ?: System
    }
}
