package app.keepsake.gallery.data.security.biometric

/**
 * Project: Keepsake
 * File: null.java
 * <p>

 * <p>
 * <p>
 * <p>
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

sealed class BiometricAuthResult {
    object Success : BiometricAuthResult()
    data class Error(val errorCode: Int, val message: String) : BiometricAuthResult()
    object NotAvailable : BiometricAuthResult()
    object NotEnrolled : BiometricAuthResult()
    object Canceled : BiometricAuthResult()
}
