package com.louay.storepos.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import com.louay.storepos.MainActivity

/**
 * Tablet 1.0 (experimental kiosk) — «وضع التابلت المخصص»: turns a
 * dedicated tablet into a single-app cashier terminal. ONE APK, the
 * same package/signature/database as the phone product; kiosk is an
 * optional mode that only comes alive when BOTH switches are on:
 * (1) the app is the device's Device Owner (provisioning — see
 * [KioskAdminReceiver]), and (2) the owner armed the mode in Settings.
 *
 * Committee decisions baked in (2026-11-18, tablet-kiosk committee):
 * - Real lock only: Device Owner + Lock Task. Lock-task features are
 *   SYSTEM_INFO alone (clock/battery) — no notifications, no Home, no
 *   Overview, no global actions, no keyguard.
 * - Escape routes closed by policy: status bar disabled, safe boot /
 *   factory reset / add-user / uninstall disallowed, the app itself
 *   uninstall-blocked, and the app registered as the persistent HOME
 *   activity so every boot lands back here.
 * - EXPERIMENTAL DEVIATION, deliberate for 1.0: debugging features are
 *   NOT disallowed — ADB stays open as the owner's emergency exit
 *   while the mode is being trialled on his own device. The
 *   commercial launch turns DISALLOW_DEBUGGING_FEATURES on.
 * - Crash-loop guard: if lock entry is attempted more than
 *   [MAX_LOCK_ATTEMPTS] times without a stable 20-second run, the
 *   session stays unlocked — a tablet must never brick itself onto a
 *   crashing app.
 */
object KioskManager {

    private const val PREFS = "kiosk_mode"
    private const val KEY_ARMED = "armed"
    private const val KEY_LOCK_ATTEMPTS = "lock_attempts"
    private const val KEY_MAINTENANCE_UNTIL = "maintenance_until"
    private const val MAX_LOCK_ATTEMPTS = 3
    private const val STABLE_RUN_MS = 20_000L

    /** Owner maintenance window after a PIN exit (committee: 10 min). */
    private const val MAINTENANCE_WINDOW_MS = 10L * 60L * 1000L

    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, KioskAdminReceiver::class.java)

    private fun dpm(context: Context): DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True when the app holds the Device Owner role on this device. */
    fun isDeviceOwner(context: Context): Boolean = runCatching {
        dpm(context).isDeviceOwnerApp(context.packageName)
    }.getOrDefault(false)

    /** The owner's in-app switch (Settings → وضع التابلت). */
    fun isArmed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ARMED, false)

    fun setArmed(context: Context, armed: Boolean) {
        prefs(context).edit().putBoolean(KEY_ARMED, armed).apply()
    }

    fun isLockTaskActive(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }

    /**
     * Applies the full dedicated-device policy set. No-op unless the
     * app is Device Owner — every call is best-effort so one OEM's
     * refusal of a single restriction never aborts the rest.
     */
    fun applyPolicies(context: Context) {
        if (!isDeviceOwner(context)) return
        val dpm = dpm(context)
        val admin = adminComponent(context)
        val pkg = context.packageName
        runCatching { dpm.setLockTaskPackages(admin, arrayOf(pkg)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                dpm.setLockTaskFeatures(
                    admin,
                    DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
                )
            }
        }
        runCatching { dpm.setStatusBarDisabled(admin, true) }
        runCatching { dpm.setKeyguardDisabled(admin, true) }
        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT) }
        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET) }
        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_ADD_USER) }
        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS) }
        runCatching { dpm.setUninstallBlocked(admin, pkg, true) }
        runCatching {
            val homeFilter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addPersistentPreferredActivity(
                admin, homeFilter, ComponentName(context, MainActivity::class.java)
            )
        }
    }

    /** Reverses [applyPolicies] (used before removing the owner role). */
    fun clearPolicies(context: Context) {
        if (!isDeviceOwner(context)) return
        val dpm = dpm(context)
        val admin = adminComponent(context)
        val pkg = context.packageName
        runCatching { dpm.setLockTaskPackages(admin, emptyArray()) }
        runCatching { dpm.setStatusBarDisabled(admin, false) }
        runCatching { dpm.setKeyguardDisabled(admin, false) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_ADD_USER) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS) }
        runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
        runCatching { dpm.clearPackagePersistentPreferredActivities(admin, pkg) }
    }

    fun enterLockTask(activity: Activity) {
        applyPolicies(activity)
        runCatching {
            if (!isLockTaskActive(activity)) activity.startLockTask()
        }
    }

    fun exitLockTask(activity: Activity) {
        runCatching {
            if (isLockTaskActive(activity)) activity.stopLockTask()
        }
    }

    /**
     * PIN-gated maintenance exit (Settings): leaves Lock Task and
     * suppresses [maybeAutoLock] for [MAINTENANCE_WINDOW_MS], so the
     * owner can reach Wi-Fi/printer/system panels without the terminal
     * re-locking mid-task. The mode stays armed — after the window,
     * the next resume locks again.
     */
    fun exitForMaintenance(activity: Activity) {
        prefs(activity).edit()
            .putLong(KEY_MAINTENANCE_UNTIL, System.currentTimeMillis() + MAINTENANCE_WINDOW_MS)
            .apply()
        exitLockTask(activity)
    }

    fun isInMaintenance(context: Context): Boolean =
        System.currentTimeMillis() < prefs(context).getLong(KEY_MAINTENANCE_UNTIL, 0L)

    /**
     * Called from MainActivity.onResume: re-locks automatically when
     * the mode is armed and the role is held — this is what brings the
     * terminal back after every reboot, crash or maintenance exit.
     * The crash-loop guard counts consecutive lock entries that never
     * reached a stable 20-second run; past the cap, this session is
     * left unlocked on purpose.
     */
    fun maybeAutoLock(activity: Activity) {
        if (!isArmed(activity) || !isDeviceOwner(activity)) return
        if (isInMaintenance(activity)) return
        if (isLockTaskActive(activity)) return
        val p = prefs(activity)
        val attempts = p.getInt(KEY_LOCK_ATTEMPTS, 0) + 1
        p.edit().putInt(KEY_LOCK_ATTEMPTS, attempts).apply()
        if (attempts > MAX_LOCK_ATTEMPTS) {
            p.edit().putInt(KEY_LOCK_ATTEMPTS, 0).apply()
            return
        }
        enterLockTask(activity)
        Handler(Looper.getMainLooper()).postDelayed({
            prefs(activity).edit().putInt(KEY_LOCK_ATTEMPTS, 0).apply()
        }, STABLE_RUN_MS)
    }

    /**
     * Full, owner-initiated removal of the dedicated mode: policies
     * cleared, switch off, Device Owner role surrendered. The tablet
     * becomes an ordinary device again (app data is untouched).
     */
    fun removeDeviceOwner(context: Context) {
        if (!isDeviceOwner(context)) return
        clearPolicies(context)
        setArmed(context, false)
        prefs(context).edit().putLong(KEY_MAINTENANCE_UNTIL, 0L).apply()
        runCatching { dpm(context).clearDeviceOwnerApp(context.packageName) }
    }
}
