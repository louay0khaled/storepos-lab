package com.louay.storepos.data.ai

import android.content.Context
import android.net.Uri
import com.louay.storepos.data.local.AiActionEntity
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.Currencies
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.local.Units
import com.louay.storepos.data.repo.CartLine
import com.louay.storepos.data.repo.PurchaseLine
import com.louay.storepos.data.repo.PurchaseRepository
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StockLineKey
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.data.repo.computeReturnSplit
import com.louay.storepos.data.repo.returnedQuantities
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.data.session.ThemeMode
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.ImageStore
import com.louay.storepos.util.InvoicePdfGenerator
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.ThermalPrinter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One human line of a confirmation card: what + its value, pre-formatted. */
data class CardLine(val label: String, val value: String)

/**
 * The confirmation card's content, built APP-SIDE from the database —
 * never from model text (spec §5): title, the item/total/payment lines,
 * and the EFFECT line («سيصبح دين «X»: …») computed from the real ledger
 * plus this action's delta.
 */
data class ActionCard(
    val title: String,
    val lines: List<CardLine>,
    val effectLine: String? = null
)

/** A validated, app-computed write proposal awaiting the owner's tap. */
sealed class Proposal {
    abstract val toolName: String
    abstract val argsJson: String
    abstract val card: ActionCard

    data class Sale(
        override val argsJson: String,
        override val card: ActionCard,
        val lines: List<CartLine>,
        val customer: CustomerEntity?,
        val paymentMode: String,
        /** SYP-canonical paid amount — consumed by checkout only for PARTIAL. */
        val paidOld: Double,
        val totalOld: Double,
        /** Live quote's buy rate for checkout's cost snapshots (null = manual costs). */
        val buyOldRate: Double?
    ) : Proposal() {
        override val toolName: String = TOOL_CREATE_SALE
    }

    data class CustomerPayment(
        override val argsJson: String,
        override val card: ActionCard,
        val customer: CustomerEntity,
        val amountOld: Double,
        val balanceBefore: Double
    ) : Proposal() {
        override val toolName: String = TOOL_RECORD_CUSTOMER_PAYMENT
    }

    data class Return(
        override val argsJson: String,
        override val card: ActionCard,
        val invoiceId: Long,
        val invoiceSerial: String,
        val quantities: Map<StockLineKey, Double>,
        val refundTotalOld: Double
    ) : Proposal() {
        override val toolName: String = TOOL_CREATE_RETURN
    }

    data class Print(
        override val argsJson: String,
        override val card: ActionCard,
        val invoiceId: Long,
        val invoiceSerial: String,
        val channel: String
    ) : Proposal() {
        override val toolName: String = TOOL_PRINT_INVOICE
    }

    // ---- Wave 3 (dev.4): products / stock / purchases / parties ----

    data class CreateProduct(
        override val argsJson: String,
        override val card: ActionCard,
        val product: ProductEntity,
        val openingQty: Double
    ) : Proposal() {
        override val toolName: String = TOOL_CREATE_PRODUCT
    }

    data class UpdateProduct(
        override val argsJson: String,
        override val card: ActionCard,
        val updated: ProductEntity,
        /** The product's current variants, passed back unchanged (the form's save path reconciles the set). */
        val variants: List<com.louay.storepos.data.local.ProductVariantEntity>,
        /** ALL prior field values — the Wave-4 undo payload. */
        val priorJson: String
    ) : Proposal() {
        override val toolName: String = TOOL_UPDATE_PRODUCT
    }

    data class AdjustStock(
        override val argsJson: String,
        override val card: ActionCard,
        val product: ProductEntity,
        val variantId: Long?,
        val targetQty: Double,
        val previousQty: Double
    ) : Proposal() {
        override val toolName: String = TOOL_ADJUST_STOCK
    }

    data class CreatePurchase(
        override val argsJson: String,
        override val card: ActionCard,
        val supplier: SupplierEntity,
        val lines: List<PurchaseLine>,
        val paymentMode: String,
        val paidOld: Double,
        val totalOld: Double
    ) : Proposal() {
        override val toolName: String = TOOL_CREATE_PURCHASE
    }

    data class SupplierPayment(
        override val argsJson: String,
        override val card: ActionCard,
        val supplier: SupplierEntity,
        val amountOld: Double,
        val rawBalanceBefore: Double
    ) : Proposal() {
        override val toolName: String = TOOL_RECORD_SUPPLIER_PAYMENT
    }

    data class CreateCustomer(
        override val argsJson: String,
        override val card: ActionCard,
        val name: String,
        val phone: String
    ) : Proposal() {
        override val toolName: String = TOOL_CREATE_CUSTOMER
    }

    data class CreateSupplier(
        override val argsJson: String,
        override val card: ActionCard,
        val name: String,
        val phone: String
    ) : Proposal() {
        override val toolName: String = TOOL_CREATE_SUPPLIER
    }

    data class ChangeSetting(
        override val argsJson: String,
        override val card: ActionCard,
        val key: String,
        /** The new value in stored form (e.g. "NEW", "true", "5.0", "576"). */
        val newRaw: String,
        /** The old value in stored form — the Wave-4 undo payload. */
        val oldRaw: String,
        val summaryText: String
    ) : Proposal() {
        override val toolName: String = TOOL_CHANGE_SETTING
    }
}

/** Dry-run verdict: a card-ready [Proposal], or a model-visible error. */
sealed class Validation {
    data class Valid(val proposal: Proposal) : Validation()

    /** Fed back as the tool's functionResponse so the MODEL asks the owner. */
    data class Invalid(val modelError: JSONObject) : Validation()
}

/** What executing a confirmed proposal produced. */
data class Execution(
    /** Arabic human outcome — the card's status line and the audit summary. */
    val summary: String,
    val relatedId: Long?,
    val reversibleJson: String?,
    /** Fed back to the model verbatim (it summarizes from these numbers only). */
    val modelResult: JSONObject,
    /** A presentation intent only the chat screen can fire (share sheet / WhatsApp). */
    val uiAction: UiAction? = null
)

/** Presentation intents the executor prepares but the screen must launch. */
sealed class UiAction {
    data class SharePdf(val file: File) : UiAction()
    data class OpenWhatsApp(val uri: Uri) : UiAction()
}

const val TOOL_CREATE_SALE = "create_sale"
const val TOOL_RECORD_CUSTOMER_PAYMENT = "record_customer_payment"
const val TOOL_CREATE_RETURN = "create_return"
const val TOOL_PRINT_INVOICE = "print_invoice"
const val TOOL_CREATE_PRODUCT = "create_product"
const val TOOL_UPDATE_PRODUCT = "update_product"
const val TOOL_ADJUST_STOCK = "adjust_stock"
const val TOOL_CREATE_PURCHASE = "create_purchase"
const val TOOL_RECORD_SUPPLIER_PAYMENT = "record_supplier_payment"
const val TOOL_CREATE_CUSTOMER = "create_customer"
const val TOOL_CREATE_SUPPLIER = "create_supplier"
const val TOOL_CHANGE_SETTING = "change_setting"

/**
 * The AI assistant's WRITE tool layer (Wave 2, spec §4/§5): Arabic
 * function declarations, dry-run proposal validation, and executors.
 *
 * The anti-hallucination money rule is structural here: the model
 * supplies ONLY ids, quantities and the amounts the owner SAID (with
 * the denomination he said them in — "NEW"/"OLD"); every price, total
 * and canonical old-lira figure is computed in this class from the DB
 * through the SAME repository functions the screens call —
 * [SalesRepository.checkout] (the POS till), [SalesRepository
 * .recordPayment] (the customer file's «تسديد دفعة»),
 * [SalesRepository.processReturn] (the invoice return flow) and the
 * InvoiceScreen print paths ([ThermalPrinter.printInvoice] /
 * [InvoicePdfGenerator]). Nothing here writes to the DB directly
 * except the audit log itself.
 *
 * Wave 3 (dev.4) extends the same pattern to the rest of the owner's
 * «full control» order: products and stock through ProductEdit's save
 * path ([StoreRepository.addProductWithVariants] /
 * [StoreRepository.updateProductWithVariants]), purchases through
 * [PurchaseRepository.createPurchase] (the purchase form's call —
 * stock-in, last-cost-wins and USD buy pegs by reuse), supplier
 * payments through [PurchaseRepository.recordSupplierPayment], party
 * creation through the party screens' add calls, and [change_setting]
 * over the spec-§6 whitelist mapped 1:1 onto [SettingsRepository]
 * setters. Owner-said prices resolve through [resolvePrice], the
 * product form's (SYP, USD-peg) pair rule.
 */
class AiWriteTools(
    private val appContext: Context,
    private val db: AppDatabase,
    private val salesRepository: SalesRepository,
    private val settingsRepository: SettingsRepository,
    private val sessionRepository: SessionRepository,
    private val pdfGenerator: InvoicePdfGenerator,
    private val imageStore: ImageStore,
    private val storeRepository: StoreRepository,
    private val purchaseRepository: PurchaseRepository
) {

    companion object {
        val WRITE_TOOLS: Set<String> = setOf(
            TOOL_CREATE_SALE, TOOL_RECORD_CUSTOMER_PAYMENT,
            TOOL_CREATE_RETURN, TOOL_PRINT_INVOICE,
            TOOL_CREATE_PRODUCT, TOOL_UPDATE_PRODUCT, TOOL_ADJUST_STOCK,
            TOOL_CREATE_PURCHASE, TOOL_RECORD_SUPPLIER_PAYMENT,
            TOOL_CREATE_CUSTOMER, TOOL_CREATE_SUPPLIER, TOOL_CHANGE_SETTING
        )
    }

    fun isWriteTool(name: String): Boolean = name in WRITE_TOOLS

    // ------------------------------------------------------------------
    // Function declarations (mini-docs, like the read layer's)
    // ------------------------------------------------------------------

    fun declarations(): JSONArray {
        fun params(props: JSONObject, required: List<String>): JSONObject {
            val o = JSONObject().put("type", "OBJECT").put("properties", props)
            if (required.isNotEmpty()) o.put("required", JSONArray(required))
            return o
        }
        fun str(desc: String) = JSONObject().put("type", "STRING").put("description", desc)
        fun num(desc: String) = JSONObject().put("type", "NUMBER").put("description", desc)
        fun int(desc: String) = JSONObject().put("type", "INTEGER").put("description", desc)
        fun decl(name: String, desc: String, parameters: JSONObject) = JSONObject()
            .put("name", name).put("description", desc).put("parameters", parameters)
        fun currencyProp(what: String) = JSONObject()
            .put("type", "STRING")
            .put("enum", JSONArray().put("NEW").put("OLD").put("USD"))
            .put(
                "description",
                "عملة $what كما نطقها صاحب المحل: NEW إن قصد الليرة الجديدة، OLD إن قصد القديمة، USD إن قصد الدولار. " +
                    "مرّر الرقم كما قاله تمامًا — التحويل إلى الليرة القديمة القانونية يتم في التطبيق بسعر الصرف المحفوظ، ولا تحوّل أنت."
            )
        fun moneyProp(what: String) = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties", JSONObject()
                    .put("value", num("قيمة $what كما نطقها صاحب المحل تمامًا"))
                    .put("currency", currencyProp(what))
            )
            .put("required", JSONArray().put("value").put("currency"))
        val saleItem = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties", JSONObject()
                    .put("productId", int("معرّف المنتج من search_products — لا تخترعه"))
                    .put("variantId", int("معرّف المتغيّر من search_products إن كان للمنتج متغيّرات (مقاس/لون) — إلزامي حينها"))
                    .put("quantity", num("الكمية المباعة بوحدة المنتج (تقبل الكسور لمنتجات الوزن مثل 2.5 كيلو) — إلزامية ما لم يكن qtyMode هو ALL_STOCK"))
                    .put("qtyMode", JSONObject()
                        .put("type", "STRING")
                        .put("enum", JSONArray().put("EXACT").put("ALL_STOCK"))
                        .put("description", "EXACT (الافتراضي) = quantity هي الكمية. ALL_STOCK = «كامل المخزون»: احذف quantity وسيحلّها التطبيق للمتوفر فعليًا ويعرضها في البطاقة"))
            )
            .put("required", JSONArray().put("productId"))
        val returnItem = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties", JSONObject()
                    .put("productId", int("معرّف المنتج كما في بنود الفاتورة (من get_invoice)"))
                    .put("variantId", int("معرّف المتغيّر إن كان البند بمتغيّر"))
                    .put("quantity", num("الكمية المراد إرجاعها — لا تتجاوز المباع ناقص المُرجع سابقًا"))
            )
            .put("required", JSONArray().put("productId").put("quantity"))

        return JSONArray()
            .put(decl(
                "create_sale",
                "يقترح بيعة جديدة (لا ينفّذها — يعرض التطبيق بطاقة تأكيد أولًا). مرّر المعرّفات والكميات فقط: " +
                    "الأسعار والمجموع يحسبهما التطبيق من قاعدة البيانات. customerId اختياري (غيابه = زبون عابر يدفع كاملًا). " +
                    "paymentType: FULL نقدًا كاملًا، CREDIT على الدين بالكامل، PARTIAL جزئي (حينها paidAmount + paidCurrency إلزاميان).",
                params(
                    JSONObject()
                        .put("customerId", int("معرّف الزبون من search_customers أو list_customers (اختياري — احذفه للزبون العابر)"))
                        .put("items", JSONObject()
                            .put("type", "ARRAY")
                            .put("items", saleItem)
                            .put("description", "بنود البيعة: منتج/متغيّر + كمية لكل بند"))
                        .put("paymentType", JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray().put("FULL").put("PARTIAL").put("CREDIT"))
                            .put("description", "طريقة الدفع: FULL كامل، PARTIAL جزئي، CREDIT آجل بالكامل"))
                        .put("paidAmount", num("المبلغ المدفوع فعلًا كما نطقه صاحب المحل (للدفع الجزئي فقط)"))
                        .put("paidCurrency", currencyProp("المبلغ المدفوع")),
                    listOf("items", "paymentType")
                )
            ))
            .put(decl(
                "record_customer_payment",
                "يقترح تسجيل دفعة تسديد دين لزبون (لا ينفّذها — بطاقة تأكيد أولًا). المبلغ كما نطقه صاحب المحل " +
                    "مع عملته (amount + currency) — التحويل يتم في التطبيق.",
                params(
                    JSONObject()
                        .put("customerId", int("معرّف الزبون من search_customers أو list_customers"))
                        .put("amount", num("مبلغ الدفعة كما نطقه صاحب المحل تمامًا"))
                        .put("currency", currencyProp("الدفعة")),
                    listOf("customerId", "amount", "currency")
                )
            ))
            .put(decl(
                "create_return",
                "يقترح مرتجعًا من فاتورة بيع موجودة (لا ينفّذه — بطاقة تأكيد أولًا). البنود بمعرّفاتها من " +
                    "get_invoice، والكمية لكل بند لا تتجاوز المباع ناقص ما أُرجع سابقًا (يتحقق التطبيق ويُعلمك). " +
                    "قيمة المرتجع من أسعار الفاتورة نفسها، وتقسيمها (إطفاء دين/ردّ نقدي) يحسبه التطبيق ويظهر في البطاقة.",
                params(
                    JSONObject()
                        .put("invoiceId", int("معرّف فاتورة البيع من list_invoices / get_invoice"))
                        .put("items", JSONObject()
                            .put("type", "ARRAY")
                            .put("items", returnItem)
                            .put("description", "البنود المرجعة وكمياتها")),
                    listOf("invoiceId", "items")
                )
            ))
            .put(decl(
                "print_invoice",
                "يقترح طباعة/مشاركة فاتورة بيع موجودة (لا ينفّذها — بطاقة تأكيد أولًا). channel: thermal للطابعة " +
                    "الحرارية المضبوطة، pdf لإنشاء ملف PDF وفتح مشاركته، whatsapp لفتح واتساب بملخص الفاتورة النصي.",
                params(
                    JSONObject()
                        .put("invoiceId", int("معرّف فاتورة البيع من list_invoices"))
                        .put("channel", JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray().put("thermal").put("pdf").put("whatsapp"))
                            .put("description", "قناة الإخراج: thermal حرارية، pdf ملف، whatsapp واتساب")),
                    listOf("invoiceId", "channel")
                )
            ))
            // ---- Wave 3 (dev.4): products / stock / purchases / parties / settings ----
            .put(decl(
                "create_product",
                "يقترح إنشاء منتج جديد (لا ينفّذه — بطاقة تأكيد أولًا) بمخزون افتتاحي اختياري، عبر نفس مسار حفظ " +
                    "شاشة المنتج. الأسعار بأسلوب «القيمة كما نطقها صاحب المحل + عملتها» (value+currency): بالليرة " +
                    "تُخزّن كما هي بعد التحويل، وبالدولار (USD) تصبح تثبيتًا بالدولار يتبع سعر الصرف تلقائيًا " +
                    "(يتطلب تفعيل الدولار ووجود سعر محفوظ). unit من وحدات التطبيق فقط: قطعة/كيلو/علبة. " +
                    "categoryName باسم فئة موجودة (من البحث/السياق) — فئة غير موجودة تُرفض وتُعاد لك قائمة الفئات.",
                params(
                    JSONObject()
                        .put("name", str("اسم المنتج الجديد كما سيظهر في المحل"))
                        .put("categoryName", str("اسم فئة موجودة (اختياري — احذفه لمنتج بلا فئة)"))
                        .put("unit", JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray().put("قطعة").put("كيلو").put("علبة"))
                            .put("description", "وحدة المنتج (الافتراضي قطعة)"))
                        .put("buyPrice", moneyProp("سعر الشراء"))
                        .put("sellPrice", moneyProp("سعر البيع"))
                        .put("openingQty", num("المخزون الافتتاحي (اختياري — الافتراضي 0)"))
                        .put("barcode", str("باركود المنتج (اختياري)")),
                    listOf("name", "sellPrice")
                )
            ))
            .put(decl(
                "update_product",
                "يقترح تعديل منتج موجود (لا ينفّذه — بطاقة تأكيد أولًا): أي حقل تمرّره يتغيّر، وغياب الحقل يعني " +
                    "«اتركه كما هو». الأسعار بنفس أسلوب القيمة+العملة؛ تمرير سعر بالليرة يُلغي التثبيت بالدولار " +
                    "لتلك الجهة، وتمريره بالدولار يثبّتها. categoryName باسم فئة موجودة، أو نص فارغ \"\" لفكّ الفئة.",
                params(
                    JSONObject()
                        .put("productId", int("معرّف المنتج من search_products"))
                        .put("name", str("الاسم الجديد (اختياري)"))
                        .put("categoryName", str("اسم الفئة الجديدة، أو \"\" لفكّ الفئة (اختياري)"))
                        .put("sellPrice", moneyProp("سعر البيع الجديد"))
                        .put("buyPrice", moneyProp("سعر الشراء الجديد")),
                    listOf("productId")
                )
            ))
            .put(decl(
                "adjust_stock",
                "يقترح تسوية جرد (لا ينفّذها — بطاقة تأكيد أولًا) لكمية منتج أو متغيّر واحد عبر نفس مسار حفظ " +
                    "شاشة المنتج. mode: SET = الكمية تصبح value تمامًا (تصفير/عدّ فعلي)، DELTA = تُزاد/تُنقص " +
                    "بمقدار value (قيمة سالبة للنقصان). البطاقة تعرض «قبل ← بعد».",
                params(
                    JSONObject()
                        .put("productId", int("معرّف المنتج من search_products (إلزامي إن لم تمرّر variantId)"))
                        .put("variantId", int("معرّف المتغيّر إن كانت التسوية لمتغيّر بعينه"))
                        .put("mode", JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray().put("SET").put("DELTA"))
                            .put("description", "SET ضبط مطلق، DELTA تعديل نسبي"))
                        .put("value", num("قيمة التسوية (في SET لا تقبل السالب؛ في DELTA السالب نقصان)"))
                        .put("reason", str("سبب التسوية (اختياري — يُحفظ في سجل التدقيق، مثل: جرد، تلف، خطأ إدخال)")),
                    listOf("mode", "value")
                )
            ))
            .put(decl(
                "create_purchase",
                "يقترح فاتورة شراء من مورّد مسجّل (لا ينفّذها — بطاقة تأكيد أولًا) تُدخل المخزون وتحدّث آخر كلفة " +
                    "لكل منتج (ونفس تثبيت الدولار إن كانت كلفة البند بالدولار) عبر نفس مسار شاشة الشراء. مرّر " +
                    "supplierId لمورّد موجود (أنشئه أولًا بـ create_supplier إن لزم) ومعرّفات المنتجات من " +
                    "search_products — منتج غير موجود يُنشأ أولًا بـ create_product (بطاقته الخاصة) ثم تُقترح " +
                    "الفاتورة؛ لا يوجد إنشاء منتجات داخل هذه الأداة. paymentType: FULL نقدًا كاملًا، CREDIT على " +
                    "الحساب، PARTIAL جزئي (paidAmount + paidCurrency إلزاميان حينها).",
                params(
                    JSONObject()
                        .put("supplierId", int("معرّف المورّد من search_suppliers أو list_suppliers"))
                        .put("items", JSONObject()
                            .put("type", "ARRAY")
                            .put("items", JSONObject()
                                .put("type", "OBJECT")
                                .put(
                                    "properties", JSONObject()
                                        .put("productId", int("معرّف المنتج من search_products"))
                                        .put("variantId", int("معرّف المتغيّر إن كان الشراء لمتغيّر بعينه"))
                                        .put("quantity", num("الكمية المشتراة بوحدة المنتج"))
                                        .put("unitCost", moneyProp("كلفة الوحدة"))
                                )
                                .put("required", JSONArray().put("productId").put("quantity").put("unitCost")))
                            .put("description", "بنود الشراء: منتج/متغيّر + كمية + كلفة وحدة (قيمة+عملة)"))
                        .put("paymentType", JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray().put("FULL").put("PARTIAL").put("CREDIT"))
                            .put("description", "طريقة الدفع للمورّد"))
                        .put("paidAmount", num("المبلغ المدفوع عند الشراء كما نطقه صاحب المحل (للدفع الجزئي فقط)"))
                        .put("paidCurrency", currencyProp("المبلغ المدفوع عند الشراء")),
                    listOf("supplierId", "items", "paymentType")
                )
            ))
            .put(decl(
                "record_supplier_payment",
                "يقترح تسجيل دفعة تسديد لمورّد (لا ينفّذها — بطاقة تأكيد أولًا) بنفس مسار تسديدات شاشة " +
                    "«الزبائن والموردون». المبلغ كما نطقه صاحب المحل مع عملته (amount + currency) — التحويل في التطبيق.",
                params(
                    JSONObject()
                        .put("supplierId", int("معرّف المورّد من search_suppliers أو list_suppliers"))
                        .put("amount", num("مبلغ الدفعة كما نطقه صاحب المحل تمامًا"))
                        .put("currency", currencyProp("الدفعة")),
                    listOf("supplierId", "amount", "currency")
                )
            ))
            .put(decl(
                "create_customer",
                "يقترح إضافة زبون جديد (لا ينفّذه — بطاقة تأكيد أولًا). إن وجد التطبيق زبونًا بنفس الاسم أو اسم " +
                    "قريب جدًا، يُرفض الاقتراح ويُعاد لك الزبون الموجود لتسأل صاحب المحل؛ إن أكّد أنه شخص آخر، " +
                    "أعد الاقتراح مع forceCreate=true.",
                params(
                    JSONObject()
                        .put("name", str("اسم الزبون الجديد"))
                        .put("phone", str("رقم هاتفه (اختياري)"))
                        .put("forceCreate", JSONObject()
                            .put("type", "BOOLEAN")
                            .put("description", "true فقط بعد تأكيد صاحب المحل أن الاسم المكرر شخص مختلف")),
                    listOf("name")
                )
            ))
            .put(decl(
                "create_supplier",
                "يقترح إضافة مورّد جديد (لا ينفّذه — بطاقة تأكيد أولًا). نفس قاعدة التكرار في create_customer: " +
                    "اسم مطابق/قريب يُرفض ويُعاد لك الموجود، وforceCreate=true بعد تأكيد صاحب المحل فقط.",
                params(
                    JSONObject()
                        .put("name", str("اسم المورّد الجديد"))
                        .put("phone", str("رقم هاتفه (اختياري)"))
                        .put("forceCreate", JSONObject()
                            .put("type", "BOOLEAN")
                            .put("description", "true فقط بعد تأكيد صاحب المحل أن الاسم المكرر مورّد مختلف")),
                    listOf("name")
                )
            ))
            .put(decl(
                "change_setting",
                "يقترح تغيير إعداد واحد من القائمة البيضاء (لا ينفّذه — بطاقة تأكيد أولًا تعرض «القديم ← الجديد»، " +
                    "ويُسجَّل في التدقيق). مرّر القيمة الجديدة كنص بصيغتها المخزّنة: displayCurrency: NEW أو OLD؛ " +
                    "usdEnabled وautoPrintAfterSale وsoundsMaster وmotionEnabled وrateAutoRefresh: true أو false؛ " +
                    "lowStockThreshold: رقم (مثال 5)؛ printerWidth: 58 أو 80؛ soundPack: 0 (احترافية هادئة) أو 1 " +
                    "(كاشير كلاسيكية) أو 2 (واقعية)؛ themeMode: LIGHT أو DARK أو SYSTEM. أي مفتاح خارج هذه القائمة مرفوض — " +
                    "وإعدادات الأمان والترخيص والنسخ السحابي واسم المحل لا توجد لها أداة أصلًا (يدويًا فقط).",
                params(
                    JSONObject()
                        .put("key", JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray()
                                .put("displayCurrency").put("usdEnabled").put("lowStockThreshold")
                                .put("autoPrintAfterSale").put("printerWidth").put("soundsMaster")
                                .put("soundPack").put("motionEnabled").put("themeMode")
                                .put("rateAutoRefresh"))
                            .put("description", "مفتاح الإعداد من القائمة البيضاء حصرًا"))
                        .put("value", str("القيمة الجديدة بصيغتها المخزّنة كما في وصف الأداة")),
                    listOf("key", "value")
                )
            ))
    }

    // ------------------------------------------------------------------
    // Shared formatting / conversion helpers (the read layer's contract:
    // canonical OLD lira for arithmetic + a display string to quote).
    // ------------------------------------------------------------------

    private suspend fun displayUnit(): DisplayUnit = settingsRepository.displayUnit.first()

    private fun moneyJson(valueOld: Double, unit: DisplayUnit): JSONObject = JSONObject()
        .put("amountOldLira", Math.round(valueOld * 100.0) / 100.0)
        .put("display", Currency.displayMoney(valueOld, unit))

    /** The effective quote, gated by the USD switch exactly like the POS. */
    private suspend fun rateQuote() =
        if (settingsRepository.usdEnabled.first()) settingsRepository.lastRateQuote.first() else null

    /**
     * An amount the owner SAID, in the denomination he said it in →
     * canonical OLD lira, via the app's own [Currency.fromDisplay]
     * (NEW = the new-lira denomination, OLD = already canonical).
     * USD converts at [usdRateOld] — the caller passes the side's rate
     * per the Currency model (SELL for money the shop receives on the
     * sales side, BUY for money it pays on the purchase side); null
     * rate (no saved quote) rejects USD. Null on an unknown code.
     */
    private fun saidToOld(amount: Double, currency: String, usdRateOld: Double? = null): Double? =
        when (currency.uppercase()) {
            "NEW" -> Currency.fromDisplay(amount, DisplayUnit.NEW)
            "OLD" -> Currency.fromDisplay(amount, DisplayUnit.OLD)
            "USD" -> usdRateOld?.takeIf { it > 0.0 }?.let { amount * it }
            else -> null
        }

    /** A price object argument ({value, currency}) as the model sent it. */
    private fun moneyArg(args: JSONObject, field: String): Pair<Double, String>? {
        val o = args.optJSONObject(field) ?: return null
        if (!o.has("value") || o.isNull("value")) return null
        return o.optDouble("value", Double.NaN) to o.optString("currency", "")
    }

    /** Outcome of resolving an owner-said price into the stored pair. */
    private sealed class PriceResolution {
        /** The (canonical SYP price, USD peg) pair the product form would store. */
        data class Resolved(val sypPrice: Double, val usdPeg: Double?) : PriceResolution()

        /** A model-visible reason the price cannot be taken as said. */
        data class Rejected(val message: String) : PriceResolution()
    }

    /**
     * THE product-form price rule (Components.PriceEntryState), mirrored
     * for owner-said prices: a lira price (NEW/OLD) stores its converted
     * SYP and CLEARS the peg; a USD price stores the peg plus the SYP
     * fallback resolved at the saved quote through the peg helpers
     * (sell side at the SELL rate, buy side at the BUY rate) — and is
     * refused outright while USD is off or no quote is saved, exactly
     * like the form blocks a $ save with no rate.
     */
    private suspend fun resolvePrice(
        value: Double,
        currency: String,
        isSell: Boolean
    ): PriceResolution {
        if (value.isNaN() || value < 0.0) {
            return PriceResolution.Rejected("قيمة سعر غير صالحة — السعر يجب أن يكون رقمًا غير سالب.")
        }
        return when (currency.uppercase()) {
            "NEW" -> PriceResolution.Resolved(Currency.fromDisplay(value, DisplayUnit.NEW), null)
            "OLD" -> PriceResolution.Resolved(value, null)
            "USD" -> {
                if (!settingsRepository.usdEnabled.first()) {
                    PriceResolution.Rejected(
                        "الدولار غير مفعّل في إعدادات هذا المحل — أدخل السعر بالليرة (NEW/OLD) أو فعّل الدولار أولًا."
                    )
                } else {
                    val quote = settingsRepository.lastRateQuote.first()
                    if (quote == null) {
                        PriceResolution.Rejected(
                            "لا يوجد سعر صرف محفوظ بعد — السعر بالدولار يحتاج سعرًا مجلوبًا، وإلا أدخله بالليرة."
                        )
                    } else if (value == 0.0) {
                        PriceResolution.Resolved(0.0, null)
                    } else {
                        val syp = if (isSell) {
                            Currency.effectiveSellPrice(0.0, value, quote.sellOld)
                        } else {
                            Currency.effectivePurchasePrice(0.0, value, quote.buyOld)
                        }
                        PriceResolution.Resolved(syp, value)
                    }
                }
            }
            else -> PriceResolution.Rejected(
                "عملة السعر غير مفهومة — مرّر currency بقيمة NEW (ليرة جديدة) أو OLD (قديمة) أو USD (دولار)."
            )
        }
    }

    /** Display gloss for a resolved price pair: amount + the peg note when pegged. */
    private fun priceDisplay(sypPrice: Double, usdPeg: Double?, unit: DisplayUnit): String =
        if (usdPeg != null) {
            "${Currency.displayMoney(sypPrice, unit)} (مثبّت بالدولار: ${Currency.moneyUsd(usdPeg)})"
        } else {
            Currency.displayMoney(sypPrice, unit)
        }

    private fun invalid(tool: String, message: String): Validation =
        Validation.Invalid(
            JSONObject()
                .put("error", message)
                .put("tool", tool)
                .put(
                    "instruction",
                    "هذا الاقتراح لم يصل إلى بطاقة التأكيد ولم يُنفَّذ شيء. اسأل صاحب المحل " +
                        "السؤال التوضيحي المناسب أو اعرض عليه البديل المذكور، ولا تخترع قيمًا."
                )
        )

    // ------------------------------------------------------------------
    // Proposal validation (dry-run) — resolves ids, checks stock /
    // prices / returnable quantities, builds the card. Writes NOTHING.
    // ------------------------------------------------------------------

    suspend fun validate(name: String, args: JSONObject): Validation = when (name) {
        TOOL_CREATE_SALE -> validateSale(args)
        TOOL_RECORD_CUSTOMER_PAYMENT -> validateCustomerPayment(args)
        TOOL_CREATE_RETURN -> validateReturn(args)
        TOOL_PRINT_INVOICE -> validatePrint(args)
        TOOL_CREATE_PRODUCT -> validateCreateProduct(args)
        TOOL_UPDATE_PRODUCT -> validateUpdateProduct(args)
        TOOL_ADJUST_STOCK -> validateAdjustStock(args)
        TOOL_CREATE_PURCHASE -> validateCreatePurchase(args)
        TOOL_RECORD_SUPPLIER_PAYMENT -> validateSupplierPayment(args)
        TOOL_CREATE_CUSTOMER -> validateCreateParty(args, isCustomer = true)
        TOOL_CREATE_SUPPLIER -> validateCreateParty(args, isCustomer = false)
        TOOL_CHANGE_SETTING -> validateChangeSetting(args)
        else -> invalid(name, "أداة كتابة غير معروفة: $name")
    }

    private suspend fun validateSale(args: JSONObject): Validation {
        val unit = displayUnit()
        val itemsArr = args.optJSONArray("items")
        if (itemsArr == null || itemsArr.length() == 0) {
            return invalid(TOOL_CREATE_SALE, "الاقتراح بلا بنود — اذكر المنتجات وكمياتها.")
        }
        val customerId = if (args.has("customerId") && !args.isNull("customerId")) {
            args.optLong("customerId", 0L)
        } else null
        val customer = customerId?.let {
            db.customerDao().getById(it)
                ?: return invalid(
                    TOOL_CREATE_SALE,
                    "الزبون صاحب المعرّف $it غير موجود — ابحث بـ search_customers أولًا، واسأل صاحب المحل إن تعددت النتائج."
                )
        }
        val paymentType = args.optString("paymentType", PaymentModes.FULL).uppercase()
        if (paymentType !in setOf(PaymentModes.FULL, PaymentModes.PARTIAL, PaymentModes.CREDIT)) {
            return invalid(TOOL_CREATE_SALE, "paymentType غير صالحة: $paymentType (المسموح FULL/PARTIAL/CREDIT).")
        }
        if (customer == null && paymentType != PaymentModes.FULL) {
            return invalid(
                TOOL_CREATE_SALE,
                "بيع آجل أو جزئي يحتاج زبونًا مسجلًا (الزبون العابر يدفع كاملًا) — اسأل صاحب المحل عن اسم الزبون وابحث عنه بـ search_customers."
            )
        }

        val quote = rateQuote()
        // Merge duplicate pools exactly like the POS cart (lines keyed by
        // product+variant), resolving every id and price from the DB.
        val merged = LinkedHashMap<StockLineKey, CartLine>()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i)
                ?: return invalid(TOOL_CREATE_SALE, "بند غير مفهوم في الاقتراح.")
            val productId = o.optLong("productId", 0L)
            val product = db.productDao().getById(productId)
                ?: return invalid(
                    TOOL_CREATE_SALE,
                    "منتج بالمعرّف $productId غير موجود — ابحث بـ search_products أولًا ولا تخترع معرّفات."
                )
            val variants = db.variantDao().getByProduct(productId)
            val variantId = if (o.has("variantId") && !o.isNull("variantId")) {
                o.optLong("variantId", 0L)
            } else null
            val variant = if (variantId != null) {
                variants.firstOrNull { it.id == variantId }
                    ?: return invalid(
                        TOOL_CREATE_SALE,
                        "المتغيّر $variantId ليس من متغيّرات «${product.name}» — خذ المتغيّرات من search_products."
                    )
            } else if (variants.isNotEmpty()) {
                return invalid(
                    TOOL_CREATE_SALE,
                    "للمنتج «${product.name}» متغيّرات (${variants.joinToString("، ") { it.name }}) — اسأل صاحب المحل أيّها يقصد ومرّر variantId."
                )
            } else null
            // dev.4: qtyMode ALL_STOCK («كامل المخزون») resolves HERE,
            // app-side, to the pool's live stock — the model never
            // supplies the number, and the card shows the resolved qty.
            val qtyMode = o.optString("qtyMode", "EXACT").uppercase()
            val qty = if (qtyMode == "ALL_STOCK") {
                val available = if (variant != null) {
                    variant.quantity
                } else {
                    db.inventoryDao().getQuantity(productId) ?: 0.0
                }
                if (available <= 0.0) {
                    return invalid(
                        TOOL_CREATE_SALE,
                        "مخزون «${product.name}» نافد أصلًا — لا توجد كمية لبيعها بالكامل."
                    )
                }
                available
            } else {
                val exact = o.optDouble("quantity", 0.0)
                if (exact <= 0.0) {
                    return invalid(
                        TOOL_CREATE_SALE,
                        "كمية غير صالحة للمنتج «${product.name}» — الكمية يجب أن تكون أكبر من صفر (أو مرّر qtyMode=ALL_STOCK لبيع كامل المخزون)."
                    )
                }
                exact
            }
            // The POS price resolution (variant's own pair wins, else the
            // product's; USD peg at the live quote's sell rate).
            val price = Currency.effectiveSellPrice(product, variant, quote?.sellOld)
            if (price <= 0.0) {
                return invalid(
                    TOOL_CREATE_SALE,
                    "المنتج «${product.name}» بلا سعر بيع مضبوط — لا يمكن بيعه قبل تسعيره من شاشة المنتج في التطبيق."
                )
            }
            val key = StockLineKey(productId, variantId)
            val line = CartLine(
                productId = productId,
                productName = product.name,
                unit = product.unit,
                unitPrice = price,
                quantity = qty,
                variantId = variantId,
                variantName = variant?.name
            )
            val previous = merged[key]
            merged[key] = if (previous == null) line else previous.copy(
                quantity = previous.quantity + qty
            )
        }
        val lines = merged.values.toList()

        // Stock per pool, aggregated — the same check checkout re-runs
        // inside its transaction (this dry-run only shapes the card).
        for (line in lines) {
            val available = if (line.variantId != null) {
                db.variantDao().getById(line.variantId)?.quantity ?: 0.0
            } else {
                db.inventoryDao().getQuantity(line.productId) ?: 0.0
            }
            if (line.quantity > available + 1e-9) {
                return invalid(
                    TOOL_CREATE_SALE,
                    "الكمية المطلوبة من «${line.displayName}» (${Numbers.qty(line.quantity)}) أكبر من المتوفر " +
                        "(${Numbers.qty(available)}) — أعلم صاحب المحل واسأله إن أراد المتوفر فقط."
                )
            }
        }

        val total = lines.sumOf { it.lineTotal }
        val paidOld: Double = when (paymentType) {
            PaymentModes.FULL -> total
            PaymentModes.CREDIT -> 0.0
            else -> { // PARTIAL
                if (!args.has("paidAmount") || args.isNull("paidAmount")) {
                    return invalid(
                        TOOL_CREATE_SALE,
                        "الدفع الجزئي يحتاج المبلغ المدفوع كما نطقه صاحب المحل (paidAmount + paidCurrency)."
                    )
                }
                val said = args.optDouble("paidAmount", 0.0)
                val currency = args.optString("paidCurrency", "")
                val converted = saidToOld(said, currency, quote?.sellOld)
                    ?: return invalid(
                        TOOL_CREATE_SALE,
                        "عملة المبلغ المدفوع غير مفهومة أو دولار بلا سعر محفوظ — مرّر paidCurrency بقيمة NEW (ليرة جديدة) أو OLD (قديمة) أو USD (دولار بسعر محفوظ)."
                    )
                if (converted <= 0.0 || converted >= total) {
                    return invalid(
                        TOOL_CREATE_SALE,
                        "المبلغ المدفوع جزئيًا يجب أن يكون أكبر من صفر وأصغر من مجموع البيعة — إن كان يساوي المجموع فاستخدم FULL."
                    )
                }
                converted
            }
        }
        val remaining = total - paidOld

        val cardLines = ArrayList<CardLine>()
        cardLines += CardLine("الزبون", customer?.name ?: SalesRepository.WALK_IN_NAME)
        for (line in lines) {
            cardLines += CardLine(
                "${line.displayName} × ${Numbers.qty(line.quantity)} ${line.unit}",
                Currency.displayMoney(line.lineTotal, unit)
            )
        }
        cardLines += CardLine("المجموع", Currency.displayMoney(total, unit))
        cardLines += CardLine(
            "الدفع", when (paymentType) {
                PaymentModes.FULL -> "نقدًا كاملًا"
                PaymentModes.CREDIT -> "على الدين بالكامل"
                else -> "جزئي — دُفع ${Currency.displayMoney(paidOld, unit)} والباقي دين ${Currency.displayMoney(remaining, unit)}"
            }
        )
        val effect = if (customer != null && remaining > 0.0) {
            val balanceBefore = salesRepository.loadCustomerLedger(customer.id).balance
            "سيصبح دين «${customer.name}»: ${Currency.displayMoney(balanceBefore + remaining, unit)}"
        } else null

        return Validation.Valid(
            Proposal.Sale(
                argsJson = args.toString(),
                card = ActionCard("بيعة جديدة", cardLines, effect),
                lines = lines,
                customer = customer,
                paymentMode = paymentType,
                paidOld = paidOld,
                totalOld = total,
                buyOldRate = quote?.buyOld
            )
        )
    }

    private suspend fun validateCustomerPayment(args: JSONObject): Validation {
        val unit = displayUnit()
        val customerId = args.optLong("customerId", 0L)
        val customer = db.customerDao().getById(customerId)
            ?: return invalid(
                TOOL_RECORD_CUSTOMER_PAYMENT,
                "الزبون صاحب المعرّف $customerId غير موجود — ابحث بـ search_customers أولًا."
            )
        val said = args.optDouble("amount", 0.0)
        if (said <= 0.0) {
            return invalid(TOOL_RECORD_CUSTOMER_PAYMENT, "مبلغ الدفعة يجب أن يكون أكبر من صفر.")
        }
        val quote = rateQuote()
        val amountOld = saidToOld(said, args.optString("currency", ""), quote?.sellOld)
            ?: return invalid(
                TOOL_RECORD_CUSTOMER_PAYMENT,
                "عملة الدفعة غير مفهومة أو دولار بلا سعر محفوظ — مرّر currency بقيمة NEW (ليرة جديدة) أو OLD (قديمة) أو USD (دولار بسعر محفوظ) كما نطقها صاحب المحل."
            )
        val balanceBefore = salesRepository.loadCustomerLedger(customer.id).balance
        val balanceAfter = balanceBefore - amountOld
        val effect = when {
            balanceBefore <= 0.0 ->
                "لا دين عليه حاليًا — ستصبح الدفعة رصيدًا دائنًا له: ${Currency.displayMoney(amountOld - balanceBefore, unit)}"
            balanceAfter > 0.0 ->
                "دينه الآن ${Currency.displayMoney(balanceBefore, unit)} ← سيصبح ${Currency.displayMoney(balanceAfter, unit)}"
            balanceAfter < 0.0 ->
                "سيُختم دينه (${Currency.displayMoney(balanceBefore, unit)}) ويصبح له رصيد دائن ${Currency.displayMoney(-balanceAfter, unit)}"
            else ->
                "سيُختم دينه بالكامل (${Currency.displayMoney(balanceBefore, unit)})"
        }
        return Validation.Valid(
            Proposal.CustomerPayment(
                argsJson = args.toString(),
                card = ActionCard(
                    "تسديد دفعة دين",
                    listOf(
                        CardLine("الزبون", customer.name),
                        CardLine("المبلغ", Currency.displayMoney(amountOld, unit))
                    ),
                    effect
                ),
                customer = customer,
                amountOld = amountOld,
                balanceBefore = balanceBefore
            )
        )
    }

    private suspend fun validateReturn(args: JSONObject): Validation {
        val unit = displayUnit()
        val invoiceId = args.optLong("invoiceId", 0L)
        val invoice = db.invoiceDao().getById(invoiceId)
            ?: return invalid(
                TOOL_CREATE_RETURN,
                "فاتورة البيع $invoiceId غير موجودة — اعرض الفواتير بـ list_invoices أولًا."
            )
        val itemsArr = args.optJSONArray("items")
        if (itemsArr == null || itemsArr.length() == 0) {
            return invalid(TOOL_CREATE_RETURN, "الاقتراح بلا بنود — اذكر بنود المرتجع وكمياتها.")
        }
        // Returnable per pool = sold − already returned, computed with
        // the invoice screen's own helpers (returnedQuantities over the
        // invoice's returns) — processReturn re-validates the same
        // figures inside its transaction at execution time.
        val soldItems = db.invoiceItemDao().getByInvoice(invoiceId)
        val soldByKey = soldItems.groupBy { StockLineKey(it.productId, it.variantId) }
            .mapValues { entry -> entry.value.sumOf { it.quantity } }
        val snapshotByKey = soldItems.associateBy { StockLineKey(it.productId, it.variantId) }
        val alreadyReturned = returnedQuantities(db.returnDao().getByInvoice(invoiceId))

        val quantities = LinkedHashMap<StockLineKey, Double>()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i)
                ?: return invalid(TOOL_CREATE_RETURN, "بند غير مفهوم في الاقتراح.")
            val key = StockLineKey(
                o.optLong("productId", 0L),
                if (o.has("variantId") && !o.isNull("variantId")) o.optLong("variantId", 0L) else null
            )
            val snapshot = snapshotByKey[key]
                ?: return invalid(
                    TOOL_CREATE_RETURN,
                    "بند (منتج ${key.productId}) ليس من بنود الفاتورة ${invoice.serial} — خذ البنود من get_invoice."
                )
            val qty = o.optDouble("quantity", 0.0)
            if (qty <= 0.0) {
                return invalid(TOOL_CREATE_RETURN, "كمية إرجاع غير صالحة للبند «${snapshot.displayName}».")
            }
            val returnable = (soldByKey[key] ?: 0.0) - (alreadyReturned[key] ?: 0.0)
            val mergedQty = (quantities[key] ?: 0.0) + qty
            if (mergedQty > returnable + 1e-9) {
                return invalid(
                    TOOL_CREATE_RETURN,
                    "الكمية القابلة للإرجاع من «${snapshot.displayName}» هي ${Numbers.qty(returnable)} فقط " +
                        "(بيعت ${Numbers.qty(soldByKey[key] ?: 0.0)} وأُرجع ${Numbers.qty(alreadyReturned[key] ?: 0.0)} سابقًا) — اسأل صاحب المحل."
                )
            }
            quantities[key] = mergedQty
        }

        val refundTotal = quantities.entries.sumOf { (key, qty) ->
            qty * (snapshotByKey[key]?.unitPrice ?: 0.0)
        }
        val cardLines = ArrayList<CardLine>()
        cardLines += CardLine("الفاتورة", "${invoice.serial} — ${invoice.customerName}")
        for ((key, qty) in quantities) {
            val snapshot = snapshotByKey.getValue(key)
            cardLines += CardLine(
                "${snapshot.displayName} × ${Numbers.qty(qty)} ${snapshot.unit}",
                Currency.displayMoney(qty * snapshot.unitPrice, unit)
            )
        }
        cardLines += CardLine("مجموع المرتجع", Currency.displayMoney(refundTotal, unit))
        // The split preview uses the repository's own computeReturnSplit
        // against the customer's live ledger balance — the same figures
        // processReturn will persist (execution settles the excess as
        // cash, the till's default; see execute()).
        val effect = if (invoice.customerId != null) {
            val ledgerBefore = salesRepository.loadCustomerLedger(invoice.customerId)
            val split = computeReturnSplit(ledgerBefore.balance, refundTotal)
            buildString {
                append("يطفئ دينًا بقدر ${Currency.displayMoney(split.debtExtinguished, unit)}")
                if (split.cashBack > 0.0) {
                    append(" — والباقي ${Currency.displayMoney(split.cashBack, unit)} يُردّ نقدًا للزبون")
                }
                if (split.debtExtinguished > 0.0) {
                    append(" — دينه سيصبح ${Currency.displayMoney(ledgerBefore.balance - split.debtExtinguished, unit)}")
                }
            }
        } else {
            "يُردّ المبلغ كاملًا نقدًا للزبون العابر"
        }
        return Validation.Valid(
            Proposal.Return(
                argsJson = args.toString(),
                card = ActionCard("مرتجع بيع", cardLines, effect),
                invoiceId = invoiceId,
                invoiceSerial = invoice.serial,
                quantities = quantities,
                refundTotalOld = refundTotal
            )
        )
    }

    private suspend fun validatePrint(args: JSONObject): Validation {
        val unit = displayUnit()
        val invoiceId = args.optLong("invoiceId", 0L)
        val data = salesRepository.loadInvoice(invoiceId)
            ?: return invalid(
                TOOL_PRINT_INVOICE,
                "فاتورة البيع $invoiceId غير موجودة — اعرض الفواتير بـ list_invoices أولًا."
            )
        val channel = args.optString("channel", "thermal").lowercase()
        if (channel !in setOf("thermal", "pdf", "whatsapp")) {
            return invalid(TOOL_PRINT_INVOICE, "قناة غير صالحة: $channel (المسموح thermal/pdf/whatsapp).")
        }
        if (channel == "thermal" && !settingsRepository.thermalPrinter.first().configured) {
            return invalid(
                TOOL_PRINT_INVOICE,
                "لا طابعة حرارية مضبوطة في إعدادات التطبيق — اقترح على صاحب المحل قناة pdf أو whatsapp بدلًا منها."
            )
        }
        val invoice = data.invoice
        return Validation.Valid(
            Proposal.Print(
                argsJson = args.toString(),
                card = ActionCard(
                    "طباعة فاتورة",
                    listOf(
                        CardLine("الفاتورة", "${invoice.serial} — ${invoice.customerName}"),
                        CardLine("المجموع", Currency.displayMoney(invoice.total, unit)),
                        CardLine(
                            "القناة", when (channel) {
                                "pdf" -> "ملف PDF — مشاركة"
                                "whatsapp" -> "واتساب — ملخص نصي"
                                else -> "الطابعة الحرارية"
                            }
                        )
                    ),
                    null
                ),
                invoiceId = invoiceId,
                invoiceSerial = invoice.serial,
                channel = channel
            )
        )
    }

    // ------------------------------------------------------------------
    // Wave 3 validators (dev.4) — same discipline: resolve everything
    // app-side, refuse ambiguity back to the model, write NOTHING.
    // ------------------------------------------------------------------

    /** A category name → its row: strict fuzzy qualities only (no ANY_TOKEN guess). */
    private suspend fun resolveCategory(
        categoryName: String
    ): Pair<com.louay.storepos.data.local.CategoryEntity?, List<com.louay.storepos.data.local.CategoryEntity>> {
        val categories = db.categoryDao().getAllOnce()
        val found = categories.firstOrNull { c ->
            ArabicFuzzy.matchQuality(categoryName, c.name) in setOf(
                ArabicFuzzy.Match.EXACT, ArabicFuzzy.Match.PREFIX, ArabicFuzzy.Match.ALL_TOKENS
            )
        }
        return found to categories
    }

    private suspend fun validateCreateProduct(args: JSONObject): Validation {
        val unit = displayUnit()
        val name = args.optString("name").trim()
        if (name.isBlank()) {
            return invalid(TOOL_CREATE_PRODUCT, "اسم المنتج الجديد مطلوب.")
        }
        val products = db.productDao().getAllOnce()
        val dup = products.firstOrNull {
            ArabicFuzzy.normalize(it.name) == ArabicFuzzy.normalize(name)
        }
        if (dup != null) {
            return invalid(
                TOOL_CREATE_PRODUCT,
                "يوجد منتج بنفس الاسم أصلًا: «${dup.name}» (المعرّف ${dup.id}) — لتعديله استخدم update_product بمعرّفه، ولإنشاء منتج مختلف غيّر الاسم."
            )
        }
        val unitName = args.optString("unit", Units.PIECE).trim().ifBlank { Units.PIECE }
        if (unitName !in Units.ALL) {
            return invalid(
                TOOL_CREATE_PRODUCT,
                "وحدة غير معروفة: «$unitName» — وحدات التطبيق هي: ${Units.ALL.joinToString("، ")}."
            )
        }
        val categoryName = args.optString("categoryName").trim()
        val category = if (categoryName.isBlank()) {
            null
        } else {
            val (found, all) = resolveCategory(categoryName)
            found ?: return invalid(
                TOOL_CREATE_PRODUCT,
                "فئة «$categoryName» غير موجودة — الفئات الحالية: " +
                    (all.joinToString("، ") { it.name }.ifBlank { "لا فئات بعد" }) +
                    ". اختر إحداها أو احذف categoryName."
            )
        }
        val sellArg = moneyArg(args, "sellPrice")
            ?: return invalid(TOOL_CREATE_PRODUCT, "سعر البيع مطلوب بصيغة {value, currency}.")
        val sell = when (val r = resolvePrice(sellArg.first, sellArg.second, isSell = true)) {
            is PriceResolution.Resolved -> r
            is PriceResolution.Rejected -> return invalid(TOOL_CREATE_PRODUCT, r.message)
        }
        val buyArg = moneyArg(args, "buyPrice")
        val buy = if (buyArg == null) {
            null
        } else {
            when (val r = resolvePrice(buyArg.first, buyArg.second, isSell = false)) {
                is PriceResolution.Resolved -> r
                is PriceResolution.Rejected -> return invalid(TOOL_CREATE_PRODUCT, r.message)
            }
        }
        val openingQty = if (args.has("openingQty") && !args.isNull("openingQty")) {
            args.optDouble("openingQty", 0.0)
        } else 0.0
        if (openingQty.isNaN() || openingQty < 0.0) {
            return invalid(TOOL_CREATE_PRODUCT, "المخزون الافتتاحي لا يقبل قيمة سالبة.")
        }
        val barcode = args.optString("barcode").trim().ifBlank { null }
        if (barcode != null) {
            val ownerProduct = db.productDao().getByBarcode(barcode)
                ?: db.variantDao().getByBarcode(barcode)?.let { db.productDao().getById(it.productId) }
            if (ownerProduct != null) {
                return invalid(
                    TOOL_CREATE_PRODUCT,
                    "الباركود $barcode مستخدم أصلًا للمنتج «${ownerProduct.name}» — اسأل صاحب المحل قبل إعادة استخدامه لمنتج آخر."
                )
            }
        }
        val product = ProductEntity(
            name = name,
            unit = unitName,
            purchasePrice = buy?.sypPrice ?: 0.0,
            sellPrice = sell.sypPrice,
            barcode = barcode,
            categoryId = category?.id,
            usdSellPrice = sell.usdPeg,
            usdBuyPrice = buy?.usdPeg
        )
        val cardLines = ArrayList<CardLine>()
        cardLines += CardLine("الاسم", name)
        cardLines += CardLine("الفئة", category?.name ?: "بدون فئة")
        cardLines += CardLine("الوحدة", unitName)
        if (buy != null) {
            cardLines += CardLine("سعر الشراء", priceDisplay(buy.sypPrice, buy.usdPeg, unit))
        }
        cardLines += CardLine("سعر البيع", priceDisplay(sell.sypPrice, sell.usdPeg, unit))
        if (openingQty > 0.0) {
            cardLines += CardLine("مخزون افتتاحي", "${Numbers.qty(openingQty)} $unitName")
        }
        return Validation.Valid(
            Proposal.CreateProduct(
                argsJson = args.toString(),
                card = ActionCard(
                    "منتج جديد", cardLines,
                    "سيظهر المنتج فورًا في المخزون ونقطة البيع"
                ),
                product = product,
                openingQty = openingQty
            )
        )
    }

    private suspend fun validateUpdateProduct(args: JSONObject): Validation {
        val unit = displayUnit()
        val productId = args.optLong("productId", 0L)
        val product = db.productDao().getById(productId)
            ?: return invalid(
                TOOL_UPDATE_PRODUCT,
                "منتج بالمعرّف $productId غير موجود — ابحث بـ search_products أولًا ولا تخترع معرّفات."
            )
        var updated = product
        val changeLines = ArrayList<CardLine>()

        if (args.has("name") && !args.isNull("name")) {
            val newName = args.optString("name").trim()
            if (newName.isBlank()) {
                return invalid(TOOL_UPDATE_PRODUCT, "الاسم الجديد فارغ — احذف حقل name إن لم ترد تغييره.")
            }
            if (newName != product.name) {
                val clash = db.productDao().getAllOnce().firstOrNull {
                    it.id != productId &&
                        ArabicFuzzy.normalize(it.name) == ArabicFuzzy.normalize(newName)
                }
                if (clash != null) {
                    return invalid(
                        TOOL_UPDATE_PRODUCT,
                        "الاسم «$newName» مستخدم أصلًا للمنتج «${clash.name}» (المعرّف ${clash.id}) — اختر اسمًا آخر."
                    )
                }
                changeLines += CardLine("الاسم", "«${product.name}» ← «$newName»")
                updated = updated.copy(name = newName)
            }
        }
        if (args.has("categoryName") && !args.isNull("categoryName")) {
            val raw = args.optString("categoryName").trim()
            val newCategory = if (raw.isBlank()) {
                null // "" = فكّ الفئة
            } else {
                val (found, all) = resolveCategory(raw)
                found ?: return invalid(
                    TOOL_UPDATE_PRODUCT,
                    "فئة «$raw» غير موجودة — الفئات الحالية: " +
                        (all.joinToString("، ") { it.name }.ifBlank { "لا فئات بعد" }) + "."
                )
            }
            if (newCategory?.id != product.categoryId) {
                val oldName = product.categoryId?.let { db.categoryDao().getById(it)?.name } ?: "بدون فئة"
                changeLines += CardLine("الفئة", "$oldName ← ${newCategory?.name ?: "بدون فئة"}")
                updated = updated.copy(categoryId = newCategory?.id)
            }
        }
        moneyArg(args, "sellPrice")?.let { sellArg ->
            val sell = when (val r = resolvePrice(sellArg.first, sellArg.second, isSell = true)) {
                is PriceResolution.Resolved -> r
                is PriceResolution.Rejected -> return invalid(TOOL_UPDATE_PRODUCT, r.message)
            }
            if (sell.sypPrice != product.sellPrice || sell.usdPeg != product.usdSellPrice) {
                changeLines += CardLine(
                    "سعر البيع",
                    "${priceDisplay(product.sellPrice, product.usdSellPrice, unit)} ← " +
                        priceDisplay(sell.sypPrice, sell.usdPeg, unit)
                )
                updated = updated.copy(sellPrice = sell.sypPrice, usdSellPrice = sell.usdPeg)
            }
        }
        moneyArg(args, "buyPrice")?.let { buyArg ->
            val buy = when (val r = resolvePrice(buyArg.first, buyArg.second, isSell = false)) {
                is PriceResolution.Resolved -> r
                is PriceResolution.Rejected -> return invalid(TOOL_UPDATE_PRODUCT, r.message)
            }
            if (buy.sypPrice != product.purchasePrice || buy.usdPeg != product.usdBuyPrice) {
                changeLines += CardLine(
                    "سعر الشراء",
                    "${priceDisplay(product.purchasePrice, product.usdBuyPrice, unit)} ← " +
                        priceDisplay(buy.sypPrice, buy.usdPeg, unit)
                )
                updated = updated.copy(purchasePrice = buy.sypPrice, usdBuyPrice = buy.usdPeg)
            }
        }
        if (changeLines.isEmpty()) {
            return invalid(
                TOOL_UPDATE_PRODUCT,
                "لم يتغيّر شيء — إما مرّرت القيم الحالية نفسها، أو لم تمرّر أي حقل. مرّر واحدًا على الأقل من: name / categoryName / sellPrice / buyPrice بقيمة جديدة."
            )
        }
        // ALL prior values — the Wave-4 undo payload.
        val priorJson = JSONObject()
            .put("kind", "update_product")
            .put("productId", product.id)
            .put("name", product.name)
            .put("categoryId", product.categoryId ?: JSONObject.NULL)
            .put("sellPrice", product.sellPrice)
            .put("usdSellPrice", product.usdSellPrice ?: JSONObject.NULL)
            .put("purchasePrice", product.purchasePrice)
            .put("usdBuyPrice", product.usdBuyPrice ?: JSONObject.NULL)
            .toString()
        return Validation.Valid(
            Proposal.UpdateProduct(
                argsJson = args.toString(),
                card = ActionCard(
                    "تعديل منتج",
                    listOf(CardLine("المنتج", product.name)) + changeLines,
                    null
                ),
                updated = updated,
                variants = db.variantDao().getByProduct(productId),
                priorJson = priorJson
            )
        )
    }

    private suspend fun validateAdjustStock(args: JSONObject): Validation {
        val variantId = if (args.has("variantId") && !args.isNull("variantId")) {
            args.optLong("variantId", 0L)
        } else null
        val productId = args.optLong("productId", 0L)
        val variant = variantId?.let {
            db.variantDao().getById(it)
                ?: return invalid(
                    TOOL_ADJUST_STOCK,
                    "متغيّر بالمعرّف $it غير موجود — خذ المتغيّرات من search_products."
                )
        }
        val product = if (variant != null) {
            db.productDao().getById(variant.productId)
                ?: return invalid(TOOL_ADJUST_STOCK, "منتج المتغيّر غير موجود.")
        } else {
            db.productDao().getById(productId)
                ?: return invalid(
                    TOOL_ADJUST_STOCK,
                    "منتج بالمعرّف $productId غير موجود — ابحث بـ search_products أولًا."
                )
        }
        if (variant == null) {
            val variants = db.variantDao().getByProduct(product.id)
            if (variants.isNotEmpty()) {
                return invalid(
                    TOOL_ADJUST_STOCK,
                    "للمنتج «${product.name}» متغيّرات (${variants.joinToString("، ") { it.name }}) ومخزونه فيها — اسأل صاحب المحل أيّ متغيّر يقصد ومرّر variantId."
                )
            }
        }
        val before = variant?.quantity ?: (db.inventoryDao().getQuantity(product.id) ?: 0.0)
        val mode = args.optString("mode", "").uppercase()
        if (mode !in setOf("SET", "DELTA")) {
            return invalid(TOOL_ADJUST_STOCK, "mode غير صالحة: $mode (المسموح SET أو DELTA).")
        }
        if (!args.has("value") || args.isNull("value")) {
            return invalid(TOOL_ADJUST_STOCK, "قيمة التسوية (value) مطلوبة.")
        }
        val value = args.optDouble("value", Double.NaN)
        if (value.isNaN()) {
            return invalid(TOOL_ADJUST_STOCK, "قيمة التسوية يجب أن تكون رقمًا.")
        }
        if (mode == "SET" && value < 0.0) {
            return invalid(TOOL_ADJUST_STOCK, "ضبط المخزون (SET) لا يقبل قيمة سالبة.")
        }
        val target = if (mode == "SET") value else before + value
        if (target < 0.0) {
            return invalid(
                TOOL_ADJUST_STOCK,
                "التسوية ستجعل المخزون سالبًا (الحالي ${Numbers.qty(before)} والتعديل ${Numbers.qty(value)}) — اسأل صاحب المحل."
            )
        }
        if (target == before) {
            return invalid(
                TOOL_ADJUST_STOCK,
                "الكمية الحالية أصلًا ${Numbers.qty(before)} ${product.unit} — لا تغيير."
            )
        }
        val poolName = if (variant != null) "${product.name} — ${variant.name}" else product.name
        val reason = args.optString("reason").trim()
        val cardLines = ArrayList<CardLine>()
        cardLines += CardLine("المنتج", poolName)
        cardLines += CardLine(
            "المخزون",
            "${Numbers.qty(before)} ← ${Numbers.qty(target)} ${product.unit}"
        )
        if (reason.isNotBlank()) cardLines += CardLine("السبب", reason)
        val delta = target - before
        return Validation.Valid(
            Proposal.AdjustStock(
                argsJson = args.toString(),
                card = ActionCard(
                    "تسوية مخزون (جرد)", cardLines,
                    "فرق التسوية: ${if (delta > 0) "+" else ""}${Numbers.qty(delta)} ${product.unit}"
                ),
                product = product,
                variantId = variant?.id,
                targetQty = target,
                previousQty = before
            )
        )
    }

    private suspend fun validateCreatePurchase(args: JSONObject): Validation {
        val unit = displayUnit()
        val supplierId = args.optLong("supplierId", 0L)
        val supplier = db.supplierDao().getById(supplierId)
            ?: return invalid(
                TOOL_CREATE_PURCHASE,
                "مورّد بالمعرّف $supplierId غير موجود — ابحث بـ search_suppliers، وإن كان مورّدًا جديدًا أنشئه أولًا بـ create_supplier ثم أعد الاقتراح بمعرّفه."
            )
        val itemsArr = args.optJSONArray("items")
        if (itemsArr == null || itemsArr.length() == 0) {
            return invalid(TOOL_CREATE_PURCHASE, "الاقتراح بلا بنود — اذكر المنتجات وكمياتها وكلفها.")
        }
        val paymentType = args.optString("paymentType", PaymentModes.FULL).uppercase()
        if (paymentType !in setOf(PaymentModes.FULL, PaymentModes.PARTIAL, PaymentModes.CREDIT)) {
            return invalid(TOOL_CREATE_PURCHASE, "paymentType غير صالحة: $paymentType (المسموح FULL/PARTIAL/CREDIT).")
        }
        val quote = rateQuote()
        val usdOn = settingsRepository.usdEnabled.first()
        val lines = ArrayList<PurchaseLine>()
        // Per-pool stock before, for the card's before → after lines.
        val stockBefore = LinkedHashMap<StockLineKey, Double>()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i)
                ?: return invalid(TOOL_CREATE_PURCHASE, "بند غير مفهوم في الاقتراح.")
            val productId = o.optLong("productId", 0L)
            val product = db.productDao().getById(productId)
                ?: return invalid(
                    TOOL_CREATE_PURCHASE,
                    "منتج بالمعرّف $productId غير موجود — أنشئه أولًا بـ create_product (بطاقتها الخاصة) ثم أعد اقتراح الشراء بمعرّفه الجديد."
                )
            val variants = db.variantDao().getByProduct(productId)
            val variantId = if (o.has("variantId") && !o.isNull("variantId")) {
                o.optLong("variantId", 0L)
            } else null
            val variant = if (variantId != null) {
                variants.firstOrNull { it.id == variantId }
                    ?: return invalid(
                        TOOL_CREATE_PURCHASE,
                        "المتغيّر $variantId ليس من متغيّرات «${product.name}» — خذ المتغيّرات من search_products."
                    )
            } else if (variants.isNotEmpty()) {
                return invalid(
                    TOOL_CREATE_PURCHASE,
                    "للمنتج «${product.name}» متغيّرات (${variants.joinToString("، ") { it.name }}) — اسأل صاحب المحل أيّها يُشترى ومرّر variantId."
                )
            } else null
            val qty = o.optDouble("quantity", 0.0)
            if (qty <= 0.0) {
                return invalid(TOOL_CREATE_PURCHASE, "كمية غير صالحة للمنتج «${product.name}» — يجب أن تكون أكبر من صفر.")
            }
            val costArg = moneyArg(o, "unitCost")
                ?: return invalid(
                    TOOL_CREATE_PURCHASE,
                    "كلفة الوحدة للمنتج «${product.name}» مطلوبة بصيغة {value, currency}."
                )
            if (costArg.first.isNaN() || costArg.first < 0.0) {
                return invalid(TOOL_CREATE_PURCHASE, "كلفة غير صالحة للمنتج «${product.name}».")
            }
            // Per-line conversion app-side: the purchase is then created
            // through the SYP path with the USD peg (when the cost was
            // said in dollars) riding on the line — createPurchase's
            // stock-in moves the pool's buy peg from unitCostUsd in
            // either currency mode.
            val costOld: Double
            val costUsd: Double?
            when (costArg.second.uppercase()) {
                "NEW" -> { costOld = Currency.fromDisplay(costArg.first, DisplayUnit.NEW); costUsd = null }
                "OLD" -> { costOld = costArg.first; costUsd = null }
                "USD" -> {
                    if (!usdOn) {
                        return invalid(
                            TOOL_CREATE_PURCHASE,
                            "الدولار غير مفعّل في هذا المحل — مرّر كلفة «${product.name}» بالليرة (NEW/OLD)."
                        )
                    }
                    val buyRate = quote?.buyOld
                        ?: return invalid(
                            TOOL_CREATE_PURCHASE,
                            "لا يوجد سعر صرف محفوظ — كلفة «${product.name}» بالدولار تحتاج سعرًا مجلوبًا، وإلا مرّرها بالليرة."
                        )
                    costOld = costArg.first * buyRate
                    costUsd = costArg.first
                }
                else -> return invalid(
                    TOOL_CREATE_PURCHASE,
                    "عملة كلفة «${product.name}» غير مفهومة — NEW (ليرة جديدة) أو OLD (قديمة) أو USD (دولار)."
                )
            }
            val key = StockLineKey(productId, variantId)
            if (key !in stockBefore) {
                stockBefore[key] = if (variant != null) {
                    variant.quantity
                } else {
                    db.inventoryDao().getQuantity(productId) ?: 0.0
                }
            }
            lines += PurchaseLine(
                productId = productId,
                productName = product.name,
                unit = product.unit,
                unitCost = costOld,
                quantity = qty,
                variantId = variantId,
                variantName = variant?.name,
                unitCostUsd = costUsd
            )
        }

        val total = lines.sumOf { it.lineTotal }
        val paidOld: Double = when (paymentType) {
            PaymentModes.FULL -> total
            PaymentModes.CREDIT -> 0.0
            else -> { // PARTIAL
                if (!args.has("paidAmount") || args.isNull("paidAmount")) {
                    return invalid(
                        TOOL_CREATE_PURCHASE,
                        "الدفع الجزئي يحتاج المبلغ المدفوع كما نطقه صاحب المحل (paidAmount + paidCurrency)."
                    )
                }
                val converted = saidToOld(
                    args.optDouble("paidAmount", 0.0),
                    args.optString("paidCurrency", ""),
                    quote?.buyOld
                ) ?: return invalid(
                    TOOL_CREATE_PURCHASE,
                    "عملة المبلغ المدفوع غير مفهومة أو دولار بلا سعر محفوظ — NEW (ليرة جديدة) أو OLD (قديمة) أو USD (دولار)."
                )
                if (converted <= 0.0 || converted >= total) {
                    return invalid(
                        TOOL_CREATE_PURCHASE,
                        "المبلغ المدفوع جزئيًا يجب أن يكون أكبر من صفر وأصغر من مجموع الفاتورة — إن كان يساوي المجموع فاستخدم FULL."
                    )
                }
                converted
            }
        }
        val remaining = total - paidOld

        val cardLines = ArrayList<CardLine>()
        cardLines += CardLine("المورّد", supplier.name)
        val stockAfter = LinkedHashMap<StockLineKey, Double>()
        for (line in lines) {
            cardLines += CardLine(
                "${line.displayName} × ${Numbers.qty(line.quantity)} ${line.unit}",
                Currency.displayMoney(line.lineTotal, unit) +
                    (line.unitCostUsd?.let { " (كلفة ${Currency.moneyUsd(it)})" } ?: "")
            )
            val key = line.stockKey
            val after = (stockAfter[key] ?: stockBefore.getValue(key)) + line.quantity
            stockAfter[key] = after
        }
        for ((key, after) in stockAfter) {
            val line = lines.first { it.stockKey == key }
            cardLines += CardLine(
                "مخزون «${line.displayName}»",
                "${Numbers.qty(stockBefore.getValue(key))} ← ${Numbers.qty(after)} ${line.unit}"
            )
        }
        cardLines += CardLine("المجموع", Currency.displayMoney(total, unit))
        cardLines += CardLine(
            "الدفع", when (paymentType) {
                PaymentModes.FULL -> "نقدًا كاملًا"
                PaymentModes.CREDIT -> "على الحساب بالكامل"
                else -> "جزئي — دُفع ${Currency.displayMoney(paidOld, unit)} والباقي مستحق ${Currency.displayMoney(remaining, unit)}"
            }
        )
        val ledger = purchaseRepository.loadSupplierLedger(supplier.id)
        val rawAfter = ledger.rawBalance + remaining
        val effect = buildString {
            when {
                rawAfter > 0.0 ->
                    append("سيصبح المستحق للمورّد «${supplier.name}»: ${Currency.displayMoney(rawAfter, unit)}")
                rawAfter < 0.0 ->
                    append("لن يبقى مستحق للمورّد — رصيدنا عنده: ${Currency.displayMoney(-rawAfter, unit)}")
                else ->
                    append("لن يبقى أي مستحق للمورّد «${supplier.name}»")
            }
            append(" — وستتحدّث كلفة آخر شراء لكل منتج بسعر هذه الفاتورة")
        }
        return Validation.Valid(
            Proposal.CreatePurchase(
                argsJson = args.toString(),
                card = ActionCard("فاتورة شراء جديدة", cardLines, effect),
                supplier = supplier,
                lines = lines,
                paymentMode = paymentType,
                paidOld = paidOld,
                totalOld = total
            )
        )
    }

    private suspend fun validateSupplierPayment(args: JSONObject): Validation {
        val unit = displayUnit()
        val supplierId = args.optLong("supplierId", 0L)
        val supplier = db.supplierDao().getById(supplierId)
            ?: return invalid(
                TOOL_RECORD_SUPPLIER_PAYMENT,
                "مورّد بالمعرّف $supplierId غير موجود — ابحث بـ search_suppliers أولًا."
            )
        val said = args.optDouble("amount", 0.0)
        if (said <= 0.0) {
            return invalid(TOOL_RECORD_SUPPLIER_PAYMENT, "مبلغ الدفعة يجب أن يكون أكبر من صفر.")
        }
        val quote = rateQuote()
        val amountOld = saidToOld(said, args.optString("currency", ""), quote?.buyOld)
            ?: return invalid(
                TOOL_RECORD_SUPPLIER_PAYMENT,
                "عملة الدفعة غير مفهومة أو دولار بلا سعر محفوظ — مرّر currency بقيمة NEW (ليرة جديدة) أو OLD (قديمة) أو USD (دولار بسعر محفوظ) كما نطقها صاحب المحل."
            )
        val ledger = purchaseRepository.loadSupplierLedger(supplier.id)
        val rawBefore = ledger.rawBalance
        val rawAfter = rawBefore - amountOld
        val effect = when {
            rawBefore <= 0.0 ->
                "لا مستحق عليه حاليًا — ستصبح الدفعة سلفة عند المورّد: ${Currency.displayMoney(amountOld - rawBefore, unit)}"
            rawAfter > 0.0 ->
                "مستحقه الآن ${Currency.displayMoney(rawBefore, unit)} ← سيصبح ${Currency.displayMoney(rawAfter, unit)}"
            rawAfter < 0.0 ->
                "سيُختم مستحقه (${Currency.displayMoney(rawBefore, unit)}) ويصبح لنا رصيد عنده ${Currency.displayMoney(-rawAfter, unit)}"
            else ->
                "سيُختم مستحقه بالكامل (${Currency.displayMoney(rawBefore, unit)})"
        }
        return Validation.Valid(
            Proposal.SupplierPayment(
                argsJson = args.toString(),
                card = ActionCard(
                    "تسديد دفعة لمورّد",
                    listOf(
                        CardLine("المورّد", supplier.name),
                        CardLine("المبلغ", Currency.displayMoney(amountOld, unit))
                    ),
                    effect
                ),
                supplier = supplier,
                amountOld = amountOld,
                rawBalanceBefore = rawBefore
            )
        )
    }

    /**
     * create_customer / create_supplier share one shape: a blank name is
     * refused, and an existing party with the same normalized name — or
     * a strict fuzzy match (EXACT/PREFIX/ALL_TOKENS) — bounces back as a
     * question unless the owner already confirmed forceCreate.
     */
    private suspend fun validateCreateParty(args: JSONObject, isCustomer: Boolean): Validation {
        val tool = if (isCustomer) TOOL_CREATE_CUSTOMER else TOOL_CREATE_SUPPLIER
        val kind = if (isCustomer) "زبون" else "مورّد"
        val name = args.optString("name").trim()
        if (name.isBlank()) {
            return invalid(tool, "اسم الـ$kind الجديد مطلوب.")
        }
        val phone = args.optString("phone").trim()
        val force = args.optBoolean("forceCreate", false)
        val existing: List<Pair<Long, String>> = if (isCustomer) {
            db.customerDao().getAllOnce().map { it.id to it.name }
        } else {
            db.supplierDao().getAllOnce().map { it.id to it.name }
        }
        if (!force) {
            val dup = existing.firstOrNull { (_, existingName) ->
                ArabicFuzzy.normalize(existingName) == ArabicFuzzy.normalize(name) ||
                    ArabicFuzzy.matchQuality(name, existingName) in setOf(
                        ArabicFuzzy.Match.EXACT, ArabicFuzzy.Match.PREFIX,
                        ArabicFuzzy.Match.ALL_TOKENS
                    )
            }
            if (dup != null) {
                val dupPhone = if (isCustomer) {
                    db.customerDao().getById(dup.first)?.phone
                } else {
                    db.supplierDao().getById(dup.first)?.phone
                }
                return invalid(
                    tool,
                    "يوجد $kind مشابه أصلًا: «${dup.second}» (المعرّف ${dup.first}، هاتف ${dupPhone?.ifBlank { "—" } ?: "—"}) — " +
                        "اسأل صاحب المحل: إن كان نفس الشخص فاستخدم الموجود بمعرّفه، وإن كان شخصًا آخر فأعد الاقتراح مع forceCreate=true."
                )
            }
        }
        val card = ActionCard(
            if (isCustomer) "زبون جديد" else "مورّد جديد",
            listOf(
                CardLine("الاسم", name),
                CardLine("الهاتف", phone.ifBlank { "بدون هاتف" })
            ),
            if (isCustomer) {
                "سيظهر الزبون فورًا في قائمة الزبائن ونقطة البيع"
            } else {
                "سيظهر المورّد فورًا في قائمة المورّدين وفواتير الشراء"
            }
        )
        return if (isCustomer) {
            Validation.Valid(
                Proposal.CreateCustomer(args.toString(), card, name, phone)
            )
        } else {
            Validation.Valid(
                Proposal.CreateSupplier(args.toString(), card, name, phone)
            )
        }
    }

    /** A resolved whitelist change: stored-form old/new + Arabic labels. */
    private data class SettingChange(
        val keyArabic: String,
        val oldRaw: String,
        val newRaw: String,
        val oldLabel: String,
        val newLabel: String
    )

    private fun boolLabel(v: Boolean): String = if (v) "مفعّل" else "موقوف"

    private fun parseBoolArg(value: String): Boolean? = when (value.lowercase()) {
        "true" -> true
        "false" -> false
        else -> null
    }

    private fun themeLabel(name: String): String = when (name) {
        "LIGHT" -> "فاتح"
        "DARK" -> "داكن"
        else -> "حسب النظام"
    }

    private fun soundPackLabel(pack: Int): String =
        com.louay.storepos.util.SoundManager.PACK_LABELS.getOrElse(pack) { "احترافية هادئة" }

    private fun printerWidthLabel(dots: Int): String = when (dots) {
        com.louay.storepos.data.session.ThermalPrinterSettings.WIDTH_80MM -> "80 مم"
        com.louay.storepos.data.session.ThermalPrinterSettings.WIDTH_58MM -> "58 مم"
        else -> "$dots نقطة"
    }

    /**
     * change_setting validation (spec §6): the key enum is the whole
     * whitelist — every key maps to the EXACT SettingsRepository setter
     * the Settings screen calls, read back through its own flow for the
     * card's «القديم ← الجديد». Keys outside the whitelist (security,
     * AI, cloud, activation, shop identity) do not exist here at all.
     */
    private suspend fun validateChangeSetting(args: JSONObject): Validation {
        val key = args.optString("key").trim()
        val value = args.optString("value").trim()
        fun bad(message: String): Validation = invalid(TOOL_CHANGE_SETTING, message)
        val resolved: SettingChange = when (key) {
            "displayCurrency" -> {
                val newUnit = when (value.uppercase()) {
                    "NEW" -> DisplayUnit.NEW
                    "OLD" -> DisplayUnit.OLD
                    else -> return bad("قيمة displayCurrency يجب أن تكون NEW (ليرة جديدة) أو OLD (ليرة قديمة).")
                }
                val oldUnit = settingsRepository.displayUnit.first()
                SettingChange(
                    "عملة العرض", oldUnit.name, newUnit.name,
                    if (oldUnit == DisplayUnit.NEW) "ليرة جديدة" else "ليرة قديمة",
                    if (newUnit == DisplayUnit.NEW) "ليرة جديدة" else "ليرة قديمة"
                )
            }
            "usdEnabled" -> {
                val newValue = parseBoolArg(value)
                    ?: return bad("قيمة usdEnabled يجب أن تكون true أو false.")
                val oldValue = settingsRepository.usdEnabled.first()
                SettingChange(
                    "تفعيل الدولار", oldValue.toString(), newValue.toString(),
                    boolLabel(oldValue), boolLabel(newValue)
                )
            }
            "lowStockThreshold" -> {
                val newValue = value.toDoubleOrNull()
                    ?: return bad("قيمة lowStockThreshold يجب أن تكون رقمًا (مثال: 5).")
                if (newValue < 0.0) {
                    return bad("حد تنبيه المخزون لا يقبل قيمة سالبة.")
                }
                val oldValue = settingsRepository.lowStockThreshold.first()
                SettingChange(
                    "حد تنبيه المخزون المنخفض", oldValue.toString(), newValue.toString(),
                    Numbers.qty(oldValue), Numbers.qty(newValue)
                )
            }
            "autoPrintAfterSale" -> {
                val newValue = parseBoolArg(value)
                    ?: return bad("قيمة autoPrintAfterSale يجب أن تكون true أو false.")
                val oldValue = settingsRepository.thermalPrinter.first().autoPrint
                SettingChange(
                    "الطباعة التلقائية بعد البيع", oldValue.toString(), newValue.toString(),
                    boolLabel(oldValue), boolLabel(newValue)
                )
            }
            "printerWidth" -> {
                val newDots = when (value) {
                    "58" -> com.louay.storepos.data.session.ThermalPrinterSettings.WIDTH_58MM
                    "80" -> com.louay.storepos.data.session.ThermalPrinterSettings.WIDTH_80MM
                    else -> return bad("قيمة printerWidth يجب أن تكون 58 أو 80.")
                }
                val oldDots = settingsRepository.thermalPrinter.first().widthDots
                SettingChange(
                    "عرض ورق الطابعة", oldDots.toString(), newDots.toString(),
                    printerWidthLabel(oldDots), printerWidthLabel(newDots)
                )
            }
            "soundsMaster" -> {
                val newValue = parseBoolArg(value)
                    ?: return bad("قيمة soundsMaster يجب أن تكون true أو false.")
                val oldValue = settingsRepository.soundEnabled.first()
                SettingChange(
                    "المؤثرات الصوتية", oldValue.toString(), newValue.toString(),
                    boolLabel(oldValue), boolLabel(newValue)
                )
            }
            "soundPack" -> {
                val newValue = value.toIntOrNull()
                if (newValue == null || newValue !in 0..2) {
                    return bad("قيمة soundPack يجب أن تكون 0 (احترافية هادئة) أو 1 (كاشير كلاسيكية) أو 2 (واقعية).")
                }
                val oldValue = settingsRepository.soundPack.first()
                SettingChange(
                    "حزمة الصوت", oldValue.toString(), newValue.toString(),
                    soundPackLabel(oldValue), soundPackLabel(newValue)
                )
            }
            "motionEnabled" -> {
                val newValue = parseBoolArg(value)
                    ?: return bad("قيمة motionEnabled يجب أن تكون true أو false.")
                val oldValue = settingsRepository.animationsEnabled.first()
                SettingChange(
                    "الحركات والمؤثرات البصرية", oldValue.toString(), newValue.toString(),
                    boolLabel(oldValue), boolLabel(newValue)
                )
            }
            "themeMode" -> {
                val newMode = when (value.uppercase()) {
                    "LIGHT" -> ThemeMode.LIGHT
                    "DARK" -> ThemeMode.DARK
                    "SYSTEM" -> ThemeMode.SYSTEM
                    else -> return bad("قيمة themeMode يجب أن تكون LIGHT أو DARK أو SYSTEM.")
                }
                val oldMode = settingsRepository.themeMode.first()
                SettingChange(
                    "مظهر التطبيق", oldMode.name, newMode.name,
                    themeLabel(oldMode.name), themeLabel(newMode.name)
                )
            }
            "rateAutoRefresh" -> {
                val newValue = parseBoolArg(value)
                    ?: return bad("قيمة rateAutoRefresh يجب أن تكون true أو false.")
                val oldValue = settingsRepository.rateAutoRefresh.first()
                SettingChange(
                    "التحديث التلقائي لسعر الصرف (كل 30 دقيقة)",
                    oldValue.toString(), newValue.toString(),
                    boolLabel(oldValue), boolLabel(newValue)
                )
            }
            else -> return bad(
                "مفتاح إعداد غير مسموح: «$key» — المسموح فقط: displayCurrency، usdEnabled، " +
                    "lowStockThreshold، autoPrintAfterSale، printerWidth، soundsMaster، soundPack، " +
                    "motionEnabled، themeMode، rateAutoRefresh. إعدادات الأمان والترخيص والنسخ السحابي " +
                    "واسم المحل تُغيَّر يدويًا فقط."
            )
        }
        if (resolved.newRaw == resolved.oldRaw) {
            return bad(
                "قيمة «${resolved.keyArabic}» الحالية هي أصلًا «${resolved.oldLabel}» — لا تغيير."
            )
        }
        val summaryText = "غُيّر إعداد «${resolved.keyArabic}» من «${resolved.oldLabel}» إلى «${resolved.newLabel}»"
        return Validation.Valid(
            Proposal.ChangeSetting(
                argsJson = args.toString(),
                card = ActionCard(
                    "تغيير إعداد",
                    listOf(
                        CardLine("الإعداد", resolved.keyArabic),
                        CardLine("القيمة الحالية", resolved.oldLabel),
                        CardLine("القيمة الجديدة", resolved.newLabel)
                    ),
                    null
                ),
                key = key,
                newRaw = resolved.newRaw,
                oldRaw = resolved.oldRaw,
                summaryText = summaryText
            )
        )
    }

    // ------------------------------------------------------------------
    // Execution — only ever called AFTER the owner tapped «نفّذ».
    // Every path is the screen's own repository call; failures throw
    // with an Arabic, owner-facing message.
    // ------------------------------------------------------------------

    suspend fun execute(proposal: Proposal): Execution = when (proposal) {
        is Proposal.Sale -> executeSale(proposal)
        is Proposal.CustomerPayment -> executeCustomerPayment(proposal)
        is Proposal.Return -> executeReturn(proposal)
        is Proposal.Print -> executePrint(proposal)
        is Proposal.CreateProduct -> executeCreateProduct(proposal)
        is Proposal.UpdateProduct -> executeUpdateProduct(proposal)
        is Proposal.AdjustStock -> executeAdjustStock(proposal)
        is Proposal.CreatePurchase -> executeCreatePurchase(proposal)
        is Proposal.SupplierPayment -> executeSupplierPayment(proposal)
        is Proposal.CreateCustomer -> executeCreateCustomer(proposal)
        is Proposal.CreateSupplier -> executeCreateSupplier(proposal)
        is Proposal.ChangeSetting -> executeChangeSetting(proposal)
    }

    private suspend fun executeSale(p: Proposal.Sale): Execution {
        val unit = displayUnit()
        // THE till path: SalesRepository.checkout — the exact call
        // PosViewModel.checkout makes (SYP-canonical; the live quote's
        // buy rate rides along for cost snapshots, like the POS passes).
        val invoiceId = salesRepository.checkout(
            lines = p.lines,
            customer = p.customer,
            paymentMode = p.paymentMode,
            paidInput = p.paidOld,
            currency = Currencies.SYP,
            buyOldRate = p.buyOldRate
        )
        val invoice = db.invoiceDao().getById(invoiceId)
            ?: throw IllegalStateException("أُنشئت البيعة لكن تعذّرت قراءة فاتورتها")
        // 1.4-dev.7 surface unification: the reported remaining is the
        // shared ledger's PINNED figure for THIS invoice (its own
        // sale-time payment stays on it), never the stored sale-time
        // column — the same figure the invoice screen and prints show.
        val ledgerAfter = p.customer?.let { salesRepository.loadCustomerLedger(it.id) }
        val liveRemaining = ledgerAfter?.remainingFor(invoiceId) ?: invoice.remaining
        val summary = buildString {
            append("فاتورة ${invoice.serial} بمجموع ${Currency.displayMoney(invoice.total, unit)}")
            if (liveRemaining > 0.0 && p.customer != null) {
                append(" — دين «${p.customer.name}» الآن ${Currency.displayMoney(ledgerAfter!!.balance, unit)}")
            }
        }
        val modelResult = JSONObject()
            .put("ok", true)
            .put("invoiceId", invoiceId)
            .put("serial", invoice.serial)
            .put("total", moneyJson(invoice.total, unit))
            .put("paid", moneyJson(invoice.paid, unit))
            .put("remaining", moneyJson(liveRemaining, unit))
        if (p.customer != null) {
            modelResult.put("customerName", p.customer.name)
            modelResult.put(
                "customerBalanceAfter",
                moneyJson(ledgerAfter!!.balance, unit)
            )
        }
        return Execution(
            summary = summary,
            relatedId = invoiceId,
            reversibleJson = JSONObject()
                .put("kind", "sale")
                .put("invoiceId", invoiceId)
                .toString(),
            modelResult = modelResult
        )
    }

    private suspend fun executeCustomerPayment(p: Proposal.CustomerPayment): Execution {
        val unit = displayUnit()
        // The customer file's own settlement call.
        salesRepository.recordPayment(p.customer.id, p.amountOld)
        val balanceAfter = salesRepository.loadCustomerLedger(p.customer.id).balance
        val summary = "دفعة ${Currency.displayMoney(p.amountOld, unit)} من دين «${p.customer.name}»" +
            " — دينه الآن ${Currency.displayMoney(balanceAfter, unit)}"
        return Execution(
            summary = summary,
            relatedId = null,
            // recordPayment returns no row id; the undo (Wave 4) targets
            // the payment by (customer, amount, execution time) — the
            // same triple the payments ledger can match.
            reversibleJson = JSONObject()
                .put("kind", "customer_payment")
                .put("customerId", p.customer.id)
                .put("amountOld", p.amountOld)
                .put("executedAtMs", System.currentTimeMillis())
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("customerName", p.customer.name)
                .put("amount", moneyJson(p.amountOld, unit))
                .put("balanceAfter", moneyJson(balanceAfter, unit))
        )
    }

    private suspend fun executeReturn(p: Proposal.Return): Execution {
        val unit = displayUnit()
        // The invoice return flow's own call. The excess-over-debt half
        // settles as CASH — processReturn's own default and the till's
        // physical default; the card's effect line showed this split
        // before the owner confirmed.
        val returnId = salesRepository.processReturn(
            invoiceId = p.invoiceId,
            quantities = p.quantities,
            settleExcessAsCash = true
        )
        return Execution(
            summary = "مرتجع بقيمة ${Currency.displayMoney(p.refundTotalOld, unit)} من فاتورة ${p.invoiceSerial}",
            relatedId = returnId,
            reversibleJson = JSONObject()
                .put("kind", "return")
                .put("returnId", returnId)
                .put("invoiceId", p.invoiceId)
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("returnId", returnId)
                .put("invoiceSerial", p.invoiceSerial)
                .put("refundTotal", moneyJson(p.refundTotalOld, unit))
        )
    }

    private suspend fun executePrint(p: Proposal.Print): Execution {
        val unit = displayUnit()
        val data = salesRepository.loadInvoice(p.invoiceId)
            ?: throw IllegalStateException("الفاتورة غير موجودة")
        val invoice = data.invoice
        // The InvoiceScreen figures, derived identically: truthful live
        // remaining (the ledger's PINNED figure for a registered customer, else
        // total − paid − returns) and the derived display-paid
        // (total − returns − remaining) every output of that screen uses.
        val returnsTotal = salesRepository.loadReturns(p.invoiceId).sumOf { it.total }
        val remaining = if (invoice.customerId != null) {
            salesRepository.loadCustomerLedger(invoice.customerId).remainingFor(p.invoiceId)
        } else {
            maxOf(0.0, invoice.total - invoice.paid - returnsTotal)
        }
        val displayPaid = invoice.total - returnsTotal - remaining
        val session = sessionRepository.session.first()
        val logo = session.logoPath.takeIf { it.isNotBlank() }?.let { path ->
            withContext(Dispatchers.IO) { imageStore.loadLogoBitmap(path) }
        }
        return when (p.channel) {
            "pdf" -> {
                val file = withContext(Dispatchers.IO) {
                    pdfGenerator.generate(
                        data, session.storeName, session.ownerPhone,
                        remainingOverride = remaining, logo = logo,
                        paidOverride = displayPaid, returnsTotal = returnsTotal,
                        displayUnit = unit
                    )
                }
                Execution(
                    summary = "أُنشئ PDF الفاتورة ${invoice.serial} — اختر وجهة المشاركة",
                    relatedId = p.invoiceId,
                    reversibleJson = null,
                    modelResult = JSONObject()
                        .put("ok", true)
                        .put("channel", "pdf")
                        .put("serial", invoice.serial)
                        .put("note", "أُنشئ ملف PDF وفُتحت مشاركته على الشاشة."),
                    uiAction = UiAction.SharePdf(file)
                )
            }
            "whatsapp" -> {
                val uri = InvoicePdfGenerator.whatsAppSummaryUri(
                    data, session.storeName,
                    remainingOverride = remaining,
                    paidOverride = displayPaid, returnsTotal = returnsTotal,
                    displayUnit = unit
                ) ?: throw IllegalStateException("لا يوجد رقم هاتف صحيح لزبون هذه الفاتورة")
                Execution(
                    summary = "فُتح واتساب بملخص الفاتورة ${invoice.serial}",
                    relatedId = p.invoiceId,
                    reversibleJson = null,
                    modelResult = JSONObject()
                        .put("ok", true)
                        .put("channel", "whatsapp")
                        .put("serial", invoice.serial)
                        .put("note", "فُتح واتساب بملخص الفاتورة النصي على الشاشة."),
                    uiAction = UiAction.OpenWhatsApp(uri)
                )
            }
            else -> { // thermal — the InvoiceScreen thermal path verbatim
                val settings = settingsRepository.thermalPrinter.first()
                ThermalPrinter.printInvoice(
                    appContext, settings, data, session.storeName, session.ownerPhone,
                    remaining, logo = logo,
                    paidOverride = displayPaid, returnsTotal = returnsTotal,
                    displayUnit = unit
                ).getOrElse { e ->
                    throw IllegalStateException(e.message ?: "فشلت الطباعة الحرارية")
                }
                Execution(
                    summary = "طُبعت الفاتورة ${invoice.serial} على الطابعة الحرارية",
                    relatedId = p.invoiceId,
                    reversibleJson = null,
                    modelResult = JSONObject()
                        .put("ok", true)
                        .put("channel", "thermal")
                        .put("serial", invoice.serial)
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Wave 3 executors (dev.4) — each is the screen's own save call:
    // ProductEdit's saveNew/saveExisting, the purchase form's
    // createPurchase, the party screens' add calls, and the Settings
    // screen's own SettingsRepository setters.
    // ------------------------------------------------------------------

    private suspend fun executeCreateProduct(p: Proposal.CreateProduct): Execution {
        val unit = displayUnit()
        // ProductEditViewModel.saveNew's exact call (no variants).
        val productId = storeRepository.addProductWithVariants(
            p.product, p.openingQty, emptyList()
        )
        val summary = buildString {
            append("أُنشئ المنتج «${p.product.name}» بسعر بيع ")
            append(priceDisplay(p.product.sellPrice, p.product.usdSellPrice, unit))
            if (p.openingQty > 0.0) {
                append(" — مخزون افتتاحي ${Numbers.qty(p.openingQty)} ${p.product.unit}")
            }
        }
        val modelResult = JSONObject()
            .put("ok", true)
            .put("productId", productId)
            .put("name", p.product.name)
            .put("unit", p.product.unit)
            .put("sellPrice", moneyJson(p.product.sellPrice, unit))
            .put("openingQty", p.openingQty)
        p.product.usdSellPrice?.let { modelResult.put("usdSellPeg", it) }
        return Execution(
            summary = summary,
            relatedId = productId,
            reversibleJson = JSONObject()
                .put("kind", "create_product")
                .put("productId", productId)
                .toString(),
            modelResult = modelResult
        )
    }

    private suspend fun executeUpdateProduct(p: Proposal.UpdateProduct): Execution {
        val unit = displayUnit()
        // ProductEditViewModel.saveExisting's exact call: the product
        // row plus its (unchanged) variant set, quantity untouched.
        storeRepository.updateProductWithVariants(p.updated, null, p.variants)
        return Execution(
            summary = "حُدّث المنتج «${p.updated.name}»",
            relatedId = p.updated.id,
            reversibleJson = p.priorJson,
            modelResult = JSONObject()
                .put("ok", true)
                .put("productId", p.updated.id)
                .put("name", p.updated.name)
                .put("sellPrice", moneyJson(p.updated.sellPrice, unit))
                .put("buyPrice", moneyJson(p.updated.purchasePrice, unit))
        )
    }

    private suspend fun executeAdjustStock(p: Proposal.AdjustStock): Execution {
        // The ProductEdit save path again: the form writes a stock
        // quantity through updateProductWithVariants — the product pool
        // via its quantity argument, a variant pool via the variant
        // row's quantity inside the reconciled set.
        if (p.variantId != null) {
            val variants = db.variantDao().getByProduct(p.product.id)
            storeRepository.updateProductWithVariants(
                p.product, null,
                variants.map { v ->
                    if (v.id == p.variantId) v.copy(quantity = p.targetQty) else v
                }
            )
        } else {
            storeRepository.updateProductWithVariants(
                p.product, p.targetQty, db.variantDao().getByProduct(p.product.id)
            )
        }
        val poolName = if (p.variantId != null) {
            "${p.product.name} — ${db.variantDao().getById(p.variantId)?.name ?: ""}"
        } else {
            p.product.name
        }
        return Execution(
            summary = "سُوّي مخزون «$poolName»: ${Numbers.qty(p.previousQty)} ← " +
                "${Numbers.qty(p.targetQty)} ${p.product.unit}",
            relatedId = p.product.id,
            reversibleJson = JSONObject()
                .put("kind", "adjust_stock")
                .put("productId", p.product.id)
                .put("variantId", p.variantId ?: JSONObject.NULL)
                .put("previousQty", p.previousQty)
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("productName", poolName)
                .put("previousQty", p.previousQty)
                .put("newQty", p.targetQty)
        )
    }

    private suspend fun executeCreatePurchase(p: Proposal.CreatePurchase): Execution {
        val unit = displayUnit()
        // The purchase form's own call. Lines were converted app-side
        // to canonical SYP (USD-entered costs ride as unitCostUsd so
        // the stock-in still moves each pool's buy peg), so the SYP
        // path carries everything: stock-in + last-cost-wins + pegs.
        val purchaseId = purchaseRepository.createPurchase(
            supplierId = p.supplier.id,
            supplierName = p.supplier.name,
            supplierPhone = p.supplier.phone,
            lines = p.lines,
            paid = p.paidOld,
            paymentMode = p.paymentMode,
            currency = Currencies.SYP
        )
        val purchase = db.purchaseDao().getById(purchaseId)
            ?: throw IllegalStateException("أُنشئت فاتورة الشراء لكن تعذّرت قراءتها")
        val supplierLedger = purchaseRepository.loadSupplierLedger(p.supplier.id)
        val balanceAfter = supplierLedger.rawBalance
        // 1.4-dev.7 surface unification: the reported remaining is the
        // supplier ledger's PINNED figure for THIS purchase, matching
        // the purchase detail screen — not the stored purchase-time
        // column (identical at creation unless the supplier carried a
        // settlement pool, in which case the ledger figure is truth).
        val livePurchaseRemaining = supplierLedger.remainingFor(purchaseId)
        val summary = buildString {
            append("فاتورة شراء ${purchase.serial} بمجموع ${Currency.displayMoney(purchase.total, unit)}")
            if (balanceAfter > 0.0) {
                append(" — المستحق للمورّد «${p.supplier.name}» الآن ${Currency.displayMoney(balanceAfter, unit)}")
            }
        }
        return Execution(
            summary = summary,
            relatedId = purchaseId,
            reversibleJson = JSONObject()
                .put("kind", "purchase")
                .put("purchaseId", purchaseId)
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("purchaseId", purchaseId)
                .put("serial", purchase.serial)
                .put("supplierName", p.supplier.name)
                .put("total", moneyJson(purchase.total, unit))
                .put("paid", moneyJson(purchase.paid, unit))
                .put("remaining", moneyJson(livePurchaseRemaining, unit))
                .put("supplierBalanceAfter", moneyJson(balanceAfter, unit))
        )
    }

    private suspend fun executeSupplierPayment(p: Proposal.SupplierPayment): Execution {
        val unit = displayUnit()
        // The «الزبائن والموردون» settlement call (CustomersScreen /
        // PurchaseDetail): supplier-level, FIFO-allocated by the ledger.
        purchaseRepository.recordSupplierPayment(p.supplier.id, p.amountOld)
        val balanceAfter = purchaseRepository.loadSupplierLedger(p.supplier.id).rawBalance
        val summary = buildString {
            append("دفعة ${Currency.displayMoney(p.amountOld, unit)} للمورّد «${p.supplier.name}»")
            if (balanceAfter > 0.0) {
                append(" — مستحقه الآن ${Currency.displayMoney(balanceAfter, unit)}")
            } else {
                append(" — خالص، لا مستحق عليه")
            }
        }
        return Execution(
            summary = summary,
            relatedId = null,
            // Same (supplier, amount, time) targeting as customer payments.
            reversibleJson = JSONObject()
                .put("kind", "supplier_payment")
                .put("supplierId", p.supplier.id)
                .put("amountOld", p.amountOld)
                .put("executedAtMs", System.currentTimeMillis())
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("supplierName", p.supplier.name)
                .put("amount", moneyJson(p.amountOld, unit))
                .put("balanceAfter", moneyJson(balanceAfter, unit))
        )
    }

    private suspend fun executeCreateCustomer(p: Proposal.CreateCustomer): Execution {
        // The customers screen's own add call (CustomersViewModel.save).
        val customerId = storeRepository.addCustomer(
            CustomerEntity(name = p.name, phone = p.phone)
        )
        return Execution(
            summary = "أُضيف الزبون «${p.name}»",
            relatedId = customerId,
            reversibleJson = JSONObject()
                .put("kind", "create_customer")
                .put("customerId", customerId)
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("customerId", customerId)
                .put("name", p.name)
        )
    }

    private suspend fun executeCreateSupplier(p: Proposal.CreateSupplier): Execution {
        // The suppliers list's own add call (CustomersViewModel.save).
        val supplierId = purchaseRepository.addSupplier(
            SupplierEntity(name = p.name, phone = p.phone)
        )
        return Execution(
            summary = "أُضيف المورّد «${p.name}»",
            relatedId = supplierId,
            reversibleJson = JSONObject()
                .put("kind", "create_supplier")
                .put("supplierId", supplierId)
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("supplierId", supplierId)
                .put("name", p.name)
        )
    }

    private suspend fun executeChangeSetting(p: Proposal.ChangeSetting): Execution {
        // The Settings screen's own setters, one per whitelist key —
        // the same calls its switches/radios make (printer changes go
        // through setThermalPrinter with a copy, exactly like the UI).
        when (p.key) {
            "displayCurrency" -> settingsRepository.setDisplayUnit(DisplayUnit.valueOf(p.newRaw))
            "usdEnabled" -> settingsRepository.setUsdEnabled(p.newRaw.toBoolean())
            "lowStockThreshold" -> settingsRepository.setLowStockThreshold(p.newRaw.toDouble())
            "autoPrintAfterSale" -> {
                val current = settingsRepository.thermalPrinter.first()
                settingsRepository.setThermalPrinter(
                    current.copy(autoPrint = p.newRaw.toBoolean())
                )
            }
            "printerWidth" -> {
                val current = settingsRepository.thermalPrinter.first()
                settingsRepository.setThermalPrinter(
                    current.copy(widthDots = p.newRaw.toInt())
                )
            }
            "soundsMaster" -> settingsRepository.setSoundEnabled(p.newRaw.toBoolean())
            "soundPack" -> settingsRepository.setSoundPack(p.newRaw.toInt())
            "motionEnabled" -> settingsRepository.setAnimationsEnabled(p.newRaw.toBoolean())
            "themeMode" -> settingsRepository.setThemeMode(ThemeMode.valueOf(p.newRaw))
            "rateAutoRefresh" -> settingsRepository.setRateAutoRefresh(p.newRaw.toBoolean())
            else -> throw IllegalStateException("مفتاح إعداد غير معروف: ${p.key}")
        }
        return Execution(
            summary = p.summaryText,
            relatedId = null,
            reversibleJson = JSONObject()
                .put("kind", "change_setting")
                .put("key", p.key)
                .put("oldValue", p.oldRaw)
                .toString(),
            modelResult = JSONObject()
                .put("ok", true)
                .put("key", p.key)
                .put("summary", p.summaryText)
        )
    }

    // ------------------------------------------------------------------
    // Audit log (spec §5) — one row per EXECUTED / CANCELLED / FAILED
    // decision, written by the chat ViewModel at decision time.
    // ------------------------------------------------------------------

    suspend fun logAudit(
        commandText: String,
        toolName: String,
        argsJson: String,
        status: String,
        summary: String = "",
        relatedId: Long? = null,
        reversibleJson: String? = null
    ): Long = db.aiActionDao().insert(
        AiActionEntity(
            commandText = commandText,
            toolName = toolName,
            argsJson = argsJson,
            resultSummary = summary,
            status = status,
            reversibleJson = reversibleJson,
            relatedId = relatedId
        )
    )
}
