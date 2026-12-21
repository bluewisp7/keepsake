package app.keepsake.gallery

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screenshots must always work in the app. This is a decision, not an oversight. */
class ScreenshotsAllowedTest {

    @Test
    fun `no source blocks screenshots`() {
        val sources = File("src/main").walk()
            .filter { it.extension in setOf("kt", "java", "xml") }
            .toList()
        assertTrue("no sources found", sources.isNotEmpty())

        val blocking = Regex("FLAG_SECURE|SecureFlagPolicy\\.SecureOn|\\bsetSecure\\(")
        val offenders = sources.filter { blocking.containsMatchIn(it.readText()) }.map { it.name }

        assertEquals(emptyList<String>(), offenders)
    }
}
