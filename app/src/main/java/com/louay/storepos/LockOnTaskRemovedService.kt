package com.louay.storepos

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Lock hook (v1.9.2): the moment the owner swipes the app's task away from
 * Recents, the session locks — so the next entry asks for the PIN or the
 * fingerprint even though the process may technically still be alive.
 *
 * This is a plain started service on purpose: no threads, no work, no
 * foreground notification — it exists only so the system has a component
 * to deliver [onTaskRemoved] to. It complements MainActivity's
 * `onDestroy(isFinishing)` hook: on standard Android a Recents swipe
 * finishes the activity AND removes the task, but on stacks where the
 * activity is already gone (destroyed earlier under memory pressure, or
 * "don't keep activities" left only the process), this service is the
 * hook that still fires. Neither hook ever fires for mere backgrounding
 * — since v1.9.2 the app locks only when it is CLOSED, never while it
 * sits alive in the background.
 *
 * stopWithTask="false" in the manifest: the service must survive long
 * enough to receive this callback when its task is removed.
 */
class LockOnTaskRemovedService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Nothing to do while running — and if the system kills us, do not
        // resurrect: MainActivity starts us again on its next creation.
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Same-process application instance → the same container and the
        // same in-memory unlock flag the auth gate watches.
        (application as? StorePosApp)?.container?.sessionRepository?.lock()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }
}
