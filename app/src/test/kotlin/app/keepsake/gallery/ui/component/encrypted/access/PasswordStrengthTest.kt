package app.keepsake.gallery.ui.component.encrypted.access

import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordStrengthTest {

    private fun assertStrength(expected: PasswordStrength, vararg passwords: String) =
        passwords.forEach { assertEquals(it, expected, PasswordStrength.of(it)) }

    @Test fun `short passwords, counted as seen`() {
        assertStrength(PasswordStrength.TOO_SHORT, "", "1234567", "Xk7!qZw", "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00")
    }

    @Test fun `digits, repeats and runs are weak however long`() {
        assertStrength(PasswordStrength.WEAK, "19840317", "583920174658", "aaaaaaaaaaaaaaaa", "abcdefghijklmnop", "abababababababab")
    }

    @Test fun `mixed passwords are fair, long ones good`() {
        assertStrength(PasswordStrength.FAIR, "Xk7!qZw2", "horsecup")
        assertStrength(PasswordStrength.GOOD, "correct horse battery", "Xk7!qZw2mPe9")
    }
}
