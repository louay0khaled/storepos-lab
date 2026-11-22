package com.louay.storepos.ui.auth

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import com.louay.storepos.util.BiometricAuth

/**
 * The fingerprint prompt's dedicated host (v1.9.1) — a transparent,
 * seconds-lived [FragmentActivity] that exists ONLY to anchor the system
 * BiometricPrompt and report its verdict to AuthScreen as an activity
 * result: RESULT_OK = authenticated (AuthScreen unlocks the session,
 * exactly like a correct PIN); RESULT_CANCELED = dismissed (with an
 * optional Arabic error text in [EXTRA_ERROR_MESSAGE] for hard failures).
 *
 * Why a separate activity at all? v1.9 made MainActivity itself a
 * FragmentActivity so the prompt could anchor on it — and that broke EVERY
 * activity-result launcher in the app (product camera/gallery, the Settings
 * logo picker, backup import, both permission prompts). The mechanism,
 * pinned from the resolved artifacts (androidx.activity 1.9.2 +
 * androidx.fragment 1.2.5, the latter pulled in transitively by
 * androidx.biometric 1.1.0):
 *
 *  - activity 1.9.2's ActivityResultRegistry mints every launcher's
 *    requestCode as a random int in [0x00010000, Int.MAX_VALUE]
 *    (ActivityResultRegistry.generateRandomNumber) — the upper 16 bits
 *    are non-zero BY CONSTRUCTION.
 *  - fragment 1.2.5's FragmentActivity overrides startActivityForResult
 *    and calls checkForValidRequestCode, which throws
 *    IllegalArgumentException("Can only use lower 16 bits for requestCode")
 *    whenever any upper bit is set — its era reserved those bits for the
 *    fragment-index encoding. ComponentActivity's registry onLaunch
 *    forwards the raw registry code, so on a FragmentActivity host every
 *    launch crashed deterministically.
 *
 * biometric 1.1.0 offers no escape hatch: BiometricPrompt has exactly four
 * constructors, all requiring a FragmentActivity or a Fragment (there is
 * no Activity-based constructor in this version). So the prompt keeps its
 * FragmentActivity — THIS one — and MainActivity goes back to a plain
 * ComponentActivity, where registry request codes are legal. Nothing in
 * this activity ever starts an activity for a result, so the 16-bit guard
 * can never fire here.
 *
 * The manifest masks config changes for this activity: it lives only as
 * long as the system prompt is up, and re-creation mid-prompt would orphan
 * the callback the prompt reports to. A restored instance (process death
 * and the like) simply reports "dismissed" and finishes.
 */
class BiometricPromptActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null || isFinishing) {
            // A restored instance: the prompt's moment has passed (the
            // system prompt does not survive its host being re-created).
            // Report "dismissed" — AuthScreen's PIN pad takes it from here.
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        if (!BiometricAuth.canAuthenticate(this)) {
            // Defense in depth: AuthScreen already gates on this, but a
            // stale entry point must never strand the owner on a dead host.
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        BiometricAuth.prompt(
            activity = this,
            storeName = intent.getStringExtra(EXTRA_STORE_NAME).orEmpty(),
            onSuccess = {
                setResult(RESULT_OK)
                finish()
            },
            onDismissed = {
                setResult(RESULT_CANCELED)
                finish()
            },
            onError = { message ->
                setResult(
                    RESULT_CANCELED,
                    Intent().putExtra(EXTRA_ERROR_MESSAGE, message)
                )
                finish()
            }
        )
    }

    companion object {
        const val EXTRA_STORE_NAME = "com.louay.storepos.extra.BIOMETRIC_STORE_NAME"
        const val EXTRA_ERROR_MESSAGE = "com.louay.storepos.extra.BIOMETRIC_ERROR_MESSAGE"

        fun createIntent(context: Context, storeName: String): Intent =
            Intent(context, BiometricPromptActivity::class.java)
                .putExtra(EXTRA_STORE_NAME, storeName)
    }
}
