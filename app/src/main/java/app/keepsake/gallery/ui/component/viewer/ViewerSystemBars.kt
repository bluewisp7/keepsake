package app.keepsake.gallery.ui.component.viewer

import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Project: Keepsake
 * File: ViewerSystemBars
 *
 * Window tweaks while the viewer is open: black bars with light icons, immersive mode while the
 * viewer's own bars are hidden, and keep-screen-on while a video plays. Everything is restored
 * when the viewer closes.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Black status/navigation bars with light icons while the viewer is shown, restoring
 * the app's own bar styling on exit. From API 35 the window bar colours are ignored (edge-to-edge is
 * enforced) and the window background shows behind the bars, so that turns black too.
 */
@Suppress("DEPRECATION")
@Composable
fun ViewerDarkSystemBarsEffect() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        val previousBackground = window.decorView.background
        val previousStatusBarColor = window.statusBarColor
        val previousNavigationBarColor = window.navigationBarColor
        val previousLightStatusBars = insetsController.isAppearanceLightStatusBars
        val previousLightNavigationBars = insetsController.isAppearanceLightNavigationBars

        window.setBackgroundDrawable(ColorDrawable(Color.Black.toArgb()))
        window.statusBarColor = Color.Black.toArgb()
        window.navigationBarColor = Color.Black.toArgb()
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        onDispose {
            window.setBackgroundDrawable(previousBackground)
            window.statusBarColor = previousStatusBarColor
            window.navigationBarColor = previousNavigationBarColor
            insetsController.isAppearanceLightStatusBars = previousLightStatusBars
            insetsController.isAppearanceLightNavigationBars = previousLightNavigationBars
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** Hides the status and navigation bars together with the viewer's own bars (a swipe peeks them). */
@Composable
fun ViewerImmersiveEffect(areBarsVisible: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, areBarsVisible) {
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (areBarsVisible) {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
}

/** Keeps the screen on while a video is the page in view, like a video player would. */
@Composable
fun ViewerKeepScreenOnEffect(isEnabled: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, isEnabled) {
        if (isEnabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (isEnabled) {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}
