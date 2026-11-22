package com.louay.storepos.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The StorePOS brand mark (v1.9 — the luxury identity): an elegant shopping
 * bag drawn with the fewest possible strokes — a round handle arc, a
 * softly-rounded bag body, and a slim diamond cut out of its center
 * (EvenOdd hole). One strong shape, generous negative space, no text —
 * it reads «رقي واحترافية» at any size. Same geometry as the launcher
 * foreground (res/drawable/ic_launcher_foreground.xml, where it is rendered
 * in layered golds on deep ink) so the app icon and the in-app mark are one
 * identity. Here the fill is solid black; [Icon] applies the requested tint,
 * and the handle is a stroke path in the same tint.
 */
val BrandStorefront: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "BrandBag",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Handle: a single round arc above the bag mouth.
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.3f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(8.44f, 10.67f)
            curveTo(8.44f, 6.67f, 15.56f, 6.67f, 15.56f, 10.67f)
        }
        // Bag body with the diamond negative-space cutout.
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd
        ) {
            moveTo(6.89f, 9.78f)
            lineTo(17.11f, 9.78f)
            lineTo(18.22f, 19.11f)
            quadTo(18.44f, 20.89f, 16.44f, 20.89f)
            lineTo(7.56f, 20.89f)
            quadTo(5.56f, 20.89f, 5.78f, 19.11f)
            close()
            // Diamond (EvenOdd hole in the body).
            moveTo(12f, 13.33f)
            lineTo(13.33f, 15.33f)
            lineTo(12f, 17.33f)
            lineTo(10.67f, 15.33f)
            close()
        }
    }.build()
}

/** Renders the [BrandStorefront] mark; size comes from [modifier] (e.g. Modifier.size(34.dp)). */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    Icon(
        imageVector = BrandStorefront,
        contentDescription = null,
        modifier = modifier,
        tint = tint
    )
}
