package com.louay.storepos.util

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Fingerprint unlock (v1.9) on the platform BiometricPrompt — the system
 * does the matching; the app only learns success/failure. No biometric data
 * ever touches app storage, and there is no network involved.
 *
 * Availability is a single question — [canAuthenticate] — answered by the
 * system: hardware present AND at least one fingerprint enrolled. Every UI
 * surface (Settings sub-toggle, unlock-screen prompt) renders its biometric
 * affordance ONLY when this returns true, so a device without hardware or
 * without an enrolled fingerprint never shows a dead control.
 *
 * The [prompt] host is always BiometricPromptActivity (v1.9.1): biometric
 * 1.1.0's BiometricPrompt has no Activity-based constructor — every one of
 * its four constructors needs a FragmentActivity or a Fragment and calls
 * getSupportFragmentManager() — while MainActivity must stay a plain
 * ComponentActivity so the app's activity-result launchers keep working
 * (fragment 1.2.5's requestCode guard vs. activity 1.9.2's registry codes;
 * see BiometricPromptActivity's doc).
 */
object BiometricAuth {

    /** STRONG or WEAK biometrics, the library's standard authenticator set. */
    private val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK

    /** True only when a fingerprint can actually be used right now. */
    fun canAuthenticate(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Shows the system prompt. [onSuccess] is the unlock; [onDismissed] fires
     * when the user backs out or chooses the PIN fallback (the PIN pad stays
     * on screen underneath — dismissing is never an error state), and
     * [onError] reports hard failures (lockout, hardware error) as Arabic text.
     */
    fun prompt(
        activity: FragmentActivity,
        storeName: String,
        onSuccess: () -> Unit,
        onDismissed: () -> Unit,
        onError: (String) -> Unit
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> onDismissed()
                        else -> onError(errString.toString())
                    }
                }
                // onAuthenticationFailed (a single unrecognized finger) is
                // intentionally not overridden: the system prompt itself
                // shows its own retry feedback and stays open.
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("فتح متجري POS")
            .setSubtitle(storeName.ifBlank { "متجري" })
            .setDescription("استخدم بصمتك المسجّلة في الهاتف للدخول")
            .setNegativeButtonText("استخدام رمز PIN")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}
