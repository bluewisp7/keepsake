package app.keepsake.gallery.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the set through its getters, so a new icon is covered without listing it here. */
class KeepsakeIconsTest {

    private val iconsByProperty: Map<String, ImageVector> = KeepsakeIcons::class.java.methods
        .filter { it.returnType == ImageVector::class.java && it.parameterCount == 0 }
        .associate { it.name.removePrefix("get") to it.invoke(KeepsakeIcons) as ImageVector }

    @Test
    fun `every icon builds and draws something`() {
        assertTrue(iconsByProperty.isNotEmpty())
        iconsByProperty.forEach { (property, icon) ->
            assertTrue("$property is empty", icon.root.iterator().hasNext())
        }
    }

    @Test
    fun `every icon is on the 24 grid`() {
        iconsByProperty.forEach { (property, icon) ->
            assertEquals(property, 24.dp, icon.defaultWidth)
            assertEquals(property, 24.dp, icon.defaultHeight)
            assertEquals(property, 24f, icon.viewportWidth)
            assertEquals(property, 24f, icon.viewportHeight)
        }
    }

    @Test
    fun `every icon has a unique name, that of its property`() {
        assertEquals(iconsByProperty.size, iconsByProperty.values.map { it.name }.toSet().size)
        iconsByProperty.forEach { (property, icon) -> assertEquals(property, icon.name) }
    }
}
