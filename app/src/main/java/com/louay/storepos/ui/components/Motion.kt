package com.louay.storepos.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.louay.storepos.util.SoundEvent

/**
 * Shared motion + sound plumbing (v1.10, owner: «حركات على كل الأيقونات
 * وأصوات للعمليات»). One system, adopted by the shared components
 * (GradientButton, PremiumCard, AnimatedIconButton, drawer rows, FABs),
 * so coverage is systematic rather than per-screen patches.
 *
 * Both locals are provided once at the app root: [LocalAnimationsEnabled]
 * mirrors the owner's master animation switch (calm mode — when off,
 * every wrapper degrades to its static Material behavior), and
 * [LocalSoundEffects] is the fire-and-forget sound sink wired to the
 * container's SoundManager.
 */
val LocalAnimationsEnabled = compositionLocalOf { true }
val LocalSoundEffects = staticCompositionLocalOf<(SoundEvent) -> Unit> { {} }

/**
 * THE one press spec (1.4-dev.7 motion pass): every button, icon
 * button, chip and clickable card in the app presses with THIS spring
 * and one of THESE scales — the per-call-site improvisations
 * (0.90/0.92/0.94/0.96/0.97/0.98 for the same kinds of element) are
 * retired. The spring is the v3 physical settle (damping 0.8 inside
 * the 0.75–0.85 band, stiffness 550 inside the 400–600 band, ~200ms).
 * The master switch ([LocalAnimationsEnabled]) degrades EVERY wrapper
 * in this file to a static no-op — no exceptions.
 */
object PressSpec {
    const val DampingRatio = 0.8f
    const val Stiffness = 550f

    /** Full-size buttons (primary/secondary/sand/danger/text). */
    const val Button = 0.96f

    /** Chips and category pills. */
    const val Chip = 0.94f

    /** Icon buttons, steppers, small circular actions. */
    const val Icon = 0.88f

    /** Clickable cards (a whisper — cards are big). */
    const val Card = 0.98f
}

/**
 * Bouncy press feedback: while [interactionSource] is pressed, the
 * content scales down to [pressedScale] and springs back — a soft,
 * physical tap feel (fast: the spring settles in ~200ms). A no-op scale
 * of 1f when animations are disabled. NOT for lazy-row internals beyond
 * the card/button press itself (list scroll performance is sacred).
 */
@Composable
fun Modifier.animatedPress(
    interactionSource: InteractionSource,
    pressedScale: Float = PressSpec.Icon
): Modifier {
    val animationsOn = LocalAnimationsEnabled.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (animationsOn && pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = PressSpec.DampingRatio,
            stiffness = PressSpec.Stiffness
        ),
        label = "pressScale"
    )
    return if (animationsOn) {
        this.graphicsLayer { scaleX = scale; scaleY = scale }
    } else {
        this
    }
}

/**
 * The app's standard icon button with the shared press bounce and a
 * CLICK sound on tap (the navigation/button event). Set [playClick] to
 * false when the button's own action already has a semantic sound
 * (delete, print, …) so one action never makes two sounds.
 */
@Composable
fun AnimatedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playClick: Boolean = true,
    content: @Composable () -> Unit
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val sounds = LocalSoundEffects.current
    IconButton(
        onClick = {
            if (playClick) sounds(SoundEvent.CLICK)
            onClick()
        },
        modifier = modifier.animatedPress(interaction),
        enabled = enabled,
        interactionSource = interaction,
        content = content
    )
}

/**
 * A one-shot pulse (1f → 1.28f → 1f, bouncy) retriggered whenever
 * [trigger] changes — e.g. the POS cart icon when the item count grows.
 * Returns the current scale to apply via graphicsLayer. Static 1f when
 * animations are disabled or on first composition.
 */
@Composable
fun rememberPulseScale(trigger: Any?): Float {
    val animationsOn = LocalAnimationsEnabled.current
    val scale = remember { Animatable(1f) }
    val firstRun = remember { booleanArrayOf(true) }
    LaunchedEffect(trigger) {
        if (firstRun[0]) {
            firstRun[0] = false
            return@LaunchedEffect
        }
        if (!animationsOn) return@LaunchedEffect
        scale.snapTo(1f)
        scale.animateTo(1.28f, spring(dampingRatio = 0.45f, stiffness = 550f))
        // Settle rides the soft layout spring (below the press band).
        scale.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 320f))
    }
    return scale.value
}
