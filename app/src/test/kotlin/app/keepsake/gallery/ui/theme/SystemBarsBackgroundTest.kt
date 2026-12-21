package app.keepsake.gallery.ui.theme

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.viewer.ViewerDarkSystemBarsEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class SystemBarsTestActivity : AppCompatActivity() {
    var isDark by mutableStateOf(true)
    var isViewerOpen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Keepsake)
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme(darkTheme = isDark) {
                if (isViewerOpen) ViewerDarkSystemBarsEffect()
            }
        }
    }
}

/** SDK 34 draws the window bar colours, SDK 35 ignores them and shows the window background there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 35], application = Application::class)
@Suppress("DEPRECATION")
class SystemBarsBackgroundTest {

    private val activity = Robolectric.buildActivity(SystemBarsTestActivity::class.java).setup().get()

    private fun assertBars(background: Int, darkIcons: Boolean) {
        shadowOf(Looper.getMainLooper()).idle()
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals(background, (window.decorView.background as ColorDrawable).color)
        assertEquals(darkIcons, insetsController.isAppearanceLightStatusBars)
        assertEquals(darkIcons, insetsController.isAppearanceLightNavigationBars)
        assertFalse(window.isNavigationBarContrastEnforced)
        val isBarColorIgnored = android.os.Build.VERSION.SDK_INT >= 35
        assertEquals(if (isBarColorIgnored) Color.TRANSPARENT else background, window.statusBarColor)
    }

    @Test
    fun `the bars follow the theme`() {
        assertBars(Color.BLACK, darkIcons = false)
        activity.isDark = false
        assertBars(Color.WHITE, darkIcons = true)
    }

    @Test
    fun `the viewer turns the bars black and gives the theme's back`() {
        activity.isDark = false
        assertBars(Color.WHITE, darkIcons = true)
        activity.isViewerOpen = true
        assertBars(Color.BLACK, darkIcons = false)
        activity.isViewerOpen = false
        assertBars(Color.WHITE, darkIcons = true)
    }
}
