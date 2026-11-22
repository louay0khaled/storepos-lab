package com.louay.storepos.ui.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween

/**
 * THE motion policy (1.5 Stage C, committee §b — binding for every
 * screen, enforced by the shared components rather than taste):
 *
 * - ONE spring system: [PressSpec] (damping 0.8 / stiffness 550) for
 *   every press in the app; no per-screen spring improvisation.
 * - Money NEVER rolls, counts or crossfades: a money figure appears at
 *   100% opacity from frame 0. Feedback for a changed total is a
 *   120ms scale pulse on its CONTAINER, never an animation of the
 *   number itself.
 * - Entrances are a single 120ms rise+fade ([EntranceMillis]), capped
 *   at the first [EntranceCap] items, with NO stagger.
 * - Motion tiers follow the device: the LOW tier (the app's calm /
 *   reduced-motion setting and low-RAM devices) runs entrances at
 *   0ms — content simply appears.
 * - No blur effects anywhere, ever.
 */
object MotionPolicy {
    /** Entrance duration for the standard tier. */
    const val EntranceMillis = 120

    /** The LOW tier's entrance duration: none. */
    const val EntranceMillisLowTier = 0

    /** Entrances animate at most this many items per list. */
    const val EntranceCap = 8

    /** Total-container pulse duration when the POS total changes. */
    const val TotalPulseMillis = 120

    /** The shared entrance easing. */
    val EntranceEasing = FastOutSlowInEasing

    /** The shared entrance tween (duration per the active tier). */
    fun entranceTween(lowTier: Boolean) =
        tween<Float>(
            durationMillis = if (lowTier) EntranceMillisLowTier else EntranceMillis,
            easing = EntranceEasing
        )
}
