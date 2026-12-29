package app.keepsake.gallery.ui.component.encrypted.access

import app.keepsake.gallery.data.encrypted.EncryptedKeyFile
import java.util.Arrays
import kotlin.math.abs

/**
 * Project: Keepsake
 * File: PasswordStrength
 *
 * Advice while choosing a password for the encrypted folders. Only [TOO_SHORT] stops anyone: a
 * rough guess like this must not refuse a password. Pure, no Android.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
enum class PasswordStrength {
    TOO_SHORT, WEAK, FAIR, GOOD;

    companion object {
        private const val GOOD_LENGTH = 12
        private const val MIN_DIFFERENT_CHARACTERS = 5
        private const val MIN_JUMPS = 4

        fun of(password: CharSequence): PasswordStrength {
            // "aaaa", "1234" and "4321" hardly add anything to guess
            val jumps = (1 until password.length).count { abs(password[it] - password[it - 1]) > 1 }
            return when {
                !isLongEnough(password) -> TOO_SHORT
                password.all { it.isDigit() } -> WEAK
                password.toSet().size < MIN_DIFFERENT_CHARACTERS || jumps < MIN_JUMPS -> WEAK
                password.length < GOOD_LENGTH -> FAIR
                else -> GOOD
            }
        }

        private fun isLongEnough(password: CharSequence): Boolean {
            val characters = password.toCharArrayCopy()
            return EncryptedKeyFile.isValidPassword(characters).also { Arrays.fill(characters, '\u0000') }
        }
    }
}

/** A copy that can be wiped, without a String in between. */
internal fun CharSequence.toCharArrayCopy(): CharArray = CharArray(length) { this[it] }
