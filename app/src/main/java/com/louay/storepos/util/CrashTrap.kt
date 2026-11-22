package com.louay.storepos.util

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Last-resort crash evidence trap.
 *
 * The mystery customer-detail crash survived full static analysis across v1.1 and v1.2,
 * so instead of guessing further we capture proof: an uncaught-exception handler writes a
 * full report (app version, device, last navigation route, stack trace) to
 * filesDir/crash/last_crash.txt and flips a SharedPreferences flag. On the next launch the
 * shell offers to share that report with the developer. Screen-level flows also record
 * non-fatal errors here (once, never spammy) so a data-layer throw can no longer kill the
 * process silently.
 *
 * install() stores static references to the report file and the preferences, so
 * recordNonFatal needs no Context. Every function here swallows its own failures.
 */
object CrashTrap {

    private const val PREFS_NAME = "crash"
    private const val KEY_PENDING = "pending"
    private const val SHARE_SUBJECT = "تقرير عطل متجري POS"

    /** The last navigation route pattern seen (e.g. "customer/{customerId}"). */
    @Volatile
    var lastRoute: String? = null

    @Volatile
    private var reportFile: File? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    /** Precomputed "version + device" line, built once in install(). */
    @Volatile
    private var appInfoLine: String = "unknown"

    fun install(app: Application) {
        reportFile = File(app.filesDir, "crash/last_crash.txt")
        prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        appInfoLine = buildAppInfoLine(app)

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val file = reportFile
                if (file != null) {
                    file.parentFile?.mkdirs()
                    file.writeText(buildReport(throwable, thread.name, fatal = true, tag = null))
                }
                // commit(): the process is about to die — an async apply() may never flush.
                prefs?.edit()?.putBoolean(KEY_PENDING, true)?.commit()
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    /**
     * Records a caught (non-fatal) error: writes tag + stack into the report file and sets
     * the pending flag — but ONLY when no report is already pending, so a repeating failure
     * can never spam or overwrite richer fatal evidence. Never throws.
     */
    fun recordNonFatal(throwable: Throwable, tag: String) {
        runCatching {
            val p = prefs ?: return
            if (p.getBoolean(KEY_PENDING, false)) return
            val file = reportFile ?: return
            file.parentFile?.mkdirs()
            file.writeText(
                buildReport(throwable, Thread.currentThread().name, fatal = false, tag = tag)
            )
            p.edit().putBoolean(KEY_PENDING, true).commit()
        }
    }

    /** The pending report text, or null when there is nothing to show. */
    fun pendingReport(context: Context): String? = runCatching {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!p.getBoolean(KEY_PENDING, false)) return null
        val file = File(context.filesDir, "crash/last_crash.txt")
        if (file.exists()) file.readText() else null
    }.getOrNull()

    /** Drops the pending report (after the user sent or dismissed it). */
    fun clearPending(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_PENDING, false).commit()
            File(context.filesDir, "crash/last_crash.txt").delete()
        }
    }

    /** ACTION_SEND intent carrying the report as plain text. */
    fun shareIntent(context: Context, reportText: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, reportText)
            putExtra(Intent.EXTRA_SUBJECT, SHARE_SUBJECT)
        }

    private fun buildAppInfoLine(app: Application): String = runCatching {
        @Suppress("DEPRECATION")
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        "App: ${info.versionName} (${info.versionCode}) — " +
            "Android SDK ${Build.VERSION.SDK_INT} — ${Build.MANUFACTURER} ${Build.MODEL}"
    }.getOrDefault("App: unknown")

    private fun buildReport(
        throwable: Throwable,
        threadName: String,
        fatal: Boolean,
        tag: String?
    ): String {
        val trace = StringWriter().also { sw ->
            throwable.printStackTrace(PrintWriter(sw))
        }.toString()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("StorePOS — ${if (fatal) "CRASH" else "non-fatal error"}")
            appendLine(appInfoLine)
            appendLine("Time: $stamp")
            appendLine("Route: ${lastRoute ?: "-"}")
            appendLine("Thread: $threadName")
            if (tag != null) appendLine("Tag: $tag")
            appendLine("----")
            append(trace)
        }
    }
}
