package com.louay.storepos.util

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.louay.storepos.data.session.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Automatic USD-rate refresh (v1.2-dev.2, owner: «خليه تلقائي كل نص
 * ساعة») — the background half of the feature. StorePosApp schedules this
 * worker as unique periodic work (30 minutes, network-connected) with
 * ExistingPeriodicWorkPolicy.KEEP; the scheduling is STATIC and the
 * on/off preference is enforced HERE, inside [doWork], so the Settings
 * toggle never has to re-enqueue anything.
 *
 * Behavior per run:
 * - Auto-refresh preference OFF → [Result.success] without fetching.
 * - USD master switch OFF → [Result.success] without fetching.
 * - Fetch succeeds → the quote is saved over the cached one with source
 *   [SettingsRepository.RATE_SOURCE_AUTO] («تلقائي»), exactly like the
 *   manual Settings fetch but marked automatic.
 * - Fetch fails → [Result.retry] while the attempt count is below
 *   [MAX_RETRY_ATTEMPTS] (WorkManager backs off between attempts);
 *   afterwards [Result.success] so the periodic cadence simply tries
 *   again next period — the old quote stays in place, never a retry loop.
 *
 * Threading: [CoroutineWorker.doWork] runs on a background dispatcher,
 * and [ExchangeRateFetcher.fetch] internally hops to Dispatchers.Main
 * for its off-screen WebView — which is what makes calling it from this
 * worker safe.
 *
 * The [SettingsRepository] is constructed directly from
 * [applicationContext] — the same one-Context construction AppContainer
 * uses (`SettingsRepository(application)`) — rather than reaching into
 * the container, which a worker cannot see.
 */
class RateRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settingsRepository = SettingsRepository(applicationContext)
        if (!settingsRepository.rateAutoRefresh.first()) {
            return Result.success()
        }
        // USD master switch OFF → no rate traffic at all: the cached
        // quote is inert while dollars are disabled app-wide.
        if (!settingsRepository.usdEnabled.first()) {
            return Result.success()
        }
        return ExchangeRateFetcher().fetch(applicationContext).fold(
            onSuccess = { quote ->
                settingsRepository.setLastRateQuote(quote, SettingsRepository.RATE_SOURCE_AUTO)
                Result.success()
            },
            onFailure = {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.success()
            }
        )
    }

    companion object {
        /** Unique-work name for the periodic refresh (see StorePosApp). */
        const val UNIQUE_WORK_NAME = "usd-rate-refresh"

        /** Bounded retries per period — after this, wait for the next period. */
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}
