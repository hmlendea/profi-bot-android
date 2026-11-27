package ro.nucilandia.profi.bot

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps the scrollable content of a screen clear of the system bars and of the keyboard.
 *
 * The application targets a platform version that lays every window out behind the status bar and
 * the navigation bar, so each content root has to reserve that space itself. Without the
 * reservation the last controls of a screen are drawn underneath the navigation bar and the first
 * ones underneath the status bar.
 */
object SystemBarPadding {

    /**
     * Pads the view by the system bar insets and by the keyboard inset, on top of its own padding.
     *
     * The keyboard inset is reserved only while the keyboard is visible, and it never shrinks the
     * bottom reservation, so the last controls stay reachable either way.
     *
     * @param root The scrollable content root of the screen.
     * @param includeTopInset Whether the status bar inset is applied. A screen that already shows
     * an action bar in that area leaves it out and reserves only the sides and the bottom.
     */
    fun applyTo(root: View, includeTopInset: Boolean = true) {
        val initialLeft = root.paddingLeft
        val initialTop = root.paddingTop
        val initialRight = root.paddingRight
        val initialBottom = root.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val keyboardBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom

            view.setPadding(
                initialLeft + systemBars.left,
                initialTop + if (includeTopInset) systemBars.top else 0,
                initialRight + systemBars.right,
                initialBottom + maxOf(systemBars.bottom, keyboardBottom)
            )

            windowInsets
        }

        ViewCompat.requestApplyInsets(root)
    }
}