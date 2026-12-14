package ro.nucilandia.profi.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.nucilandia.profi.bot.theme.ThemeApplier
import ro.nucilandia.profi.bot.theme.ThemeMode

/**
 * Verifies that theme application does not crash under the unit-test stubs.
 *
 * AppCompatDelegate is a stub on the JVM, so with return-default-values this only proves the
 * mapping code path executes for every mode without throwing.
 */
class ThemeApplierTests {

    @Test
    fun `applying every theme mode does not throw`() {
        for (themeMode in ThemeMode.entries) {
            ThemeApplier.apply(themeMode)
        }
    }

    @Test
    fun `applying the system theme mode does not throw`() {
        ThemeApplier.apply(ThemeMode.System)
    }

    @Test
    fun `the avalanche of modes is repeatable`() {
        ThemeApplier.apply(ThemeMode.Dark)
        ThemeApplier.apply(ThemeMode.Light)

        assertTrue(true)
    }
}
