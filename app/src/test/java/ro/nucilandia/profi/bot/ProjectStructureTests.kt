package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.checkin.AccountSelectionStrategy
import ro.nucilandia.profi.bot.network.ServerUrlValidator
import ro.nucilandia.profi.bot.theme.ThemeMode
import ro.nucilandia.profi.bot.time.Timestamps
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Verifies structural invariants of the production sources and resources.
 *
 * These checks read the project files directly, so a regression in a manifest, a string
 * resource, or a layout is caught by the unit test task without an emulator.
 */
class ProjectStructureTests {

    @Test
    fun `the manifest declares the three activities and the boot receiver`() {
        val manifest = projectFile("src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("LoginActivity"))
        assertTrue(manifest.contains("MainActivity"))
        assertTrue(manifest.contains("SettingsActivity"))
        assertTrue(manifest.contains("BootReceiver"))
        // The worker is registered by WorkManager rather than declared in the manifest.
        assertFalse(manifest.contains("CheckInWorker"))
        assertTrue(
            java.io.File(mainSourceRoot, "ro/nucilandia/profi/bot/scheduling/CheckInWorker.kt").isFile
        )
    }

    @Test
    fun `the manifest requests the documented permissions`() {
        val manifest = projectFile("src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue(manifest.contains("android.permission.RECEIVE_BOOT_COMPLETED"))
        assertTrue(manifest.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"))
    }

    @Test
    fun `the network security config permits cleartext for self-hosted servers`() {
        // Cleartext is permitted deliberately because self-hosted bot servers are often
        // reached over plain HTTP on a private network; the login form restricts the
        // entered URL to private hosts instead.
        val config = projectFile("src/main/res/xml/network_security_config.xml").readText()

        assertTrue(config.contains("cleartextTrafficPermitted=\"true\""))
    }

    @Test
    fun `credentials are excluded from backup`() {
        val extractionRules = projectFile("src/main/res/xml/data_extraction_rules.xml").readText()
        val backupRules = projectFile("src/main/res/xml/backup_rules.xml").readText()

        assertTrue(extractionRules.contains("sharedpref"))
        assertTrue(backupRules.contains("sharedpref"))
    }

    @Test
    fun `every layout referenced by an activity exists`() {
        val layoutNames = listOf("activity_login", "activity_main", "activity_settings")

        for (layoutName in layoutNames) {
            val layoutFile = projectFile("src/main/res/layout/$layoutName.xml")
            assertTrue("The layout $layoutName is missing.", layoutFile.isFile)
            assertTrue(layoutFile.readText().contains("LinearLayout") || layoutFile.readText().contains("ScrollView") || layoutFile.readText().contains("ConstraintLayout"))
        }
    }

    @Test
    fun `the English and Romanian string resources cover the same keys`() {
        val englishKeys = stringKeys(projectFile("src/main/res/values/strings.xml"))
        val romanianKeys = stringKeys(projectFile("src/main/res/values-ro/strings.xml"))

        assertEquals(
            "The Romanian strings diverge from the English strings.",
            englishKeys,
            romanianKeys
        )
        assertFalse(englishKeys.isEmpty())
        assertTrue(englishKeys.contains("app_name"))
    }

    @Test
    fun `every string resource referenced from Kotlin exists`() {
        val englishKeys = stringKeys(projectFile("src/main/res/values/strings.xml"))
        val referencedNames = Regex("R\\.string\\.([A-Za-z0-9_]+)")
            .findAll(mainSourceRoot.walkTopDown().filter { file -> file.extension == "kt" }
                .joinToString("\n") { file -> file.readText() })
            .map { match -> match.groupValues[1] }
            .toSet()

        val missing = referencedNames - englishKeys

        assertTrue("Missing string resources: $missing", missing.isEmpty())
        assertFalse(referencedNames.isEmpty())
    }

    @Test
    fun `every layout referenced from Kotlin exists`() {
        // android.R.layout.* names platform layouts; only the application layouts matter.
        val referencedLayouts = Regex("(?<!android\\.)R\\.layout\\.([A-Za-z0-9_]+)")
            .findAll(mainSourceRoot.walkTopDown().filter { file -> file.extension == "kt" }
                .joinToString("\n") { file -> file.readText() })
            .map { match -> match.groupValues[1] }
            .toSet()

        for (layoutName in referencedLayouts) {
            assertTrue(
                "The layout $layoutName is missing.",
                projectFile("src/main/res/layout/$layoutName.xml").isFile
            )
        }
        assertFalse(referencedLayouts.isEmpty())
    }

    @Test
    fun `server URL failure resources exist in both locales`() {
        for (failure in ServerUrlValidator.Failure.entries) {
            assertTrue(failure.messageResource != 0)
        }

        val englishKeys = stringKeys(projectFile("src/main/res/values/strings.xml"))

        for (key in listOf(
            "login_server_url_required",
            "login_server_url_malformed",
            "login_server_url_unsupported_scheme",
            "login_server_url_insecure",
            "login_server_url_not_a_base_url"
        )) {
            assertTrue("The string $key is missing.", englishKeys.contains(key))
        }
    }

    @Test
    fun `the account selection and theme spinner options exist`() {
        val strings = projectFile("src/main/res/values/strings.xml").readText()

        assertTrue(strings.contains("account_selection_options"))
        assertTrue(strings.contains("theme_mode_options"))
        assertEquals(2, AccountSelectionStrategy.entries.size)
        assertEquals(3, ThemeMode.entries.size)
    }

    @Test
    fun `the donation destination uses HTTPS`() {
        assertTrue(ProfiBotConstants.DONATION_URL.startsWith("https://"))
    }

    @Test
    fun `the timestamp pattern matches the server contract`() {
        val timestamp = Timestamps.now()
        val parsed = parseBotServerTimestamp(timestamp)

        assertNotNull(parsed)
        assertEquals(timestamp.substring(0, 16), parsed!!.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)))
    }

    @Test
    fun `a timestamp one minute later parses one minute later`() {
        val first = parseBotServerTimestamp("2026-11-11 18:58 +0200")!!
        val second = parseBotServerTimestamp("2026-11-11 18:59 +0200")!!

        assertEquals(60L, java.time.Duration.between(first, second).seconds)
    }

    @Test
    fun `the same instant in two offsets parses to the same instant`() {
        val bucharest = parseBotServerTimestamp("2026-11-11 18:58 +0200")!!
        val utc = parseBotServerTimestamp("2026-11-11 16:58 +0000")!!

        assertEquals(bucharest.toInstant(), utc.toInstant())
    }

    private fun stringKeys(file: java.io.File): Set<String> =
        Regex("name=\"([A-Za-z0-9_.]+)\"")
            .findAll(file.readText())
            .map { match -> match.groupValues[1] }
            .toSet()

    private fun parseBotServerTimestamp(value: String): OffsetDateTime? =
        runCatching {
            OffsetDateTime.parse(
                value.replaceFirst(" ", "T").replace(" ", ""),
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmZ", Locale.US)
            )
        }.getOrNull()

    private val mainSourceRoot: java.io.File
        get() = java.io.File(System.getProperty("user.dir"), "src/main/java")

    private fun projectFile(relativePath: String): java.io.File =
        java.io.File(System.getProperty("user.dir"), relativePath)
}
