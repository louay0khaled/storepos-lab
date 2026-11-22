package com.louay.storepos.ui.designsystem

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Design-system facade — OVERLAYS + BRAND (sheets, dialogs, scanner,
 * brand mark). Delegation wrappers over ui.components — see
 * Primitives.kt for the contract.
 */
import androidx.compose.ui.graphics.vector.ImageVector

import com.louay.storepos.ui.components.AppSheet as ComponentsAppSheet
import com.louay.storepos.ui.components.AppDialog as ComponentsAppDialog
import com.louay.storepos.ui.components.BarcodeScannerDialog as ComponentsBarcodeScannerDialog
import com.louay.storepos.ui.components.BrandMark as ComponentsBrandMark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit
) = ComponentsAppSheet(onDismissRequest = onDismissRequest, modifier = modifier, sheetState = sheetState, content = content)

@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    dismissText: String? = "إلغاء",
    onDismiss: (() -> Unit)? = null,
    kind: AppDialogKind = AppDialogKind.Confirm,
    confirmEnabled: Boolean = true
) = ComponentsAppDialog(onDismissRequest = onDismissRequest, title = title, confirmText = confirmText, onConfirm = onConfirm, modifier = modifier, message = message, content = content, dismissText = dismissText, onDismiss = onDismiss, kind = kind, confirmEnabled = confirmEnabled)

@Composable
fun BarcodeScannerDialog(
    continuous: Boolean,
    feedback: String? = null,
    onCode: (String) -> Unit,
    onDismiss: () -> Unit
) = ComponentsBarcodeScannerDialog(continuous = continuous, feedback = feedback, onCode = onCode, onDismiss = onDismiss)

@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) = ComponentsBrandMark(modifier = modifier, tint = tint)

typealias AppDialogKind = com.louay.storepos.ui.components.AppDialogKind

/** The storefront brand glyph (delegates to the components original). */
val BrandStorefront: ImageVector
    get() = com.louay.storepos.ui.components.BrandStorefront
