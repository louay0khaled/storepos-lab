package com.louay.storepos.kiosk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.louay.storepos.MainActivity

/**
 * Tablet 1.0 (experimental kiosk): after any reboot, a dedicated
 * tablet must land back in the app. The persistent HOME preference
 * (see [KioskManager.applyPolicies]) already routes the launcher
 * role here; this receiver is the belt-and-braces path for OEM
 * launchers that ask for HOME late or not at all. Once MainActivity
 * resumes, [KioskManager.maybeAutoLock] re-enters Lock Task.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!KioskManager.isArmed(context) || !KioskManager.isDeviceOwner(context)) return
        val launch = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }
    }
}
