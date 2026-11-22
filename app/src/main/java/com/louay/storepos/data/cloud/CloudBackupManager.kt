package com.louay.storepos.data.cloud

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.louay.storepos.data.backup.BackupRepository
import com.louay.storepos.data.session.SettingsRepository
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/** One tracked cloud copy living in the owner's bot chat. */
data class CloudCopy(
    val messageId: Long,
    val fileId: String,
    val atMs: Long,
    val sizeBytes: Long
)

/**
 * Telegram cloud backup engine (v1.3-dev.5, owner architecture د — a
 * personal bot per shop owner; opt-in, OFF by default).
 *
 * Mirrors the local auto-backup policy: every data change [markDirty]s
 * the cloud too (debounced through WorkManager into ONE upload), the
 * newest [MAX_COPIES] copies stay in the bot chat, older ones are
 * deleted by the bot itself. The payload is the SAME backup JSON the
 * local backup writes (images inline), encrypted on-device
 * ([CloudCrypto]) before it leaves the phone — Telegram only ever
 * stores ciphertext.
 */
class CloudBackupManager(
    context: Context,
    private val backupRepository: BackupRepository,
    private val settingsRepository: SettingsRepository,
    private val scope: kotlinx.coroutines.CoroutineScope? = null
) {
    private val appContext = context.applicationContext

    /** True when the owner linked a bot AND set the backup password. */
    suspend fun isReady(): Boolean =
        settingsRepository.cloudEnabled.first() &&
            settingsRepository.cloudBotToken.first().isNotBlank() &&
            settingsRepository.cloudChatId.first() != 0L &&
            settingsRepository.cloudKeyB64.first().isNotBlank()

    @Volatile
    private var dirty = false

    private var pendingJob: kotlinx.coroutines.Job? = null

    /**
     * Called (chained) from the DataChangeBus listener on every store
     * mutation. Two upload paths, one mutex (see [performUpload]):
     *  — IN-PROCESS debounce, mirroring AutoBackupManager's proven
     *    pattern: while the app lives, the upload runs here ~15s after
     *    the last change. (dev.5 relied on WorkManager alone, which
     *    aggressive OEM battery managers defer indefinitely once the
     *    app is swiped away — the owner: «لا يقوم بعمل نسخة احتياطية
     *    عند كل عملية».)
     *  — WorkManager as the process-death safety net.
     * A no-op — and zero network — unless enabled and fully linked.
     */
    fun markDirty() {
        val activeScope = scope ?: return
        activeScope.launch {
            if (!isReady()) return@launch
            dirty = true
            pendingJob?.cancel()
            pendingJob = activeScope.launch {
                kotlinx.coroutines.delay(IN_PROCESS_DEBOUNCE_MS)
                if (dirty) {
                    dirty = false
                    runCatching { performUpload() }
                }
            }
            enqueueUpload(immediate = false)
        }
    }

    /** The Settings «انسخ الآن» action: upload as soon as the network allows. */
    fun backupNow() {
        scope?.launch { runCatching { performUpload() } }
        enqueueUpload(immediate = true)
    }

    private fun enqueueUpload(immediate: Boolean) {
        val request = OneTimeWorkRequestBuilder<CloudBackupWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInitialDelay(if (immediate) 0 else DEBOUNCE_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /**
     * The upload itself (run by [CloudBackupWorker]; also the single
     * place rotation happens). Throws on any failure so the worker can
     * apply its retry policy; the human-readable error is recorded in
     * the preferences for the Settings status line either way.
     */
    suspend fun performUpload() = uploadMutex.withLock { performUploadLocked() }

    private suspend fun performUploadLocked() {
        val token = settingsRepository.cloudBotToken.first()
        val chatId = settingsRepository.cloudChatId.first()
        val keyB64 = settingsRepository.cloudKeyB64.first()
        val saltB64 = settingsRepository.cloudKeySalt.first()
        check(token.isNotBlank() && chatId != 0L && keyB64.isNotBlank() && saltB64.isNotBlank()) {
            "الربط السحابي غير مكتمل"
        }
        try {
            val json = backupRepository.buildBackupJson()
            val encrypted = CloudCrypto.encrypt(
                json.toByteArray(Charsets.UTF_8),
                CloudCrypto.keyFromB64(keyB64),
                saltB64
            )
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val client = TelegramClient(token)
            val sent = client.sendDocument(
                chatId = chatId,
                bytes = encrypted,
                fileName = "storepos-backup-$stamp.spcb",
                caption = "StorePOS — نسخة احتياطية سحابية"
            )
            val copies = parseCopies(settingsRepository.cloudCopies.first()).toMutableList()
            copies.add(
                CloudCopy(
                    messageId = sent.messageId,
                    fileId = sent.fileId,
                    atMs = System.currentTimeMillis(),
                    sizeBytes = sent.fileSize
                )
            )
            // Rotation: keep the newest MAX_COPIES; the bot deletes its
            // own older messages. A failed delete never fails the upload.
            while (copies.size > MAX_COPIES) {
                val oldest = copies.removeAt(0)
                runCatching { client.deleteMessage(chatId, oldest.messageId) }
            }
            settingsRepository.setCloudCopies(encodeCopies(copies))
            settingsRepository.setCloudUploadResult(System.currentTimeMillis())
        } catch (e: Exception) {
            settingsRepository.setCloudError(e.message ?: "فشل الرفع")
            throw e
        }
    }

    /** Downloads one tracked copy's ciphertext. */
    suspend fun downloadCopy(copy: CloudCopy): ByteArray {
        val token = settingsRepository.cloudBotToken.first()
        check(token.isNotBlank()) { "لا يوجد بوت مربوط" }
        val client = TelegramClient(token)
        val path = client.getFilePath(copy.fileId)
        check(path.isNotBlank()) { "تعذّر جلب الملف من تيليجرام" }
        return client.downloadFile(path)
    }

    /**
     * New-phone restore: waits for the owner to forward a `.spcb` file
     * to his own bot (bots cannot browse old chat history — the forward
     * is the delivery), then downloads it. Polls for up to ~60 seconds.
     */
    suspend fun awaitForwardedBackup(): ByteArray {
        val token = settingsRepository.cloudBotToken.first()
        check(token.isNotBlank()) { "اربط البوت أولاً" }
        val client = TelegramClient(token)
        var offset = settingsRepository.cloudUpdatesOffset.first()
        val deadline = System.currentTimeMillis() + 60_000L
        while (System.currentTimeMillis() < deadline) {
            val updates = client.getUpdates(offset, timeoutSec = 10)
            val found = client.findDocument(updates)
            if (found != null) {
                val (doc, nextOffset) = found
                settingsRepository.setCloudUpdatesOffset(nextOffset)
                val path = client.getFilePath(doc.fileId)
                check(path.isNotBlank()) { "تعذّر جلب الملف من تيليجرام" }
                return client.downloadFile(path)
            }
            // Advance the offset past everything seen so the same updates
            // are not re-read on the next poll.
            var maxId = offset
            for (update in updates) {
                val id = update.optLong("update_id", 0L)
                if (id >= maxId) maxId = id + 1
            }
            if (maxId > offset) {
                offset = maxId
                settingsRepository.setCloudUpdatesOffset(offset)
            }
            delay(1_000)
        }
        error("انتهت مدة الانتظار دون وصول ملف")
    }

    /**
     * Restores decrypted backup JSON through the EXISTING parse-first
     * import path (a temp cache file — importFrom reads any content Uri,
     * file:// included). No second parser exists by design.
     */
    suspend fun restoreJson(json: String) {
        val temp = File(appContext.cacheDir, "cloud-restore.json")
        temp.writeText(json, Charsets.UTF_8)
        try {
            backupRepository.importFrom(Uri.fromFile(temp))
        } finally {
            temp.delete()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "storepos_cloud_backup_upload"
        const val MAX_COPIES = 3
        private const val DEBOUNCE_SECONDS = 45L
        private const val IN_PROCESS_DEBOUNCE_MS = 15_000L

        /** Serializes uploads across manager instances (app + worker). */
        private val uploadMutex = kotlinx.coroutines.sync.Mutex()

        /** Copies encoding: `messageId|fileId|atMs|sizeBytes` entries joined by `;`. */
        fun parseCopies(encoded: String): List<CloudCopy> {
            if (encoded.isBlank()) return emptyList()
            return encoded.split(";").mapNotNull { entry ->
                val parts = entry.split("|")
                if (parts.size != 4) return@mapNotNull null
                CloudCopy(
                    messageId = parts[0].toLongOrNull() ?: return@mapNotNull null,
                    fileId = parts[1],
                    atMs = parts[2].toLongOrNull() ?: 0L,
                    sizeBytes = parts[3].toLongOrNull() ?: 0L
                )
            }
        }

        fun encodeCopies(copies: List<CloudCopy>): String =
            copies.joinToString(";") { "${it.messageId}|${it.fileId}|${it.atMs}|${it.sizeBytes}" }
    }
}
