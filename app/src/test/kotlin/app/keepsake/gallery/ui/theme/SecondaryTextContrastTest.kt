package app.keepsake.gallery.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondaryTextContrastTest {

    private fun contrast(first: Color, second: Color): Float {
        val lighter = maxOf(first.luminance(), second.luminance())
        val darker = minOf(first.luminance(), second.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun assertReadableOnEveryNeutral(scheme: ColorScheme) {
        val containers = mapOf(
            "background" to scheme.background,
            "surfaceContainerLow" to scheme.surfaceContainerLow,
            "surfaceContainer" to scheme.surfaceContainer,
            "surfaceContainerHigh" to scheme.surfaceContainerHigh,
            "surfaceContainerHighest" to scheme.surfaceContainerHighest,
        )
        containers.forEach { (name, container) ->
            val ratio = contrast(scheme.onSurfaceVariant, container)
            assertTrue("$name: $ratio is below 4.5", ratio >= 4.5f)
        }
    }

    @Test
    fun `secondary text is readable in the light theme`() =
        assertReadableOnEveryNeutral(lightColorScheme().withLightNeutrals())

    @Test
    fun `secondary text is readable in the dark theme`() =
        assertReadableOnEveryNeutral(darkColorScheme().withDarkNeutrals())
}
