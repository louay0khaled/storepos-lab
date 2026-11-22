package com.louay.storepos.data.session

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.louay.storepos.licensing.LicenseCore
import com.louay.storepos.licensing.SignedToken
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Subscription state for the POS gate. Active = a redeemed token's paid
 * window still covers today ([untilDay] is an epoch day); Trial = the 3
 * free calendar days from first run; Expired = neither. A redeemed token
 * grants its sealed days of selling (30 monthly / 365 annual) counted
 * from the redemption day — the "YYYY-MM" inside a token is only its
 * ISSUE month, never a validity window.
 */
sealed interface LicenseStatus {
    data class Active(val untilDay: Long) : LicenseStatus
    data class Trial(val daysLeft: Int) : LicenseStatus
    data class Expired(val wasActive: Boolean) : LicenseStatus
}

/** Selling (POS checkout) is the ONLY gated capability in the app. */
val LicenseStatus.canSell: Boolean
    get() = this is LicenseStatus.Active || this is LicenseStatus.Trial

/** Outcome of one activation attempt (see [LicenseManager.verify]). */
sealed interface VerifyResult {
    /** Redemption landed; [daysGranted] is what this credential added (30 monthly token, 365 annual token). */
    data class SUCCESS(val daysGranted: Long) : VerifyResult
    data object WRONG : VerifyResult
    data object ALREADY_USED : VerifyResult
    data class LOCKED(val minutesLeft: Int) : VerifyResult
    data object NO_PROFILE : VerifyResult
}

/** Outcome of a PIN-recovery identity check (see [LicenseManager.verifyIdentityOnly]). */
sealed interface IdentityCheckResult {
    data object MATCH : IdentityCheckResult
    data object NO_MATCH : IdentityCheckResult
    data object ALREADY_USED : IdentityCheckResult
    data class LOCKED(val minutesLeft: Int) : IdentityCheckResult
    data object NO_PROFILE : IdentityCheckResult
}

/**
 * Offline licensing engine: owns the trial/paid clocks, the
 * redeemed-token set, and the attempt throttle. Verification is fully
 * offline and rests on developer-signed Ed25519 tokens ([SignedToken])
 * alone — the only credential format the app accepts (owner order
 * 2026-11-02 removed the legacy shared-secret HMAC codes outright;
 * stored subscription state — the paid window and the redeemed set —
 * was deliberately untouched by that removal, so days already granted
 * stay granted). Tokens bind to the current profile identity; a
 * token's redemption is recorded by its token id ("T:…") in the
 * persisted comma-joined redeemed set.
 *
 * THE CLOCK. "Today" (effectiveDay) is the LATER of two independent day
 * counters, so neither can be wound back:
 *  1. the wall clock, clamped by a persisted max-seen day (rolling the
 *     date back never moves it; jumping it forward still counts, which
 *     only ever shortens the user's own trial), and
 *  2. an elapsed-realtime anchor: the app's lived uptime folded across
 *     reboots (BOOT_COUNT segments), persisted as a monotonic total that
 *     wall-clock edits cannot move at all. Setting the date back 3 days
 *     every 3 days therefore gains nothing — real lived days keep
 *     accumulating against the trial and the paid window.
 * Powered-off time counts on NEITHER counter (elapsedRealtime excludes
 * it), so switching the phone off never burns the trial.
 *
 * Honest residual limits: uninstall/reinstall wipes the persisted anchor
 * and starts a fresh trial (accepted — data is never held hostage, and
 * reinstalling loses the shop's whole database anyway); a clock set back
 * before the app's first-ever run is bounded only once the app has lived
 * real time under the anchor; within a single boot, pre-first-run uptime
 * is excluded by seeding the anchor at first observation.
 *
 * The state recomputes whenever the profile or the persisted license
 * prefs change (and at app start, when this manager is created); a
 * midnight rollover mid-session is picked up on the next
 * recompute/restart.
 */
class LicenseManager(
    context: Context,
    private val settingsRepository: SettingsRepository,
    private val sessionRepository: SessionRepository,
    scope: CoroutineScope
) {

    private val appContext: Context = context.applicationContext

    /**
     * Serializes EVERY license-prefs write (the state collector's clock
     * advances and [verify]'s redemption/throttle saves) so a collector
     * pass holding a pre-redemption snapshot can never land after — and
     * wipe — a redemption. All read-modify-write cycles on the license
     * prefs run under this one mutex.
     */
    private val writeMutex = Mutex()

    private val _state = MutableStateFlow<LicenseStatus>(LicenseStatus.Trial(daysLeft = 3))
    val state: StateFlow<LicenseStatus> = _state.asStateFlow()

    private val _profile = MutableStateFlow(SessionState())
    val profile: StateFlow<SessionState> = _profile.asStateFlow()

    init {
        scope.launch {
            combine(sessionRepository.session, settingsRepository.licensePrefs) { profile, prefs ->
                profile to prefs
            }.collect { (profile, prefs) ->
                _profile.value = profile
                val (status, updated) = compute(profile, prefs)
                // Persist ONLY meaningful advances. The elapsed anchor's
                // millisecond fields change on every observation; saving
                // them unconditionally would make every save emit fresh
                // prefs, which re-triggers this collector, which saves
                // again — an endless write loop that also opens a
                // read-modify-write race against verify(). Day-granular
                // changes, boot folds and coarse checkpoints are all
                // that ever need to reach disk (see shouldPersist).
                if (shouldPersist(updated, prefs)) {
                    writeMutex.withLock {
                        // Compare-and-swap: write only if the stored prefs
                        // are still the ones this pass was computed from.
                        // If verify() landed a redemption meanwhile, this
                        // stale pass must not overwrite it — the fresh
                        // emission from that save recomputes the status.
                        if (settingsRepository.licensePrefs.first() == prefs) {
                            settingsRepository.saveLicensePrefs(updated)
                        }
                    }
                }
                _state.value = status
            }
        }
    }

    /**
     * Pure status computation; the second element is the prefs copy with
     * both clocks advanced (first-run stamped once, last-seen and the
     * elapsed anchor moved forward only) for the caller to persist when
     * it differs.
     */
    private fun compute(profile: SessionState, prefs: LicensePrefs): Pair<LicenseStatus, LicensePrefs> {
        var p = foldElapsed(prefs)
        val today = LocalDate.now()
        val lastSeen = if (p.lastSeenDay > 0L) LocalDate.ofEpochDay(p.lastSeenDay) else today
        val wallClamped = if (today.isAfter(lastSeen)) today else lastSeen
        if (p.firstRunDay == 0L) p = p.copy(firstRunDay = wallClamped.toEpochDay())
        if (p.lastSeenDay != wallClamped.toEpochDay()) p = p.copy(lastSeenDay = wallClamped.toEpochDay())

        val effectiveDay = effectiveDayOf(p)
        val status = when {
            p.paidUntilDay >= effectiveDay ->
                LicenseStatus.Active(untilDay = p.paidUntilDay)

            effectiveDay <= p.firstRunDay + 2 ->
                LicenseStatus.Trial(daysLeft = (p.firstRunDay + 3 - effectiveDay).toInt())

            else -> LicenseStatus.Expired(wasActive = p.paidUntilDay >= 0L)
        }
        return status to p
    }

    /**
     * Whether advancing [from] to [to] is worth a disk write: a day-level
     * field changed (first run, last seen, paid window, redeemed set,
     * throttle), the boot segment folded, the anchor crossed into a new
     * whole day, or it grew by at least [ANCHOR_CHECKPOINT_MS] since the
     * persisted value (bounds what a process kill can rewind the anchor
     * by, without writing on every observation).
     */
    private fun shouldPersist(to: LicensePrefs, from: LicensePrefs): Boolean =
        to.firstRunDay != from.firstRunDay ||
            to.lastSeenDay != from.lastSeenDay ||
            to.paidUntilDay != from.paidUntilDay ||
            to.redeemedMonths != from.redeemedMonths ||
            to.fails != from.fails ||
            to.lockoutUntil != from.lockoutUntil ||
            to.bootCount != from.bootCount ||
            to.totalElapsedMs / MILLIS_PER_DAY != from.totalElapsedMs / MILLIS_PER_DAY ||
            to.totalElapsedMs - from.totalElapsedMs >= ANCHOR_CHECKPOINT_MS

    /**
     * The single derivation of "today" used by the status AND by
     * [verify]: the later of the wall-clamped day and the elapsed-anchor
     * day (firstRunDay + whole lived days). Expects prefs whose clocks
     * have been advanced by [compute]/[foldElapsed] in this pass.
     */
    private fun effectiveDayOf(p: LicensePrefs): Long {
        val elapsedDays = p.totalElapsedMs / MILLIS_PER_DAY
        return maxOf(p.lastSeenDay, p.firstRunDay + elapsedDays)
    }

    /**
     * Folds one elapsed-realtime observation into the persisted anchor.
     * Segments are per-boot: when BOOT_COUNT has advanced past the stored
     * observation, the previous boot closes at its last observed elapsed
     * and folds into [LicensePrefs.accumElapsedMs]; the fresh boot is
     * then re-based at this observation (its pre-observation uptime is
     * not app-lived time). The candidate total (accum + current elapsed)
     * is clamped by the persisted total, which therefore never decreases.
     * The very first observation only seeds the anchor (accum starts as
     * the negative of the current elapsed) so uptime from BEFORE the app
     * existed is never counted against the trial; if BOOT_COUNT is
     * unavailable (-1), the persisted-max total still bounds the elapsed
     * within this boot and totals/days never go negative.
     */
    private fun foldElapsed(prefs: LicensePrefs): LicensePrefs {
        val nowElapsed = SystemClock.elapsedRealtime()
        val boot = runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT)
        }.getOrDefault(-1)

        if (prefs.lastElapsedMs < 0L) {
            // First-ever observation: seed only — count nothing yet.
            return prefs.copy(
                accumElapsedMs = -nowElapsed,
                bootCount = if (boot >= 0) boot else prefs.bootCount,
                lastElapsedMs = nowElapsed,
                totalElapsedMs = maxOf(prefs.totalElapsedMs, 0L)
            )
        }

        var accum = prefs.accumElapsedMs
        if (boot >= 0 && prefs.bootCount >= 0 && boot > prefs.bootCount && prefs.lastElapsedMs >= 0L) {
            accum += prefs.lastElapsedMs
            accum -= nowElapsed
        }
        val candidate = accum + nowElapsed
        val total = maxOf(candidate, prefs.totalElapsedMs)
        return prefs.copy(
            accumElapsedMs = accum,
            bootCount = if (boot >= 0) boot else prefs.bootCount,
            lastElapsedMs = nowElapsed,
            totalElapsedMs = total
        )
    }

    /**
     * Checks a typed/pasted credential against the current profile
     * identity. Only a signed token ([SignedToken]) can redeem: it is
     * verified by its Ed25519 signature and grants the days sealed
     * inside it (30 or 365). Its ISSUE month must fall inside the
     * window spanning the previous month through 12 months ahead of the
     * effective day's month: the window absorbs clock skew between the
     * generator and the buyer's device, and lets a buyer who prepaid
     * credentials ahead enter them the same day (each still redeems
     * exactly once and stacks its days). A credential that was already
     * redeemed is [VerifyResult.ALREADY_USED] (each pays once;
     * re-typing it is not a wrong-code attempt and does not feed the
     * throttle). A fresh redemption extends the paid window by the
     * credential's days: paidUntilDay = max(paidUntilDay,
     * effectiveDay − 1) + days, so renewing early stacks onto the
     * remaining window instead of wasting it. The identity snapshot is
     * stored as a redemption record only — paid days stay honored even
     * if the owner later edits the shop name/phone (future credentials
     * simply bind to the new identity). Failures count toward a
     * lockout: 5 fails → 15 minutes, 8 fails → 60 minutes.
     */
    suspend fun verify(rawCode: String): VerifyResult =
        writeMutex.withLock { verifyLocked(rawCode) }

    /**
     * Wave C task 6 — PIN recovery, identity proof WITHOUT redemption:
     * checks a typed token against the current profile identity over
     * the same issue-month window as [verify] (−1..+12 months), but
     * NEVER grants paid days and NEVER marks the credential redeemed —
     * a token used to recover a forgotten PIN stays fully redeemable
     * afterwards for its paid days (30, or 365 for an annual token). A
     * credential that is already redeemed is
     * [IdentityCheckResult.ALREADY_USED]: recovery needs a FRESH token
     * from the developer, so a token that leaked or was forwarded after
     * use cannot reopen the lock. Failed attempts feed the SAME
     * throttle counters as [verify] (5 fails → 15 min, 8 fails → 60
     * min), so recovery cannot be brute-forced around the activation
     * throttle; only the paid-day / redeemed-set writes are skipped.
     * The PIN itself is never read, logged or returned here — the
     * caller clears it with SessionRepository.setPin only on MATCH.
     */
    suspend fun verifyIdentityOnly(rawCode: String): IdentityCheckResult =
        writeMutex.withLock {
            val prefs = settingsRepository.licensePrefs.first()
            val nowMs = System.currentTimeMillis()
            if (nowMs < prefs.lockoutUntil) {
                return@withLock IdentityCheckResult.LOCKED(
                    minutesLeft = ceilMinutes(prefs.lockoutUntil - nowMs)
                )
            }
            val profile = sessionRepository.session.first()
            if (profile.storeName.isBlank() || profile.ownerPhone.isBlank()) {
                return@withLock IdentityCheckResult.NO_PROFILE
            }
            val (_, base) = compute(profile, prefs)
            val effectiveMonth = YearMonth.from(LocalDate.ofEpochDay(effectiveDayOf(base)))
            val redeemed = base.redeemedMonths
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            // Signed tokens are accepted for identity proof on the same
            // terms as redemption (genuine signature + this shop's
            // identity + issue month inside the −1..+12 window), minus
            // the redemption itself: nothing is marked used, no paid
            // day moves. A spent token is ALREADY_USED.
            val token = SignedToken.parse(rawCode)
            if (token != null) {
                return@withLock if (
                    SignedToken.verify(token) && tokenBindingOk(token, profile, effectiveMonth)
                ) {
                    if (token.redemptionId in redeemed) {
                        IdentityCheckResult.ALREADY_USED
                    } else {
                        IdentityCheckResult.MATCH
                    }
                } else {
                    identityFailure(base, nowMs)
                }
            }
            // No signed token in the input: identity proof fails here
            // (same throttle as verify(), minus any license write).
            return@withLock identityFailure(base, nowMs)
        }

    private suspend fun verifyLocked(rawCode: String): VerifyResult {
        val prefs = settingsRepository.licensePrefs.first()
        val nowMs = System.currentTimeMillis()
        if (nowMs < prefs.lockoutUntil) {
            return VerifyResult.LOCKED(minutesLeft = ceilMinutes(prefs.lockoutUntil - nowMs))
        }
        val profile = sessionRepository.session.first()
        if (profile.storeName.isBlank() || profile.ownerPhone.isBlank()) {
            return VerifyResult.NO_PROFILE
        }
        // Advance both clocks exactly as the status computation does, so
        // the day/month window below is the same one the status shows.
        val (_, base) = compute(profile, prefs)
        val effectiveDay = effectiveDayOf(base)
        val effectiveMonth = YearMonth.from(LocalDate.ofEpochDay(effectiveDay))
        val redeemed = base.redeemedMonths
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        // Signed tokens are the ONLY credential judged here, by their
        // own rules alone. Genuine signature + identity binding + issue
        // month in the −1..+12 window; the granted days come from
        // inside the signature (30 monthly / 365 annual) and land on
        // the stacking rule below. Single use is enforced by the
        // token's redemption id in the redeemed set.
        val token = SignedToken.parse(rawCode)
        if (token != null) {
            if (!SignedToken.verify(token) || !tokenBindingOk(token, profile, effectiveMonth)) {
                return verifyFailure(base, nowMs)
            }
            if (token.redemptionId in redeemed) return VerifyResult.ALREADY_USED
            val newUntil = maxOf(base.paidUntilDay, effectiveDay - 1) + token.days
            settingsRepository.saveLicensePrefs(
                base.copy(
                    paidUntilDay = newUntil,
                    redeemedMonths = (redeemed + token.redemptionId).joinToString(","),
                    name = profile.storeName,
                    phone = profile.ownerPhone,
                    fails = 0,
                    lockoutUntil = 0L
                )
            )
            return VerifyResult.SUCCESS(daysGranted = token.days.toLong())
        }
        // Anything that is not a signed token is simply a failed attempt.
        return verifyFailure(base, nowMs)
    }

    /**
     * The binding test a signed token must pass beyond its signature:
     * the payload's identity equals the CURRENT profile identity under
     * the same canonicalization the generator applied, and its issue
     * month sits inside the acceptance window (−1..+12 months around
     * the effective month) — the window absorbs generator/device clock
     * skew and keeps prepaid credentials enterable.
     */
    private fun tokenBindingOk(
        token: SignedToken.Parsed,
        profile: SessionState,
        effectiveMonth: YearMonth
    ): Boolean {
        if (token.name != LicenseCore.normalizeShopName(profile.storeName)) return false
        if (token.phone != LicenseCore.normalizePhone(profile.ownerPhone)) return false
        val month = runCatching { YearMonth.parse(token.issueMonth) }.getOrNull() ?: return false
        val first = effectiveMonth.plusMonths(ISSUE_WINDOW_PAST.toLong())
        val last = effectiveMonth.plusMonths(ISSUE_WINDOW_FUTURE.toLong())
        return !month.isBefore(first) && !month.isAfter(last)
    }

    /**
     * Shared failed-attempt bookkeeping for BOTH verification entry
     * points and BOTH credential formats: increments the fail counter,
     * arms the lockout (5 fails → 15 minutes, 8 fails → 60 minutes),
     * persists, and reports the lockout length when one just triggered.
     */
    private fun throttleAfterFailure(base: LicensePrefs, nowMs: Long): Pair<LicensePrefs, Int> {
        val fails = base.fails + 1
        var lockoutUntil = base.lockoutUntil
        var triggeredMinutes = 0
        when {
            fails >= 8 -> {
                lockoutUntil = nowMs + 60 * 60_000L
                triggeredMinutes = 60
            }
            fails >= 5 -> {
                lockoutUntil = nowMs + 15 * 60_000L
                triggeredMinutes = 15
            }
        }
        return base.copy(fails = fails, lockoutUntil = lockoutUntil) to triggeredMinutes
    }

    /** Persists one failed redemption attempt and shapes its result. */
    private suspend fun verifyFailure(base: LicensePrefs, nowMs: Long): VerifyResult {
        val (updated, minutes) = throttleAfterFailure(base, nowMs)
        settingsRepository.saveLicensePrefs(updated)
        return if (minutes > 0) {
            VerifyResult.LOCKED(minutesLeft = minutes)
        } else {
            VerifyResult.WRONG
        }
    }

    /** Persists one failed identity attempt and shapes its result. */
    private suspend fun identityFailure(base: LicensePrefs, nowMs: Long): IdentityCheckResult {
        val (updated, minutes) = throttleAfterFailure(base, nowMs)
        settingsRepository.saveLicensePrefs(updated)
        return if (minutes > 0) {
            IdentityCheckResult.LOCKED(minutesLeft = minutes)
        } else {
            IdentityCheckResult.NO_MATCH
        }
    }

    private fun ceilMinutes(msLeft: Long): Int =
        ((msLeft + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

    private companion object {
        const val MILLIS_PER_DAY: Long = 86_400_000L

        /** Coarse persistence checkpoint for the elapsed anchor (5 min). */
        const val ANCHOR_CHECKPOINT_MS: Long = 300_000L

        /** Issue-month acceptance window, relative to the effective month. */
        const val ISSUE_WINDOW_PAST: Int = -1
        const val ISSUE_WINDOW_FUTURE: Int = 12
    }
}
