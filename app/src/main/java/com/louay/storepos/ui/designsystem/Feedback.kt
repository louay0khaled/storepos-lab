package com.louay.storepos.ui.designsystem

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp

/**
 * Design-system facade — FEEDBACK (empty states, skeletons, shimmer,
 * press/pulse motion). Delegation wrappers over ui.components — see
 * Primitives.kt for the contract.
 */

import com.louay.storepos.ui.components.EmptyState as ComponentsEmptyState
import com.louay.storepos.ui.components.ShimmerBox as ComponentsShimmerBox
import com.louay.storepos.ui.components.ListSkeleton as ComponentsListSkeleton
import com.louay.storepos.ui.components.GridSkeleton as ComponentsGridSkeleton
import com.louay.storepos.ui.components.AnimatedIconButton as ComponentsAnimatedIconButton
import com.louay.storepos.ui.components.rememberPulseScale as ComponentsrememberPulseScale
import com.louay.storepos.ui.components.warmShadow as ComponentsWarmShadow
import com.louay.storepos.ui.components.entranceRise as ComponentsEntranceRise
import com.louay.storepos.ui.components.animatedPress as ComponentsAnimatedPress

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    hint: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionIcon: ImageVector? = null
) = ComponentsEmptyState(icon = icon, title = title, hint = hint, modifier = modifier, actionLabel = actionLabel, onAction = onAction, actionIcon = actionIcon)

@Composable
fun ShimmerBox(modifier: Modifier = Modifier) = ComponentsShimmerBox(modifier = modifier)

@Composable
fun ListSkeleton(
    count: Int = 6,
    modifier: Modifier = Modifier
) = ComponentsListSkeleton(count = count, modifier = modifier)

@Composable
fun GridSkeleton(
    columns: Int,
    count: Int = 6,
    modifier: Modifier = Modifier
) = ComponentsGridSkeleton(columns = columns, count = count, modifier = modifier)

@Composable
fun AnimatedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playClick: Boolean = true,
    content: @Composable () -> Unit
) = ComponentsAnimatedIconButton(onClick = onClick, modifier = modifier, enabled = enabled, playClick = playClick, content = content)

@Composable
fun rememberPulseScale(trigger: Any?): Float = ComponentsrememberPulseScale(trigger = trigger)

fun Modifier.warmShadow(
    elevation: Dp,
    shape: Shape,
    tint: Color,
    spotAlpha: Float = 0.24f,
    ambientAlpha: Float = 0.16f
): Modifier = ComponentsWarmShadow(elevation = elevation, shape = shape, tint = tint, spotAlpha = spotAlpha, ambientAlpha = ambientAlpha)

@Composable
fun Modifier.entranceRise(itemKey: Any, index: Int, seen: MutableSet<Any>): Modifier = ComponentsEntranceRise(itemKey = itemKey, index = index, seen = seen)

@Composable
fun Modifier.animatedPress(
    interactionSource: InteractionSource,
    pressedScale: Float = PressSpec.Icon
): Modifier = ComponentsAnimatedPress(interactionSource = interactionSource, pressedScale = pressedScale)
