package com.louay.storepos.data.cloud

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.louay.storepos.data.backup.BackupRepository
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.data.session.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Background half of the Telegram cloud backup (v1.3-dev.5): runs the
 * debounced upload scheduled by [CloudBackupManager]. Like
 * [com.louay.storepos.util.RateRefreshWorker], it constructs its
 * repositories directly from [applicationContext] — workers cannot see
 * the AppContainer.
 *
 * Retry policy: a failed upload retries while WorkManager's attempt
 * count is below [MAX_ATTEMPTS] (exponential backoff is the platform
 * default for retry); afterwards the run ends as success — the error
 * stays on the Settings status line and the next data change (or
 * «انسخ الآن») schedules a fresh attempt. Never a retry loop.
 */
class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settingsRepository = SettingsRepository(applicationContext)
        if (!settingsRepository.cloudEnabled.first()) return Result.success()

        val database = AppDatabase.get(applicationContext)
        val sessionRepository = SessionRepository(applicationContext)
        val backupRepository = BackupRepository(
            applicationContext, database, sessionRepository, settingsRepository
        )
        val manager = CloudBackupManager(applicationContext, backupRepository, settingsRepository)
        if (!manager.isReady()) return Result.success()

        return try {
            manager.performUpload()
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
    }
}
