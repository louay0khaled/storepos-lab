package com.louay.storepos.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.louay.storepos.data.session.SettingsRepository
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 1.5 Stage C2: the in-app updater (owner's addition, 2026-11-17).
 *
 * The app checks a small JSON manifest served from the public site
 * (version.json on the storepos GitHub Pages site) at most once per
 * 24 hours, learns whether a newer build exists, downloads its APK
 * inside the app, and hands it to the Android package installer.
 * Same package + same commercial signature → the system updates in
 * place and ALL data + the subscription survive (the UPDATE LAW).
 *
 * Detachability contract: this package is the whole feature. The only
 * touch points are two SettingsRepository keys (check throttle + the
 * skipped version) and one composable hosted by the shell
 * ([UpdatePromptHost]). Delete this package + that one call and the
 * offline POS core is byte-for-byte the app it was before.
 *
 * Privacy: the check is a plain static-file GET — no identifiers, no
 * analytics, no tracking of any kind.
 *
 * Network idiom: HttpURLConnection + org.json with hard timeouts —
 * the exact stack the Gemini assistant and the Telegram backup client
 * already use; zero new dependencies.
 */
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notesAr: String,
    val minVersionCode: Int,
    val publishedAt: String
)

/** A pending update: [forced] when the installed build is below the manifest's floor. */
data class UpdateOffer(val manifest: UpdateManifest, val forced: Boolean)

/** The three ways a MANUAL update check (1.5.1, workstream D) can end. */
sealed interface ManualCheckResult {
    data class OfferFound(val offer: UpdateOffer) : ManualCheckResult
    data object UpToDate : ManualCheckResult
    data object Unreachable : ManualCheckResult
}

/**
 * The no-offer half of a manual check, reported from [UpdatePromptHost]
 * back to the Settings row that asked (an offer needs no outcome — the
 * prompt itself is the surface). Carried by AppContainer.
 */
sealed interface ManualUpdateOutcome {
    data object UpToDate : ManualUpdateOutcome
    data object Unreachable : ManualUpdateOutcome

    /** An offer was found and the prompt itself is now the surface. */
    data object OfferShown : ManualUpdateOutcome
}

class UpdateChecker(
    private val context: Context,
    private val settings: SettingsRepository
) {

    companion object {
        /** The release manifest, committed to the site repo at every release. */
        const val MANIFEST_URL = "https://louay0khaled.github.io/storepos/version.json"

        /** At most one check attempt per 24h — failures throttle too. */
        const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

        /** The version check must never be felt: 3s and it gives up silently. */
        private const val CHECK_TIMEOUT_MS = 3000
    }

    /** The installed build's versionCode (PackageManager — no BuildConfig reliance). */
    fun installedVersionCode(): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION") info.versionCode
        }
    }.getOrDefault(0)

    /**
     * The throttled check. Returns an [UpdateOffer] only when the
     * manifest names a strictly newer build that the owner has not
     * skipped. FULLY silent by contract: offline, timeout, malformed
     * JSON, server error — every failure is a null, indistinguishable
     * from "no update", and never reaches the UI.
     */
    suspend fun checkIfDue(now: Long = System.currentTimeMillis()): UpdateOffer? {
        val last = settings.lastUpdateCheck.first()
        if (last > 0L && now - last < CHECK_INTERVAL_MS) return null
        // Record the attempt BEFORE the network call so a dead network
        // also waits the full interval instead of retrying every launch.
        settings.setLastUpdateCheck(now)
        val manifest = fetchManifest() ?: return null
        val installed = installedVersionCode()
        if (manifest.versionCode <= installed) return null
        if (manifest.versionCode == settings.skippedUpdateVersion.first()) return null
        return UpdateOffer(
            manifest = manifest,
            forced = installed < manifest.minVersionCode
        )
    }

    /**
     * The MANUAL check (1.5.1, workstream D — Settings' «التحقق من
     * التحديثات»). Unlike [checkIfDue] it ignores the 24h throttle:
     * the owner explicitly asked, so the manifest is fetched NOW. It
     * also ignores the skipped-version preference — a version the
     * owner waved away from the automatic prompt is still reported
     * when he comes and asks in person. The attempt IS recorded
     * ([SettingsRepository.setLastUpdateCheck]) so the automatic
     * check does not immediately re-run on the next shell entry; the
     * automatic path's behavior is otherwise untouched. Unlike the
     * silent automatic check, failures are REPORTED ([Unreachable])
     * — a manual ask deserves an answer.
     */
    suspend fun checkNow(now: Long = System.currentTimeMillis()): ManualCheckResult {
        settings.setLastUpdateCheck(now)
        val manifest = fetchManifest() ?: return ManualCheckResult.Unreachable
        val installed = installedVersionCode()
        if (manifest.versionCode <= installed) return ManualCheckResult.UpToDate
        return ManualCheckResult.OfferFound(
            UpdateOffer(
                manifest = manifest,
                forced = installed < manifest.minVersionCode
            )
        )
    }

    private suspend fun fetchManifest(): UpdateManifest? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL(MANIFEST_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = CHECK_TIMEOUT_MS
            connection.readTimeout = CHECK_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                UpdateManifest(
                    versionCode = json.getInt("versionCode"),
                    versionName = json.getString("versionName"),
                    apkUrl = json.getString("apkUrl"),
                    notesAr = json.optString("notesAr", ""),
                    minVersionCode = json.optInt("minVersionCode", 1),
                    publishedAt = json.optString("publishedAt", "")
                )
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    /**
     * Downloads the update APK into the app's cache (the FileProvider
     * «shared» cache-path already covers this directory), reporting
     * integer percent into [progress] when the server gives a length.
     * Returns the file, or null on any failure (partial files are
     * discarded by the next attempt overwriting the same target).
     */
    suspend fun downloadApk(
        manifest: UpdateManifest,
        progress: MutableStateFlow<Int>
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val target = File(dir, "StorePOS-update.apk")
            val connection = URL(manifest.apkUrl).openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        var done = 0L
                        while (input.read(buffer).also { read = it } >= 0) {
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                progress.value =
                                    ((done * 100) / total).toInt().coerceIn(0, 100)
                            }
                        }
                    }
                }
                if (target.length() > 0) target else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    /** True when Android already allows this app to hand APKs to the installer. */
    fun canRequestInstall(): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** The system detour: «allow from this source» for THIS app (Android 8+). */
    fun installPermissionIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + context.packageName)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * The handoff to the system package installer. Android requires the
     * USER's confirming tap inside the installer for non-Play apps —
     * there is no silent install; this intent is the one obvious tap
     * the flow leads to.
     */
    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            file
        )
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
