// BiometricPromptUtils.kt
package app.keepsake.gallery.data.security.biometric

/**
 * Project: Keepsake
 * File: BiometricPromptUtils
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */


import android.content.Context
import app.keepsake.gallery.utils.AppLog as Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object BiometricPromptUtils {
    private const val TAG = "BiometricPromptUtils"

    fun createBiometricPrompt(
        activity: FragmentActivity,
        onAuthSuccess: () -> Unit,
        onAuthError: (Int, String) -> Unit
    ): BiometricPrompt {
        Log.d(TAG, "Creating BiometricPrompt")
        val executor = ContextCompat.getMainExecutor(activity)

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onAuthSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onAuthError(errorCode, errString.toString())
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
            }
        }

        return BiometricPrompt(activity, executor, callback)
    }

    fun createPromptInfo(
        title: String,
        subtitle: String,
        description: String,
        negativeButtonText: String
    ): BiometricPrompt.PromptInfo {
        Log.d(TAG, "Creating PromptInfo")

        // Create the builder
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setDescription(description)

        // Choose either device credential or negative button, not both
        if (negativeButtonText.isNotEmpty()) {
            // Use only biometric with cancel button
            builder.setNegativeButtonText(negativeButtonText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } else {
            // Allow device credential fallback
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        }

        return builder.build()
    }

    fun canAuthenticate(context: Context): Boolean {
        val biometricManager = BiometricManager.from(context)
        val result = when (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> true
            else -> false
        }
        return result
    }

    fun getBiometricStatus(context: Context): BiometricAuthResult {
        val biometricManager = BiometricManager.from(context)
        val status = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)

        val result = when (status) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAuthResult.Success
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAuthResult.NotAvailable
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAuthResult.NotAvailable
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAuthResult.NotEnrolled
            else -> BiometricAuthResult.Error(-1, "Unknown biometric status")
        }

        return result
    }
}
