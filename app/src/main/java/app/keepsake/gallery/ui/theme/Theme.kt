package app.keepsake.gallery.ui.theme

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat

@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // minSdk is 34, so dynamic color is always available
    val context = LocalContext.current
    // Accent roles stay dynamic; neutral roles are overridden with fixed iOS-like neutrals
    val colorScheme = if (darkTheme) {
        dynamicDarkColorScheme(context).withDarkNeutrals()
    } else {
        dynamicLightColorScheme(context).withLightNeutrals()
    }

    // before the content, so a screen that wants its own bars (the viewer) sets them after this
    SystemBarsBackgroundEffect(
        color = colorScheme.background,
        useDarkIcons = !darkTheme
    )

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = AppShapes,
        typography = AppTypography,
        content = content
    )
}

internal fun ColorScheme.withLightNeutrals(): ColorScheme = copy(
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF636366),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFF2F2F7),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFD1D1D6),
)

internal fun ColorScheme.withDarkNeutrals(): ColorScheme = copy(
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF98989D),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0E0E10),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF2C2C2E),
    outline = Color(0xFF48484A),
    outlineVariant = Color(0xFF38383A),
)

/**
 * Paints the area behind the status and navigation bars in the theme's background, with icons that
 * read on it. From API 35 the window bar colours are ignored (edge-to-edge is enforced) and the
 * window background shows there instead, so both are set. Keyed instead of re-applied on every
 * recomposition: it must not undo the black bars of an open viewer.
 */
@Suppress("DEPRECATION")
@Composable
private fun SystemBarsBackgroundEffect(color: Color, useDarkIcons: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, color, useDarkIcons) {
        val window = activity.window
        window.setBackgroundDrawable(ColorDrawable(color.toArgb()))
        window.statusBarColor = color.toArgb()
        window.navigationBarColor = color.toArgb()
        // with button navigation the system would otherwise lay a scrim over the background
        window.isNavigationBarContrastEnforced = false
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = useDarkIcons
        insetsController.isAppearanceLightNavigationBars = useDarkIcons
        onDispose { }
    }
}
