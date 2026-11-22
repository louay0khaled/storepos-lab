package com.louay.storepos.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Design v4 shape scale — «دافئ حرفي» (Warm Artisan, spec 2026-10-24):
 * everything one notch rounder than v3. Cards wear 28dp (the scale's
 * large), product tiles 24dp with 20dp photo insets, fields 20dp, sheets
 * take 32dp top corners and dialogs 28dp via the shared wrappers, and
 * buttons/chips are full pills (CircleShape at the call site). Depth is
 * no longer tonal alone — warm shadows (Components' warmShadow) define
 * the paper edges.
 */
val StorePosShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)
