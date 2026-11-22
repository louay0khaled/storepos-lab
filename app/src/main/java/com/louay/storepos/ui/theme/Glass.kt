package com.louay.storepos.ui.theme

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush

/**
 * The identity backdrop: a soft gradient world built from the ACTIVE
 * identity's own colors — its background washed with hints of its primary
 * and secondary. A slow 24s drift cross-fades behind all content (one
 * alpha blend of an already-composited layer — it never enters the POS
 * scrolling path). Rendered once at the app root.
 */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier) {
    val dark = LocalDarkTheme.current
    // 1.4-dev.7: the 24s drift is motion — the owner's master switch
    // freezes the backdrop to its single static gradient, no exceptions.
    val animationsOn = com.louay.storepos.ui.designsystem.LocalAnimationsEnabled.current
    val identity = BrandIdentities.getValue(LocalAppTheme.current)
    val base = if (dark) identity.dark else identity.light
    val transition = rememberInfiniteTransition(label = "glassBackdrop")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000), RepeatMode.Reverse),
        label = "glassDrift"
    )
    val colors = listOf(
        base.background,
        mixColors(base.background, base.primary, 0.10f),
        mixColors(base.background, base.secondary, 0.08f),
        base.background
    )
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(colors))
        )
        if (animationsOn) {
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(drift)
                    .background(Brush.linearGradient(colors.reversed()))
            )
        }
    }
}
