package com.louay.storepos.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Wave C task 4 — GENERALIZED structural loading states, beside the
 * existing [EmptyState] and the error [EmptyState] branches.
 *
 * The 1.5-A1 contract (loading ≠ empty, error ≠ empty) already exists
 * on POS / Inventory / Invoices, but the loading branch was a bare
 * centered [androidx.compose.material3.CircularProgressIndicator] —
 * no hint of the layout coming, and on Invoices there was no error
 * branch at all. These skeletons mirror the shape of the content that
 * will replace them (rows for list screens, tiles for grid screens)
 * using the existing [ShimmerBox] pulse, which already honours the
 * motion master switch (static mid-alpha when motion is off).
 *
 * Rules, carried from the task: a skeleton NEVER replaces an error —
 * the error branch stays first in every screen's `when`; and a DB
 * failure must surface as an error state, never as an empty list (see
 * the `.catch` on InvoicesViewModel.entries, mirroring the POS /
 * Inventory pattern).
 */
@Composable
fun ListSkeleton(
    count: Int = 6,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count) {
            ShimmerBox(Modifier.fillMaxWidth().height(88.dp))
        }
    }
}

@Composable
fun GridSkeleton(
    columns: Int,
    count: Int = 6,
    modifier: Modifier = Modifier
) {
    val safeColumns = columns.coerceAtLeast(1)
    Column(
        modifier = modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ListSkeletonRows(count, safeColumns)
    }
}

@Composable
private fun ListSkeletonRows(count: Int, columns: Int) {
    val rows = (count + columns - 1) / columns
    repeat(rows) { row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            repeat(columns) { col ->
                val index = row * columns + col
                if (index < count) {
                    ShimmerBox(Modifier.weight(1f).height(190.dp))
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
