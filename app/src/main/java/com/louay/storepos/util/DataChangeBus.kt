package com.louay.storepos.util

/**
 * One-way "the store's data just changed" signal (v1.10).
 *
 * Repositories call [ping] at the end of every successful mutation; the
 * single listener is the AutoBackupManager, which debounces a burst of
 * pings into ONE backup write. Deliberately minimal — a volatile lambda,
 * no flows — so a ping from any dispatcher is a no-throw no-op when
 * nobody listens (unit contexts, early process start).
 */
class DataChangeBus {
    @Volatile
    var listener: (() -> Unit)? = null

    fun ping() {
        runCatching { listener?.invoke() }
    }
}
