package com.louay.storepos

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.data.session.AppTheme
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.data.session.ThemeMode
import com.louay.storepos.ui.lab.LabRoot
import com.louay.storepos.ui.theme.StorePosTheme
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A plain [ComponentActivity] — deliberately NOT a FragmentActivity.
 *
 * v1.9 made this a FragmentActivity so the fingerprint BiometricPrompt
 * could anchor on it, and that one superclass change broke every
 * activity-result launcher in the app (camera, gallery, logo picker,
 * backup import, permission prompts): androidx.fragment 1.2.5 (resolved
 * transitively from androidx.biometric 1.1.0) guards
 * FragmentActivity.startActivityForResult with checkForValidRequestCode,
 * while androidx.activity 1.9.2's ActivityResultRegistry mints request
 * codes ≥ 0x00010000 by design — every launch threw
 * "Can only use lower 16 bits for requestCode". Since v1.9.1 the prompt
 * lives on its own dedicated host (BiometricPromptActivity, a
 * launcher-free FragmentActivity island) and this activity is back to the
 * class where registry request codes are legal.
 */
class MainActivity : ComponentActivity() {

    /**
     * Refresh-on-resume guard (v1.2-dev.2): at most one automatic rate
     * fetch in flight at a time, however often onResume fires.
     */
    private val rateRefreshInFlight = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lock hook (v1.9.2): keep the task-removal watchdog alive while
        // the app runs, so a Recents swipe locks the session even in the
        // cases where this activity is already destroyed by then.
        runCatching { startService(Intent(this, LockOnTaskRemovedService::class.java)) }
        val container = (application as StorePosApp).container
        setContent {
            // The user's theme choice (فاتح / داكن / حسب النظام) decides the color scheme.
            val themeMode by container.settingsRepository.themeMode
                .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            // The visual identity (Warm Artisan — the product's single
            // identity) — orthogonal to the light/dark mode above.
            val appTheme by container.settingsRepository.appTheme
                .collectAsStateWithLifecycle(initialValue = AppTheme.WARM_ARTISAN)
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }
            StorePosTheme(appTheme = appTheme, darkTheme = darkTheme) {
                // The product UI is Arabic-first: force RTL regardless of the device locale.
                // Numerals stay English (0-9) via the Numbers utility.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        // Transparent root in every identity (v1.9): the
                        // identity backdrop rendered by AppRoot shows through
                        // and the chrome frosts itself against it.
                        color = Color.Transparent
                    ) {
                        LabRoot(container)
                    }
                }
            }
        }
    }

    /**
     * Automatic USD-rate refresh (v1.2-dev.2, owner: «خليه تلقائي كل نص
     * ساعة») — the foreground half of the feature (the 30-minute worker
     * in StorePosApp is the background half): whenever the owner returns
     * to the app and the cached quote is missing or older than
     * [RATE_STALE_MS], re-fetch it in the background and save it with
     * source «تلقائي». Fully non-blocking and silent on failure: the UI
     * never waits on it, the cached quote (if any) stays as-is, and fetch
     * failures remain visible only in the manual Settings card.
     */
    override fun onResume() {
        super.onResume()
        // Tablet 1.0 (experimental kiosk): on a dedicated tablet whose
        // owner armed the mode, re-enter Lock Task on every resume —
        // this is what restores the terminal after reboots, crashes
        // and maintenance exits. No-op on every ordinary device.
        com.louay.storepos.kiosk.KioskManager.maybeAutoLock(this)
        refreshRateIfStale()
        // Cloud backup catch-up (v1.3-dev.6): every return to the app
        // re-arms the cloud debounce, so a change whose background
        // upload was deferred (OEM battery managers, process death)
        // still reaches Telegram shortly after the next open. The
        // manager itself no-ops unless the feature is linked and on.
        (application as? StorePosApp)?.container?.cloudBackupManager?.markDirty()
    }

    private fun refreshRateIfStale() {
        val container = (application as? StorePosApp)?.container ?: return
        container.appScope.launch {
            if (!rateRefreshInFlight.compareAndSet(false, true)) return@launch
            try {
                val settingsRepository = container.settingsRepository
                if (!settingsRepository.rateAutoRefresh.first()) return@launch
                // USD master switch OFF → no rate traffic at all.
                if (!settingsRepository.usdEnabled.first()) return@launch
                val saved = settingsRepository.lastRateQuote.first()
                val stale = saved == null ||
                    System.currentTimeMillis() - saved.fetchedAt > RATE_STALE_MS
                if (!stale) return@launch
                container.exchangeRateFetcher.fetch(this@MainActivity)
                    .onSuccess { quote ->
                        settingsRepository.setLastRateQuote(
                            quote,
                            SettingsRepository.RATE_SOURCE_AUTO
                        )
                    }
                // onFailure: deliberately silent here (see KDoc above).
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Silent by design: a background convenience refresh must
                // never surface errors or disturb the owner's session.
            } finally {
                rateRefreshInFlight.set(false)
            }
        }
    }

    /**
     * Lock hook (v1.9.2): a REAL finish — the task was swiped away from
     * Recents, or the activity otherwise closed for good — locks the
     * session, so the next entry authenticates. Config-change destroys
     * (rotation, theme/night-mode recreation) arrive with
     * isFinishing == false and deliberately do NOT lock: nothing was
     * closed, the owner is still inside his session.
     */
    override fun onDestroy() {
        if (isFinishing) {
            (application as? StorePosApp)?.container?.sessionRepository?.lock()
        }
        super.onDestroy()
    }

    private companion object {
        /** A cached USD quote counts as stale 30 minutes after its fetch. */
        const val RATE_STALE_MS = 30L * 60L * 1000L
    }
}
