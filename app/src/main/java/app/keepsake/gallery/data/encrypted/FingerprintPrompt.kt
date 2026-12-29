package app.keepsake.gallery.data.encrypted

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Project: Keepsake
 * File: FingerprintPrompt
 *
 * The system's fingerprint prompt, tied to one cipher of [FingerprintUnlock]. Separate from the
 * app lock's prompt on purpose: this one proves a fingerprint to the Keystore, which then releases
 * a key, and it never offers the phone's PIN instead.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object FingerprintPrompt {

    sealed interface Answer {
        class Accepted(val cipher: Cipher) : Answer

        /** [message] is the system's own words, null when the user simply closed the prompt. */
        class Refused(val message: String?) : Answer
    }

    /** Main thread only. Cancelling the coroutine closes the prompt. */
    suspend fun show(
        activity: FragmentActivity,
        cipher: Cipher,
        title: String,
        subtitle: String,
        cancelLabel: String
    ): Answer = suspendCancellableCoroutine { continuation ->
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val accepted = result.cryptoObject?.cipher
                if (continuation.isActive) {
                    continuation.resume(if (accepted == null) Answer.Refused(null) else Answer.Accepted(accepted))
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val isClosedByUser = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                val message = if (isClosedByUser) null else errString.toString()
                if (continuation.isActive) continuation.resume(Answer.Refused(message))
            }
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(cancelLabel)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        continuation.invokeOnCancellation {
            ContextCompat.getMainExecutor(activity).execute { prompt.cancelAuthentication() }
        }
    }
}
