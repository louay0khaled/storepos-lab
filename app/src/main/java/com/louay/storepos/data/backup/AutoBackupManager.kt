package com.louay.storepos.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.util.DataChangeBus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Automatic backup on every data change (v1.10, owner: «نسخ احتياطي
 * تلقائي عند أي تعديل — دون صلاحيات تخزين واسعة»).
 *
 * Triggering is centralized: repositories ping the [DataChangeBus] after
 * every successful mutation; this manager debounces a burst (~5s after
 * the LAST ping) into ONE coalesced write of the existing backup format
 * ([BackupRepository.buildBackupJson] — identical to manual export,
 * logo + product images included). It runs on the application scope on
 * the IO dispatcher; the POS UI never waits for it.
 *
 * WRITE DISCIPLINE (owner's standard: «the app must not produce write
 * errors»): every write — the SAF folder copy AND the internal copy —
 * is ATOMIC and VERIFIED:
 *   1. serialize the JSON once;
 *   2. write it to a TEMPORARY sibling (same folder);
 *   3. read the temp back and verify: bytes identical to the serialized
 *      payload AND the JSON parses with the expected root keys;
 *   4. only then move it over the final name (rename).
 * A failed/interrupted attempt deletes its temp file and leaves the
 * previous good backup byte-for-byte untouched; failures degrade
 * silently to the internal copy + a Settings status line.
 *
 * Destinations: the owner's SAF folder (chosen once, persistable URI
 * permission — NO broad storage permission is requested) holding the
 * newest [MAX_EXTERNAL_COPIES] timestamped files (rotation deletes ONLY
 * files matching our own naming pattern), plus an always-refreshed
 * internal "latest" copy that works before any folder is chosen or if
 * the permission is later revoked.
 */
class AutoBackupManager(
    context: Context,
    private val backupRepository: BackupRepository,
    private val settingsRepository: SettingsRepository,
    dataChangeBus: DataChangeBus,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext

    @Volatile
    private var dirty = false

    private var pendingJob: Job? = null

    init {
        dataChangeBus.listener = { markDirty() }
    }

    /** Marks the store data changed and (re)arms the debounce timer. */
    fun markDirty() {
        dirty = true
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(DEBOUNCE_MS)
            if (dirty) {
                dirty = false
                runCatching { performBackup() }
            }
        }
    }

    private suspend fun performBackup() = withContext(Dispatchers.IO) {
        if (!settingsRepository.autoBackupEnabled.first()) return@withContext
        val bytes = backupRepository.buildBackupJson().toByteArray(Charsets.UTF_8)

        val internalOk = writeInternalVerified(bytes)

        var status = STATUS_INTERNAL_ONLY
        val treeUri = settingsRepository.autoBackupTreeUri.first()
        if (treeUri.isNotBlank()) {
            status = if (writeExternalVerified(treeUri, bytes)) {
                STATUS_EXTERNAL_OK
            } else {
                STATUS_FOLDER_PROBLEM
            }
        }

        when {
            internalOk -> settingsRepository.setAutoBackupResult(
                System.currentTimeMillis(), status
            )
            status != STATUS_INTERNAL_ONLY -> settingsRepository.setAutoBackupStatus(status)
        }
    }

    // ------------------------------------------------------------------
    // Internal copy — filesDir/autobackup/storepos-latest-auto-backup.json
    // ------------------------------------------------------------------

    private fun writeInternalVerified(bytes: ByteArray): Boolean {
        val dir = File(appContext.filesDir, INTERNAL_DIR).apply { mkdirs() }
        val tmp = File(dir, INTERNAL_TMP_NAME)
        val dest = File(dir, INTERNAL_FILE_NAME)
        return try {
            tmp.writeBytes(bytes)
            val readBack = tmp.readBytes()
            if (!readBack.contentEquals(bytes) || !isValidBackupJson(readBack)) {
                tmp.delete()
                return false
            }
            if (tmp.renameTo(dest)) {
                true
            } else {
                // A few filesystems refuse rename-over: clear the target,
                // then rename. The temp already verified, so this is safe.
                dest.delete()
                val ok = tmp.renameTo(dest)
                if (!ok) tmp.delete()
                ok
            }
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            false
        }
    }

    // ------------------------------------------------------------------
    // External copy — the owner's SAF folder, via DocumentFile
    // ------------------------------------------------------------------

    private fun writeExternalVerified(treeUriString: String, bytes: ByteArray): Boolean {
        val treeUri = Uri.parse(treeUriString)
        val hasWrite = appContext.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isWritePermission
        }
        if (!hasWrite) return false
        val tree = DocumentFile.fromTreeUri(appContext, treeUri) ?: return false
        if (!tree.exists() || !tree.canWrite()) return false

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val finalName = "storepos-auto-backup-$stamp.json"
        val tmpName = ".storepos-auto-$stamp.tmp"

        return try {
            tree.findFile(tmpName)?.delete()
            val tmpDoc = tree.createFile("application/octet-stream", tmpName) ?: return false
            try {
                val written = writeAndVerify(tmpDoc.uri, bytes)
                if (!written) {
                    tmpDoc.delete()
                    return false
                }
                // Move the verified temp over the final name. Providers
                // that refuse rename fall back to a direct — still
                // read-back-verified — write of the final file.
                tree.findFile(finalName)?.delete()
                val renamed = runCatching { tmpDoc.renameTo(finalName) }.getOrDefault(false)
                if (!renamed) {
                    tmpDoc.delete()
                    val finalDoc = tree.createFile("application/json", finalName) ?: return false
                    if (!writeAndVerify(finalDoc.uri, bytes)) {
                        finalDoc.delete()
                        return false
                    }
                }
            } catch (e: Exception) {
                runCatching { tmpDoc.delete() }
                return false
            }
            rotate(tree)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Writes [bytes] to [uri], then reads them back: identical + valid JSON, or false. */
    private fun writeAndVerify(uri: Uri, bytes: ByteArray): Boolean {
        val resolver = appContext.contentResolver
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: return false
        val readBack = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
        return readBack.contentEquals(bytes) && isValidBackupJson(readBack)
    }

    /**
     * Keeps the newest [MAX_EXTERNAL_COPIES] auto-backups. ONLY files
     * whose names fully match our own timestamped pattern are ever
     * deleted — the owner's other files in the folder are untouchable.
     */
    private fun rotate(tree: DocumentFile) {
        val ours = tree.listFiles()
            .filter { it.isFile && NAME_PATTERN.matches(it.name ?: "") }
            .sortedByDescending { it.name ?: "" }
        ours.drop(MAX_EXTERNAL_COPIES).forEach { runCatching { it.delete() } }
    }

    /**
     * A backup payload is valid iff it parses as JSON and carries the
     * serializer's root keys (app marker + format version + the products
     * table) — the same shape [BackupRepository.importFrom] expects.
     */
    private fun isValidBackupJson(bytes: ByteArray): Boolean = runCatching {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        root.optString("app") == "StorePOS" && root.has("version") && root.has("products")
    }.getOrDefault(false)

    // ------------------------------------------------------------------
    // Folder scan — the READ side (1.5.1 blindness fix)
    // ------------------------------------------------------------------

    /**
     * Lists OUR backup files inside the granted folder, newest first —
     * the read side this manager never had before 1.5.1 (it only wrote
     * and rotated, so a folder full of backups looked empty to the
     * owner and restore stayed a manual file hunt). A file counts as
     * ours when its name matches one of our three shapes — the
     * timestamped auto-backups ([NAME_PATTERN]), a manual export
     * (`backup_yyyyMMdd.json`), or an encrypted cloud copy
     * (`storepos-backup-….spcb`) the owner saved into the folder — AND,
     * for the plain-JSON shapes, its content passes the same validity
     * check the writer uses ([isValidBackupJson]), so a renamed text
     * file is never offered as a backup. Encrypted copies cannot be
     * content-checked without the password; they are listed flagged
     * [FolderBackup.encrypted] and route through the password detour
     * at restore time. Any failure (folder gone, permission revoked)
     * reads as an empty list — the UI simply shows no section.
     */
    suspend fun listFolderBackups(treeUriString: String): List<FolderBackup> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tree = DocumentFile.fromTreeUri(appContext, Uri.parse(treeUriString))
                    ?: return@runCatching emptyList()
                if (!tree.exists() || !tree.canRead()) return@runCatching emptyList()
                tree.listFiles().mapNotNull { doc ->
                    if (!doc.isFile) return@mapNotNull null
                    val name = doc.name ?: return@mapNotNull null
                    val encrypted = CLOUD_NAME_PATTERN.matches(name)
                    val plain = NAME_PATTERN.matches(name) || MANUAL_NAME_PATTERN.matches(name)
                    if (!encrypted && !plain) return@mapNotNull null
                    if (plain) {
                        // Validate content before offering the file:
                        // read it fully (backups are a few MB at most;
                        // anything past the sanity cap is not ours).
                        val size = doc.length()
                        if (size <= 0L || size > MAX_SCAN_BYTES) return@mapNotNull null
                        val bytes = appContext.contentResolver.openInputStream(doc.uri)
                            ?.use { it.readBytes() } ?: return@mapNotNull null
                        if (!isValidBackupJson(bytes)) return@mapNotNull null
                    }
                    FolderBackup(
                        name = name,
                        uri = doc.uri,
                        modifiedAt = doc.lastModified(),
                        sizeBytes = doc.length(),
                        encrypted = encrypted
                    )
                }.sortedByDescending { it.name }
            }.getOrDefault(emptyList())
        }

    companion object {
        /** Status: no folder chosen (or feature never wrote) — internal copy only. */
        const val STATUS_INTERNAL_ONLY = 0

        /** Status: the folder copy was written and verified. */
        const val STATUS_EXTERNAL_OK = 1

        /** Status: the folder could not be written (deleted / permission lost) — re-pick it. */
        const val STATUS_FOLDER_PROBLEM = 2

        /** Rotation cap (owner decision 2026-10-25): newest 3 timestamped auto-backups. */
        const val MAX_EXTERNAL_COPIES = 3

        private const val DEBOUNCE_MS = 5_000L
        private const val INTERNAL_DIR = "autobackup"
        private const val INTERNAL_FILE_NAME = "storepos-latest-auto-backup.json"
        private const val INTERNAL_TMP_NAME = ".latest-auto-backup.tmp"

        /** The ONLY names rotation may delete. */
        val NAME_PATTERN = Regex("""storepos-auto-backup-\d{8}-\d{6}\.json""")

        /** Manual exports ([BackupRepository.exportToDownloads] naming). */
        val MANUAL_NAME_PATTERN = Regex("""backup_\d{8}\.json""")

        /** Encrypted cloud copies the owner may have saved into the folder. */
        val CLOUD_NAME_PATTERN = Regex("""storepos-backup-\d{8}-\d{6}\.spcb""")

        /** Sanity cap for content-validating a candidate during a folder scan. */
        private const val MAX_SCAN_BYTES = 64L * 1024 * 1024
    }
}

/**
 * One of OUR backups found inside the owner's SAF folder (1.5.1):
 * [name] carries the embedded timestamp (names sort chronologically),
 * [modifiedAt]/[sizeBytes] come from the provider, and [encrypted]
 * marks `.spcb` cloud copies, which restore through the password
 * detour instead of the plain import.
 */
data class FolderBackup(
    val name: String,
    val uri: Uri,
    val modifiedAt: Long,
    val sizeBytes: Long,
    val encrypted: Boolean
)
