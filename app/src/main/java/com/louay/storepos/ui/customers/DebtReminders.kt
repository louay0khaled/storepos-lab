package com.louay.storepos.ui.customers

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.normalizeWhatsAppNumber

/**
 * Debt-reminder contact actions (Wave C task 3) — shared by the people
 * list debtor rows, the customer detail screen and the supplier detail
 * screen, so all three fire the SAME intents:
 *
 * - Call: ACTION_DIAL (no CALL_PHONE permission — the dialler opens and
 *   the owner taps call himself).
 * - WhatsApp: the wa.me deep link built from the EXISTING
 *   [normalizeWhatsAppNumber] (util/PdfInvoice.kt) — the same normalizer
 *   the invoice WhatsApp summaries already use, so a number that works
 *   for an invoice summary works here too. No new intent code invented.
 *
 * Callers pass the message text; the builders below word it from the
 * live ledger figure so the reminder never quotes a stale amount.
 */

/** WhatsApp deep link for a raw phone + message, or null when the number is not plausible. */
fun debtReminderWhatsAppUri(phone: String, message: String): Uri? {
    val digits = normalizeWhatsAppNumber(phone) ?: return null
    return Uri.parse("https://wa.me/$digits?text=${Uri.encode(message)}")
}

/** Message to a customer who owes the shop [debt] (display-unit figure). */
fun customerDebtReminderMessage(
    customerName: String,
    debt: Double,
    displayUnit: DisplayUnit
): String = "مرحبًا $customerName، نذكّركم بأن المبلغ المستحق عليكم لدى محلنا هو " +
    "${Currency.displayMoney(debt, displayUnit)}. نشكركم على التسديد في أقرب وقت."

/** Message to a supplier the shop still owes [outstanding] to. */
fun supplierPayableReminderMessage(
    supplierName: String,
    outstanding: Double,
    displayUnit: DisplayUnit
): String = "مرحبًا $supplierName، نعلمكم بأن المبلغ المستحق لكم لدى محلنا هو " +
    "${Currency.displayMoney(outstanding, displayUnit)}، وسنبادر بتسديده. شكرًا لتعاونكم."

/** Message when the shop holds an advance ([credit]) with a supplier. */
fun supplierCreditReminderMessage(
    supplierName: String,
    credit: Double,
    displayUnit: DisplayUnit
): String = "مرحبًا $supplierName، نعلمكم بأن لنا رصيدًا لديكم بقيمة " +
    "${Currency.displayMoney(credit, displayUnit)}."

/**
 * Call + WhatsApp reminder buttons for one party. Renders nothing when
 * [phone] is blank — a party with no number gets no dead buttons. The
 * WhatsApp tap falls back to a toast when the number cannot be normalized
 * (the same failure wording the invoice screen uses for its WhatsApp
 * action); the dial tap always opens the dialler with the digits.
 */
@Composable
fun DebtReminderActions(
    phone: String,
    message: String,
    modifier: Modifier = Modifier
) {
    if (phone.isBlank()) return
    val context = LocalContext.current
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val digits = phone.filter { it in '0'..'9' }
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
                    )
                }.onFailure {
                    Toast.makeText(context, "تعذر فتح الاتصال", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Filled.Phone, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("اتصال")
        }
        OutlinedButton(
            onClick = {
                val uri = debtReminderWhatsAppUri(phone, message)
                if (uri != null) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }.onFailure {
                        Toast.makeText(context, "تعذر فتح واتساب", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, "لا يوجد رقم هاتف صحيح", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Filled.Chat, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("واتساب")
        }
    }
}
