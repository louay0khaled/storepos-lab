package com.louay.storepos.ui.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.louay.storepos.data.ai.TOOL_ADJUST_STOCK
import com.louay.storepos.data.ai.TOOL_CHANGE_SETTING
import com.louay.storepos.data.ai.TOOL_CREATE_CUSTOMER
import com.louay.storepos.data.ai.TOOL_CREATE_PRODUCT
import com.louay.storepos.data.ai.TOOL_CREATE_PURCHASE
import com.louay.storepos.data.ai.TOOL_CREATE_RETURN
import com.louay.storepos.data.ai.TOOL_CREATE_SALE
import com.louay.storepos.data.ai.TOOL_CREATE_SUPPLIER
import com.louay.storepos.data.ai.TOOL_PRINT_INVOICE
import com.louay.storepos.data.ai.TOOL_RECORD_CUSTOMER_PAYMENT
import com.louay.storepos.data.ai.TOOL_RECORD_SUPPLIER_PAYMENT
import com.louay.storepos.data.ai.TOOL_UPDATE_PRODUCT
import com.louay.storepos.data.local.AiActionDao
import com.louay.storepos.data.local.AiActionEntity
import com.louay.storepos.data.local.AiActionStatus
import com.louay.storepos.ui.designsystem.BalanceChip
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.ListSkeleton
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.theme.contentMaxWidth
import com.louay.storepos.ui.theme.rememberSizeClass
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.CancellationException

/**
 * «سجل إجراءات المساعد» — the Wave-4 audit screen (spec §5): a
 * READ-ONLY chronological view (newest first, the DAO's own order) of
 * the `ai_actions` table that [com.louay.storepos.data.ai.AiWriteTools]
 * has been writing since DB v12. One row per proposal decision:
 * EXECUTED / CANCELLED / FAILED (and UNDONE, rendered if a future
 * round ever writes it). Pure display — this screen writes NOTHING.
 *
 * WHY THERE IS NO UNDO BUTTON (deliberate, owner-gated deferral):
 * `reversibleJson` is NOT one general format. Reading every executor
 * in AiWriteTools shows a bespoke payload per tool `kind`:
 *  - true prior values exist for only 3 of 12 tools —
 *    update_product (full prior field set), change_setting
 *    (key + oldValue), adjust_stock (previousQty only);
 *  - sale / purchase / create_product / create_customer /
 *    create_supplier / return store ONLY the created row's id, and no
 *    delete-invoice / delete-purchase / reverse-return operation
 *    exists in any repository today;
 *  - customer_payment / supplier_payment store no payment-row id at
 *    all — only an ambiguous (party, amount, executedAtMs) triple —
 *    and no delete-payment operation exists either;
 *  - print stores null by design (nothing to reverse).
 * On top of that, [AiActionDao] is append-only by design (insert +
 * queries only — no @Update), so a row cannot even be flipped to
 * UNDONE from the UI layer. A generic «تراجع» here would have to
 * invent per-tool money/stock inverses against the pinned-ledger law
 * («كل شي لحال») — that is a dedicated round of its own (per-tool
 * inverse + safety audit + DAO update), NOT something to improvise
 * behind one button. Until then the honest surface is: status is
 * shown, no fake undo affordance exists, and corrections happen in
 * the app's ordinary screens (return / counter-payment / edit),
 * exactly as the header note on this screen says.
 */
@Composable
fun AiActionsScreen(
    dao: AiActionDao,
    onBack: () -> Unit
) {
    // null = not loaded yet (skeleton), distinct from a loaded empty
    // list — the 1.5-A1 rule: loading never impersonates empty.
    var actions by remember { mutableStateOf<List<AiActionEntity>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }

    // A Room Flow failure terminates collection, so «إعادة المحاولة»
    // is a genuine re-collection: bumping the tick restarts this
    // effect from the loading state.
    LaunchedEffect(retryTick) {
        actions = null
        loadError = null
        try {
            dao.observeAll().collect { rows ->
                actions = rows
                loadError = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashTrap.recordNonFatal(e, "ai_actions_observe")
            loadError = "حدث خطأ أثناء قراءة سجل الإجراءات"
        }
    }

    val sizeClass = rememberSizeClass()
    val maxWidth = contentMaxWidth(sizeClass)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = maxWidth)
        ) {
            // Header — the detail screens' own anatomy (PurchaseDetail):
            // back IconButton (48dp) + headlineSmall title.
            Row(
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "رجوع"
                    )
                }
                Text(
                    "سجل إجراءات المساعد",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            // The honest scope note: this log is for review and
            // accountability; it carries no action of its own.
            Text(
                "سجلّ للاطّلاع والمساءلة — تصحيح أي إجراء يتم من شاشات التطبيق العادية.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.screen)
            )
            Spacer(Modifier.height(Spacing.sm))

            val rows = actions
            when {
                // Error FIRST (a DB failure is an error state, never
                // an empty log) — the Invoices branch order verbatim.
                loadError != null -> EmptyState(
                    icon = Icons.Filled.ErrorOutline,
                    title = "تعذّر تحميل سجل الإجراءات",
                    hint = loadError,
                    actionLabel = "إعادة المحاولة",
                    onAction = { retryTick++ },
                    modifier = Modifier.weight(1f)
                )
                rows == null -> ListSkeleton(modifier = Modifier.weight(1f))
                rows.isEmpty() -> EmptyState(
                    icon = Icons.Filled.History,
                    title = "لا إجراءات بعد",
                    hint = "كل إجراء يقترحه المساعد وتُحسم بطاقته يظهر هنا",
                    modifier = Modifier.weight(1f)
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(
                        horizontal = Spacing.screen,
                        vertical = Spacing.sm
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(
                        items = rows,
                        key = { it.id },
                        contentType = { "ai_action" }
                    ) { action ->
                        AiActionRow(action)
                    }
                }
            }
        }
    }
}

/** One audit row: tool title + status chip, the stored human summary, the owner's command, and the numeric date/time. */
@Composable
private fun AiActionRow(action: AiActionEntity) {
    WarmCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                aiToolLabel(action.toolName),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            BalanceChip(
                text = aiStatusLabel(action.status),
                debt = action.status == AiActionStatus.FAILED,
                settled = action.status == AiActionStatus.EXECUTED
            )
        }
        if (action.resultSummary.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                action.resultSummary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (action.commandText.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "الأمر: «${action.commandText}»",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            // Owner date law: numeric yyyy/MM/dd + time, Western digits
            // — the shared Numbers formatter (Locale.US) verbatim.
            Numbers.formatDateTime(action.createdAtMs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Human Arabic title per write tool; an unknown (future/restored) tool falls back to its stored raw name — never a guess. */
private fun aiToolLabel(toolName: String): String = when (toolName) {
    TOOL_CREATE_SALE -> "بيعة جديدة"
    TOOL_RECORD_CUSTOMER_PAYMENT -> "تسديد دين زبون"
    TOOL_CREATE_RETURN -> "مرتجع"
    TOOL_PRINT_INVOICE -> "طباعة فاتورة"
    TOOL_CREATE_PRODUCT -> "إضافة منتج"
    TOOL_UPDATE_PRODUCT -> "تعديل منتج"
    TOOL_ADJUST_STOCK -> "تسوية مخزون"
    TOOL_CREATE_PURCHASE -> "فاتورة شراء"
    TOOL_RECORD_SUPPLIER_PAYMENT -> "دفعة لمورّد"
    TOOL_CREATE_CUSTOMER -> "إضافة زبون"
    TOOL_CREATE_SUPPLIER -> "إضافة مورّد"
    TOOL_CHANGE_SETTING -> "تغيير إعداد"
    else -> toolName
}

/** Human Arabic label per stored audit status (AiActionStatus); unknown values render raw rather than being renamed. */
private fun aiStatusLabel(status: String): String = when (status) {
    AiActionStatus.EXECUTED -> "منفّذ"
    AiActionStatus.CANCELLED -> "أُلغي"
    AiActionStatus.FAILED -> "فشل"
    AiActionStatus.UNDONE -> "تُراجع عنه"
    else -> status
}
