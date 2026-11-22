package com.louay.storepos.data.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.room.withTransaction
import com.louay.storepos.data.local.AiActionEntity
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.DebtEntity
import com.louay.storepos.data.local.HeldSaleEntity
import com.louay.storepos.data.local.InventoryEntity
import com.louay.storepos.data.local.InvoiceEntity
import com.louay.storepos.data.local.InvoiceItemEntity
import com.louay.storepos.data.local.PaymentEntity
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.PurchaseInvoiceEntity
import com.louay.storepos.data.local.PurchaseItemEntity
import com.louay.storepos.data.local.ReturnEntity
import com.louay.storepos.data.local.SettingEntity
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.local.SupplierPaymentEntity
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.util.ImageStore
import com.louay.storepos.util.Numbers
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Full JSON backup of every Room table plus product images (Base64),
 * exported to Downloads/StorePOS/backup_YYYYMMDD.json and importable back
 * (import wipes the database first — the UI asks for confirmation).
 * Format version 3 (app v1.6) adds categories, product_variants, the product
 * category link and invoice-item variant snapshots; import stays backward
 * compatible with v1/v2 files (absent keys decode as empty/null).
 *
 * Format version 4 (app v1.7): each product now carries its photo INLINE as
 * `imageData` (Base64 NO_WRAP of the stored JPEG) instead of the old shared
 * top-level "images" map — one copy of the bytes, traveling with its product
 * through every export path (Downloads export, the automatic folder backup,
 * all built on [buildBackupJson]). Backups therefore grow by the images' size; that is
 * intended (photos are ≤ ~250KB each since v1.7). Import still honors the
 * legacy "images" map so v1–v3 files restore exactly as before.
 *
 * Restore safety: import parses and validates the WHOLE file into entity
 * lists BEFORE touching the database; the wipe and the inserts then run
 * inside ONE transaction, so a malformed backup can never destroy the
 * live database. The backup also carries the shop profile (name + phone,
 * never the PIN) and key preferences (printer, USD switch, low-stock
 * threshold) as additive `profile`/`prefs` objects — files without them
 * restore exactly as before.
 * Uses org.json only; no serialization library.
 */
class BackupRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository
) {

    suspend fun buildBackupJson(): String = db.withTransaction {
        // dev.7 audit: every table read below runs inside ONE Room
        // transaction, so the export is a consistent snapshot — a sale
        // landing mid-export can no longer tear an invoice from its items.
        val root = JSONObject()
        root.put("app", "StorePOS")
        root.put("version", 4)
        root.put("exportedAt", System.currentTimeMillis())

        root.put("categories", JSONArray().apply {
            db.categoryDao().getAllOnce().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("name", c.name); put("createdAt", c.createdAt)
                })
            }
        })
        root.put("products", JSONArray().apply {
            db.productDao().getAllOnce().forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("name", p.name); put("unit", p.unit)
                    put("purchasePrice", p.purchasePrice); put("sellPrice", p.sellPrice)
                    // DB v8 (app v1.2-dev.6): the USD peg travels too —
                    // additive key; older readers ignore it, and backups
                    // without it restore unpegged.
                    put("usdSellPrice", p.usdSellPrice ?: JSONObject.NULL)
                    // DB v10 (app v1.3): the buy peg travels too — same
                    // additive-key discipline as usdSellPrice.
                    put("usdBuyPrice", p.usdBuyPrice ?: JSONObject.NULL)
                    put("imageFile", p.imagePath?.let { File(it).name } ?: JSONObject.NULL)
                    // v4: the photo itself, inline (Base64 NO_WRAP) when the
                    // file exists — the restore writes these exact bytes back.
                    val imageData = p.imagePath?.let { path ->
                        val file = File(path)
                        if (file.exists()) {
                            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                        } else null
                    }
                    put("imageData", imageData ?: JSONObject.NULL)
                    put("createdAt", p.createdAt)
                    put("barcode", p.barcode ?: JSONObject.NULL)
                    put("categoryId", p.categoryId ?: JSONObject.NULL)
                })
            }
        })
        root.put("product_variants", JSONArray().apply {
            db.variantDao().getAllOnce().forEach { v ->
                put(JSONObject().apply {
                    put("id", v.id); put("productId", v.productId); put("name", v.name)
                    put("sellPrice", v.sellPrice ?: JSONObject.NULL)
                    put("usdSellPrice", v.usdSellPrice ?: JSONObject.NULL)
                    put("usdBuyPrice", v.usdBuyPrice ?: JSONObject.NULL)
                    put("purchasePrice", v.purchasePrice ?: JSONObject.NULL)
                    put("barcode", v.barcode ?: JSONObject.NULL)
                    put("quantity", v.quantity); put("createdAt", v.createdAt)
                })
            }
        })
        root.put("inventory", JSONArray().apply {
            db.inventoryDao().getAllOnce().forEach { row ->
                put(JSONObject().apply {
                    put("productId", row.productId); put("quantity", row.quantity)
                })
            }
        })
        root.put("customers", JSONArray().apply {
            db.customerDao().getAllOnce().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("name", c.name); put("phone", c.phone)
                    put("createdAt", c.createdAt)
                })
            }
        })
        // DB v6 (app v1.2): suppliers travel too — purchases reference them
        // and their balances derive from purchase invoices, so a restore
        // without them would orphan the whole buying side. Additive root
        // key in the held_sales tradition: the format version stays 4, and
        // backups written before v1.2 simply have no such key.
        root.put("suppliers", JSONArray().apply {
            db.supplierDao().getAllOnce().forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("phone", s.phone)
                    put("createdAt", s.createdAt)
                })
            }
        })
        root.put("invoices", JSONArray().apply {
            db.invoiceDao().getAllOnce().forEach { inv ->
                put(JSONObject().apply {
                    put("id", inv.id); put("serial", inv.serial)
                    put("customerId", inv.customerId ?: JSONObject.NULL)
                    put("customerName", inv.customerName); put("customerPhone", inv.customerPhone)
                    put("total", inv.total); put("paid", inv.paid); put("remaining", inv.remaining)
                    put("paymentMode", inv.paymentMode); put("createdAt", inv.createdAt)
                    // DB v7 (app v1.2-dev.3): the frozen currency snapshot.
                    // Additive fields — older readers ignore them, and
                    // restores of older backups default to SYP on the way in.
                    put("currency", inv.currency)
                    put("rateSellOld", inv.rateSellOld ?: JSONObject.NULL)
                    put("rateBuyOld", inv.rateBuyOld ?: JSONObject.NULL)
                    put("totalCurrency", inv.totalCurrency ?: JSONObject.NULL)
                })
            }
        })
        root.put("invoice_items", JSONArray().apply {
            db.invoiceItemDao().getAllOnce().forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id); put("invoiceId", item.invoiceId); put("productId", item.productId)
                    put("productName", item.productName); put("unit", item.unit)
                    put("quantity", item.quantity); put("unitPrice", item.unitPrice)
                    put("lineTotal", item.lineTotal)
                    // DB v9 (dev.7): the cost snapshot travels too —
                    // additive key; backups without it restore unitCost 0.
                    put("unitCost", item.unitCost)
                    put("variantId", item.variantId ?: JSONObject.NULL)
                    put("variantName", item.variantName ?: JSONObject.NULL)
                })
            }
        })
        // DB v6 (app v1.2): purchase invoices + their items, same fidelity
        // as sales invoices (snapshots and variant keys included).
        root.put("purchase_invoices", JSONArray().apply {
            db.purchaseDao().getAllOnce().forEach { pur ->
                put(JSONObject().apply {
                    put("id", pur.id); put("serial", pur.serial)
                    put("supplierId", pur.supplierId ?: JSONObject.NULL)
                    put("supplierName", pur.supplierName); put("supplierPhone", pur.supplierPhone)
                    put("total", pur.total); put("paid", pur.paid); put("remaining", pur.remaining)
                    put("paymentMode", pur.paymentMode); put("createdAt", pur.createdAt)
                    // DB v7 (app v1.2-dev.3): frozen currency snapshot,
                    // additive exactly like the sales side above.
                    put("currency", pur.currency)
                    put("rateSellOld", pur.rateSellOld ?: JSONObject.NULL)
                    put("rateBuyOld", pur.rateBuyOld ?: JSONObject.NULL)
                    put("totalCurrency", pur.totalCurrency ?: JSONObject.NULL)
                })
            }
        })
        root.put("purchase_items", JSONArray().apply {
            db.purchaseItemDao().getAllOnce().forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id); put("invoiceId", item.invoiceId); put("productId", item.productId)
                    put("productName", item.productName); put("unit", item.unit)
                    put("quantity", item.quantity); put("unitCost", item.unitCost)
                    put("lineTotal", item.lineTotal)
                    put("variantId", item.variantId ?: JSONObject.NULL)
                    put("variantName", item.variantName ?: JSONObject.NULL)
                })
            }
        })
        root.put("payments", JSONArray().apply {
            db.paymentDao().getAllOnce().forEach { pay ->
                put(JSONObject().apply {
                    put("id", pay.id); put("customerId", pay.customerId)
                    put("invoiceId", pay.invoiceId ?: JSONObject.NULL)
                    put("amount", pay.amount); put("createdAt", pay.createdAt); put("note", pay.note)
                })
            }
        })
        // DB v11 (app v1.3): supplier settlements travel too — the 16th
        // table. Additive root key in the suppliers/held_sales tradition:
        // the format version stays 4, and backups written before v11
        // simply have no such key (they restore with zero settlements).
        root.put("supplier_payments", JSONArray().apply {
            db.supplierPaymentDao().getAllOnce().forEach { pay ->
                put(JSONObject().apply {
                    put("id", pay.id); put("supplierId", pay.supplierId)
                    put("amount", pay.amount); put("note", pay.note)
                    put("createdAt", pay.createdAt)
                })
            }
        })
        root.put("debts", JSONArray().apply {
            db.debtDao().getAllOnce().forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id); put("customerId", d.customerId); put("invoiceId", d.invoiceId)
                    put("amount", d.amount); put("createdAt", d.createdAt)
                })
            }
        })
        root.put("returns", JSONArray().apply {
            db.returnDao().getAllOnce().forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id); put("invoiceId", r.invoiceId)
                    put("customerId", r.customerId ?: JSONObject.NULL)
                    put("total", r.total); put("itemsJson", r.itemsJson)
                    put("createdAt", r.createdAt)
                    // v1.8.1 (DB v4): the return split's persisted cash half.
                    // Additive field — older readers ignore it, and restores
                    // of older backups default it to 0 on the way in.
                    put("cashRefunded", r.cashRefunded)
                })
            }
        })
        // v1.11 (DB v5): parked sales travel too — a restore must never
        // silently drop a cart the cashier set aside. Additive root key in
        // the cashRefunded tradition: the format version stays 4, and
        // backups written before v1.11 simply have no such key (they
        // restore with zero held sales).
        root.put("held_sales", JSONArray().apply {
            db.heldSaleDao().getAllOnce().forEach { h ->
                put(JSONObject().apply {
                    put("id", h.id); put("createdAt", h.createdAt); put("label", h.label)
                    put("customerId", h.customerId ?: JSONObject.NULL)
                    put("linesJson", h.linesJson); put("totalAtHold", h.totalAtHold)
                })
            }
        })
        // DB v12 (AI assistant Wave 2): the assistant's audit log travels
        // too — accountability must survive a phone switch exactly like
        // the money tables (spec §5). The CHAT itself never travels (it
        // is never persisted at all). Additive root key in the
        // suppliers/held_sales tradition: the format version stays 4,
        // and backups written before v12 simply have no such key.
        root.put("ai_actions", JSONArray().apply {
            db.aiActionDao().getAllOnce().forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id); put("createdAtMs", a.createdAtMs)
                    put("commandText", a.commandText); put("toolName", a.toolName)
                    put("argsJson", a.argsJson); put("resultSummary", a.resultSummary)
                    put("status", a.status)
                    put("reversibleJson", a.reversibleJson ?: JSONObject.NULL)
                    put("relatedId", a.relatedId ?: JSONObject.NULL)
                })
            }
        })
        root.put("settings", JSONArray().apply {
            db.settingDao().getAllOnce().forEach { s ->
                put(JSONObject().apply { put("key", s.key); put("value", s.value) })
            }
        })

        // Shop identity + key preferences (additive root keys in the
        // suppliers/held_sales tradition — the format version stays 4):
        // a restore onto a new phone must bring the shop's name/phone,
        // printer and dollar switch with it, not just its tables. The
        // PIN NEVER travels — it is a credential, not shop data.
        val sessionState = sessionRepository.session.first()
        root.put("profile", JSONObject().apply {
            put("storeName", sessionState.storeName)
            put("ownerPhone", sessionState.ownerPhone)
        })
        val printer = settingsRepository.thermalPrinter.first()
        root.put("prefs", JSONObject().apply {
            put("printerMac", printer.mac ?: JSONObject.NULL)
            put("printerName", printer.name ?: JSONObject.NULL)
            put("printerWidth", printer.widthDots)
            put("usdEnabled", settingsRepository.usdEnabled.first())
            put("lowStockThreshold", settingsRepository.lowStockThreshold.first())
        })

        // v1.3-dev.6: the subscription state travels too (owner: «عند
        // تحديث التطبيق لماذا يختفي اشتراكه ويعود لتجربة الأيام الـ3»).
        // Paid days live in app-private prefs that an uninstall or a
        // phone switch wipes — the owner's own backup must be able to
        // give them back. Only the entitlement fields travel; the
        // elapsed-realtime anchor is device-lived time and stays local.
        val license = settingsRepository.licensePrefs.first()
        root.put("license", JSONObject().apply {
            put("firstRunDay", license.firstRunDay)
            put("lastSeenDay", license.lastSeenDay)
            put("paidUntilDay", license.paidUntilDay)
            put("redeemedMonths", license.redeemedMonths)
            put("name", license.name)
            put("phone", license.phone)
        })

        // v1.9: the owner's logo travels with the backup (Base64 PNG, the
        // same NO_WRAP convention as product photos) so changing phones
        // never loses the shop's brand. No logo set → no key at all.
        val logoPath = sessionState.logoPath
        if (logoPath.isNotBlank()) {
            val logoFile = File(logoPath)
            if (logoFile.exists()) {
                root.put("storeLogo", JSONObject().apply {
                    put("fileName", logoFile.name)
                    put("data", Base64.encodeToString(logoFile.readBytes(), Base64.NO_WRAP))
                })
            }
        }

        // v4: no top-level "images" map anymore — photos travel inline per
        // product (see `imageData` above), so the bytes exist exactly once.
        root.toString(2)
    }

    /** Writes the backup JSON into Downloads/StorePOS and returns a user-facing location label. */
    suspend fun exportToDownloads(): String = withContext(Dispatchers.IO) {
        val json = buildBackupJson()
        val fileName = "backup_${Numbers.todayFileStamp()}.json"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/StorePOS")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذر إنشاء ملف النسخة الاحتياطية")
            resolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: error("تعذر كتابة ملف النسخة الاحتياطية")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "StorePOS"
            ).apply { mkdirs() }
            File(dir, fileName).writeText(json, Charsets.UTF_8)
        }
        "Downloads/StorePOS/$fileName"
    }

    /**
     * Reads a backup JSON from [uri] and rebuilds the whole database from it.
     *
     * Two phases, strictly ordered: (1) PARSE — every array is decoded and
     * validated into entity lists while the live database is untouched, so
     * a malformed file throws here and the shop's data survives byte-for-
     * byte; (2) COMMIT — the wipe and all inserts run inside ONE Room
     * transaction, so the restore is atomic as well as safe.
     */
    suspend fun importFrom(uri: Uri) = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
            ?: error("تعذر قراءة ملف النسخة الاحتياطية")
        val root = JSONObject(text)
        require(root.optString("app") == "StorePOS") { "هذا الملف ليس نسخة احتياطية من متجري POS" }

        // Restore images first so product rows can point at real local paths.
        // (Files only — the database is still untouched at this point.)
        val productsDir = File(context.filesDir, "products").apply { mkdirs() }
        val restoredPaths = HashMap<String, String>()
        // v4: names → paths for photos written from inline `imageData` during
        // THIS import (kept separate from the legacy map so the two never mix).
        val embeddedImagePaths = HashMap<String, String>()
        val images = root.optJSONObject("images") ?: JSONObject()
        val imageNames = images.keys()
        while (imageNames.hasNext()) {
            val name = imageNames.next()
            val bytes = Base64.decode(images.getString(name), Base64.NO_WRAP)
            val file = File(productsDir, name)
            file.writeBytes(bytes)
            restoredPaths[name] = file.absolutePath
        }

        // ---- Phase 1: parse + validate EVERYTHING (no database writes) ----
        val newSettings = ArrayList<SettingEntity>()
        root.optJSONArray("settings")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newSettings += SettingEntity(o.getString("key"), o.getString("value"))
            }
        }
        // Categories first (v1.6 files only — v1/v2 files simply have no key).
        val newCategories = ArrayList<CategoryEntity>()
        root.optJSONArray("categories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newCategories += CategoryEntity(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val newProducts = ArrayList<ProductEntity>()
        root.optJSONArray("products")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val imageFile = if (o.isNull("imageFile")) null else o.getString("imageFile")
                // v4: the photo embedded inline in the file wins; v1–v3
                // backups (no imageData key) use the legacy name map.
                val embeddedImage =
                    if (o.has("imageData") && !o.isNull("imageData")) o.getString("imageData") else null
                val restoredImagePath = embeddedImage?.let {
                    restoreEmbeddedImage(productsDir, it, imageFile, embeddedImagePaths)
                } ?: imageFile?.let { restoredPaths[it] }
                newProducts += ProductEntity(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    unit = o.getString("unit"),
                    purchasePrice = o.getDouble("purchasePrice"),
                    sellPrice = o.getDouble("sellPrice"),
                    imagePath = restoredImagePath,
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    // Backups from app ≤1.4 have no barcode key — restore as none.
                    barcode = if (o.has("barcode") && !o.isNull("barcode")) {
                        o.getString("barcode").ifBlank { null }
                    } else null,
                    // Backups from app ≤1.5.1 have no categoryId key — restore as none.
                    categoryId = if (o.has("categoryId") && !o.isNull("categoryId")) {
                        o.getLong("categoryId")
                    } else null,
                    // Backups from app <1.2-dev.6 have no usdSellPrice key — restore unpegged.
                    usdSellPrice = if (o.has("usdSellPrice") && !o.isNull("usdSellPrice")) {
                        o.getDouble("usdSellPrice")
                    } else null,
                    // Backups from app <1.3 have no usdBuyPrice key — restore unpegged.
                    usdBuyPrice = if (o.has("usdBuyPrice") && !o.isNull("usdBuyPrice")) {
                        o.getDouble("usdBuyPrice")
                    } else null
                )
            }
        }
        // Variants (v1.6 files only). Their stock lives in these rows.
        val newVariants = ArrayList<ProductVariantEntity>()
        root.optJSONArray("product_variants")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newVariants += ProductVariantEntity(
                    id = o.getLong("id"),
                    productId = o.getLong("productId"),
                    name = o.getString("name"),
                    sellPrice = if (o.isNull("sellPrice")) null else o.getDouble("sellPrice"),
                    // Pre-dev.6 backups have no variant peg — restore as none.
                    usdSellPrice = if (o.isNull("usdSellPrice")) null else o.getDouble("usdSellPrice"),
                    // Pre-v10 backups have no variant buy peg — restore as none.
                    usdBuyPrice = if (o.isNull("usdBuyPrice")) null else o.getDouble("usdBuyPrice"),
                    purchasePrice = if (o.isNull("purchasePrice")) null else o.getDouble("purchasePrice"),
                    barcode = if (o.has("barcode") && !o.isNull("barcode")) {
                        o.getString("barcode").ifBlank { null }
                    } else null,
                    quantity = o.optDouble("quantity", 0.0),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val newInventory = ArrayList<InventoryEntity>()
        root.optJSONArray("inventory")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newInventory += InventoryEntity(o.getLong("productId"), o.getDouble("quantity"))
            }
        }
        val newCustomers = ArrayList<CustomerEntity>()
        root.optJSONArray("customers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newCustomers += CustomerEntity(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    phone = o.getString("phone"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        // Suppliers (DB v6 files only — older backups have no key and
        // restore with an empty suppliers table).
        val newSuppliers = ArrayList<SupplierEntity>()
        root.optJSONArray("suppliers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newSuppliers += SupplierEntity(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    phone = o.getString("phone"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val newInvoices = ArrayList<InvoiceEntity>()
        root.optJSONArray("invoices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newInvoices += InvoiceEntity(
                    id = o.getLong("id"),
                    serial = o.getString("serial"),
                    customerId = if (o.isNull("customerId")) null else o.getLong("customerId"),
                    customerName = o.getString("customerName"),
                    customerPhone = o.optString("customerPhone", ""),
                    total = o.getDouble("total"),
                    paid = o.getDouble("paid"),
                    remaining = o.getDouble("remaining"),
                    paymentMode = o.getString("paymentMode"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    // Backups from app < dev.3 have no currency keys — restore as SYP.
                    currency = o.optString("currency", "SYP").ifBlank { "SYP" },
                    rateSellOld = if (o.has("rateSellOld") && !o.isNull("rateSellOld")) {
                        o.getDouble("rateSellOld")
                    } else null,
                    rateBuyOld = if (o.has("rateBuyOld") && !o.isNull("rateBuyOld")) {
                        o.getDouble("rateBuyOld")
                    } else null,
                    totalCurrency = if (o.has("totalCurrency") && !o.isNull("totalCurrency")) {
                        o.getDouble("totalCurrency")
                    } else null
                )
            }
        }
        val newInvoiceItems = ArrayList<InvoiceItemEntity>()
        root.optJSONArray("invoice_items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newInvoiceItems += InvoiceItemEntity(
                    id = o.getLong("id"),
                    invoiceId = o.getLong("invoiceId"),
                    productId = o.getLong("productId"),
                    productName = o.getString("productName"),
                    unit = o.getString("unit"),
                    quantity = o.getDouble("quantity"),
                    unitPrice = o.getDouble("unitPrice"),
                    lineTotal = o.getDouble("lineTotal"),
                    // Backups from app < v9 have no cost snapshot — restore as 0.
                    unitCost = o.optDouble("unitCost", 0.0),
                    // Backups from app ≤1.5.1 have no variant keys — restore as none.
                    variantId = if (o.has("variantId") && !o.isNull("variantId")) {
                        o.getLong("variantId")
                    } else null,
                    variantName = if (o.has("variantName") && !o.isNull("variantName")) {
                        o.getString("variantName")
                    } else null
                )
            }
        }
        // Purchase invoices + items (DB v6 files only). Invoices are
        // inserted before their items — purchase_items carries the FK.
        val newPurchases = ArrayList<PurchaseInvoiceEntity>()
        root.optJSONArray("purchase_invoices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newPurchases += PurchaseInvoiceEntity(
                    id = o.getLong("id"),
                    serial = o.getString("serial"),
                    supplierId = if (o.isNull("supplierId")) null else o.getLong("supplierId"),
                    supplierName = o.getString("supplierName"),
                    supplierPhone = o.optString("supplierPhone", ""),
                    total = o.getDouble("total"),
                    paid = o.getDouble("paid"),
                    remaining = o.getDouble("remaining"),
                    paymentMode = o.getString("paymentMode"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    // Backups from app < dev.3 have no currency keys — restore as SYP.
                    currency = o.optString("currency", "SYP").ifBlank { "SYP" },
                    rateSellOld = if (o.has("rateSellOld") && !o.isNull("rateSellOld")) {
                        o.getDouble("rateSellOld")
                    } else null,
                    rateBuyOld = if (o.has("rateBuyOld") && !o.isNull("rateBuyOld")) {
                        o.getDouble("rateBuyOld")
                    } else null,
                    totalCurrency = if (o.has("totalCurrency") && !o.isNull("totalCurrency")) {
                        o.getDouble("totalCurrency")
                    } else null
                )
            }
        }
        val newPurchaseItems = ArrayList<PurchaseItemEntity>()
        root.optJSONArray("purchase_items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newPurchaseItems += PurchaseItemEntity(
                    id = o.getLong("id"),
                    invoiceId = o.getLong("invoiceId"),
                    productId = o.getLong("productId"),
                    productName = o.getString("productName"),
                    unit = o.getString("unit"),
                    quantity = o.getDouble("quantity"),
                    unitCost = o.getDouble("unitCost"),
                    lineTotal = o.getDouble("lineTotal"),
                    variantId = if (o.has("variantId") && !o.isNull("variantId")) {
                        o.getLong("variantId")
                    } else null,
                    variantName = if (o.has("variantName") && !o.isNull("variantName")) {
                        o.getString("variantName")
                    } else null
                )
            }
        }
        val newPayments = ArrayList<PaymentEntity>()
        root.optJSONArray("payments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newPayments += PaymentEntity(
                    id = o.getLong("id"),
                    customerId = o.getLong("customerId"),
                    invoiceId = if (o.isNull("invoiceId")) null else o.getLong("invoiceId"),
                    amount = o.getDouble("amount"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    note = o.optString("note", "")
                )
            }
        }
        // Supplier settlements (DB v11 files only — older backups have
        // no key and restore with an empty supplier_payments table).
        val newSupplierPayments = ArrayList<SupplierPaymentEntity>()
        root.optJSONArray("supplier_payments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newSupplierPayments += SupplierPaymentEntity(
                    id = o.getLong("id"),
                    supplierId = o.getLong("supplierId"),
                    amount = o.getDouble("amount"),
                    note = o.optString("note", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val newDebts = ArrayList<DebtEntity>()
        root.optJSONArray("debts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newDebts += DebtEntity(
                    id = o.getLong("id"),
                    customerId = o.getLong("customerId"),
                    invoiceId = o.getLong("invoiceId"),
                    amount = o.getDouble("amount"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val newReturns = ArrayList<ReturnEntity>()
        root.optJSONArray("returns")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newReturns += ReturnEntity(
                    id = o.getLong("id"),
                    invoiceId = o.getLong("invoiceId"),
                    customerId = if (o.isNull("customerId")) null else o.getLong("customerId"),
                    // DB v9: totals are REAL now; getDouble reads the
                    // whole-pound integers of older backups unchanged.
                    total = o.getDouble("total"),
                    itemsJson = o.getString("itemsJson"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    // Backups written before v1.8.1 have no such key: the
                    // return then reads as legacy (no cash handed back),
                    // exactly like a pre-v4 database row.
                    cashRefunded = o.optDouble("cashRefunded", 0.0)
                )
            }
        }
        // Held sales (v1.11 files only — older backups have no key and
        // restore with an empty held_sales table).
        val newHeldSales = ArrayList<HeldSaleEntity>()
        root.optJSONArray("held_sales")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newHeldSales += HeldSaleEntity(
                    id = o.getLong("id"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    label = o.optString("label", ""),
                    customerId = if (o.isNull("customerId")) null else o.getLong("customerId"),
                    linesJson = o.getString("linesJson"),
                    totalAtHold = o.optDouble("totalAtHold", 0.0)
                )
            }
        }

        // AI-assistant audit log (DB v12 files only — older backups have
        // no key and restore with an empty ai_actions table).
        val newAiActions = ArrayList<AiActionEntity>()
        root.optJSONArray("ai_actions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                newAiActions += AiActionEntity(
                    id = o.getLong("id"),
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    commandText = o.optString("commandText", ""),
                    toolName = o.optString("toolName", ""),
                    argsJson = o.optString("argsJson", ""),
                    resultSummary = o.optString("resultSummary", ""),
                    status = o.optString("status", ""),
                    reversibleJson = if (o.isNull("reversibleJson")) null else o.optString("reversibleJson"),
                    relatedId = if (o.isNull("relatedId")) null else o.getLong("relatedId")
                )
            }
        }

        // ---- Phase 2: wipe + insert, atomically ----
        // The file has fully proven parseable by now; only here is the
        // live database touched, and the clear runs INSIDE the same
        // transaction as the inserts, so even a mid-commit failure rolls
        // the whole restore back.
        db.withTransaction {
            db.clearAllTables()
            newSettings.forEach { db.settingDao().put(it) }
            if (newCategories.isNotEmpty()) db.categoryDao().insertAll(newCategories)
            if (newProducts.isNotEmpty()) db.productDao().insertAll(newProducts)
            if (newVariants.isNotEmpty()) db.variantDao().insertAll(newVariants)
            if (newInventory.isNotEmpty()) db.inventoryDao().upsertAll(newInventory)
            if (newCustomers.isNotEmpty()) db.customerDao().insertAll(newCustomers)
            if (newSuppliers.isNotEmpty()) db.supplierDao().insertAll(newSuppliers)
            if (newInvoices.isNotEmpty()) db.invoiceDao().insertAll(newInvoices)
            if (newInvoiceItems.isNotEmpty()) db.invoiceItemDao().insertAll(newInvoiceItems)
            if (newPurchases.isNotEmpty()) db.purchaseDao().insertAll(newPurchases)
            if (newPurchaseItems.isNotEmpty()) db.purchaseItemDao().insertAll(newPurchaseItems)
            if (newPayments.isNotEmpty()) db.paymentDao().insertAll(newPayments)
            if (newSupplierPayments.isNotEmpty()) {
                db.supplierPaymentDao().insertAll(newSupplierPayments)
            }
            if (newDebts.isNotEmpty()) db.debtDao().insertAll(newDebts)
            if (newReturns.isNotEmpty()) db.returnDao().insertAll(newReturns)
            if (newHeldSales.isNotEmpty()) db.heldSaleDao().insertAll(newHeldSales)
            if (newAiActions.isNotEmpty()) db.aiActionDao().insertAll(newAiActions)
        }

        // Shop identity + key preferences (backups written before this
        // round have neither object — the current profile/prefs then stay
        // exactly as they are). Applied only AFTER the database restore
        // above has committed, through the repositories' own setters.
        // The PIN is never part of a backup and is never touched here.
        root.optJSONObject("profile")?.let { profile ->
            sessionRepository.updateProfile(
                storeName = profile.optString("storeName", ""),
                ownerPhone = profile.optString("ownerPhone", "")
            )
        }
        root.optJSONObject("prefs")?.let { prefs ->
            if (prefs.has("printerMac") || prefs.has("printerName") || prefs.has("printerWidth")) {
                // The printer's behavior toggles (autoPrint/drawerPulse)
                // are not part of the backup — the current ones survive.
                val currentPrinter = settingsRepository.thermalPrinter.first()
                settingsRepository.setThermalPrinter(
                    currentPrinter.copy(
                        mac = if (prefs.isNull("printerMac")) null else prefs.optString("printerMac"),
                        name = if (prefs.isNull("printerName")) null else prefs.optString("printerName"),
                        widthDots = prefs.optInt("printerWidth", currentPrinter.widthDots)
                    )
                )
            }
            if (prefs.has("usdEnabled")) {
                settingsRepository.setUsdEnabled(prefs.getBoolean("usdEnabled"))
            }
            if (prefs.has("lowStockThreshold")) {
                settingsRepository.setLowStockThreshold(prefs.getDouble("lowStockThreshold"))
            }
        }
        // Subscription merge (v1.3-dev.6): restoring can only ever ADD
        // entitlement, never regress it — the paid window takes the
        // later of local/backup, redeemed months union, the trial's
        // first day takes the earlier (a restore cannot mint fresh
        // trial days), and the device-lived elapsed anchor, the attempt
        // throttle and the identity record's local values stay local.
        root.optJSONObject("license")?.let { lic ->
            val local = settingsRepository.licensePrefs.first()
            val backupFirstRun = lic.optLong("firstRunDay", 0L)
            val backupMonths = lic.optString("redeemedMonths", "")
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val localMonths = local.redeemedMonths
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }
            settingsRepository.saveLicensePrefs(
                local.copy(
                    firstRunDay = when {
                        local.firstRunDay == 0L -> backupFirstRun
                        backupFirstRun > 0L -> minOf(local.firstRunDay, backupFirstRun)
                        else -> local.firstRunDay
                    },
                    lastSeenDay = maxOf(local.lastSeenDay, lic.optLong("lastSeenDay", 0L)),
                    paidUntilDay = maxOf(local.paidUntilDay, lic.optLong("paidUntilDay", -1L)),
                    redeemedMonths = (localMonths + backupMonths).distinct().joinToString(","),
                    name = lic.optString("name", "").ifBlank { local.name },
                    phone = lic.optString("phone", "").ifBlank { local.phone }
                )
            )
        }

        // v1.9: the owner's logo restores with the backup (full-restore
        // semantics — a backup WITHOUT a logo clears the current one, so the
        // restored shop looks exactly like the backed-up shop).
        val imageStore = ImageStore(context)
        val logoObj = root.optJSONObject("storeLogo")
        val logoData = logoObj?.optString("data")?.takeIf { it.isNotBlank() }
        val restoredLogoPath = if (logoData != null) {
            runCatching { Base64.decode(logoData, Base64.NO_WRAP) }.getOrNull()
                ?.let { bytes -> imageStore.writeLogoPng(bytes) }
        } else null
        if (restoredLogoPath != null) {
            sessionRepository.setLogoPath(restoredLogoPath)
        } else {
            imageStore.deleteLogo()
            sessionRepository.setLogoPath("")
        }
    }

    /**
     * Writes one v4 inline photo ([base64]) into the products dir, returning
     * its absolute path. The recorded file name is kept when free; if a stale
     * file already owns it, a `_1`, `_2`… suffix keeps the restore lossless
     * (nothing is silently overwritten). A name already written during THIS
     * import (two products sharing one photo) is reused via [registry].
     * Round-trip guarantee: the bytes written are exactly the bytes the
     * exporter read from the source file.
     */
    private fun restoreEmbeddedImage(
        productsDir: File,
        base64: String,
        recordedName: String?,
        registry: MutableMap<String, String>
    ): String? {
        val bytes = runCatching { Base64.decode(base64, Base64.NO_WRAP) }.getOrNull()
        if (bytes == null || bytes.isEmpty()) return null
        val name = recordedName?.let { File(it).name }?.takeIf { it.isNotBlank() }
            ?: "img_restored_${System.nanoTime()}.jpg"
        registry[name]?.let { return it }
        var candidate = File(productsDir, name)
        if (candidate.exists()) {
            val stem = name.substringBeforeLast('.')
            val ext = name.substringAfterLast('.', "jpg")
            var n = 1
            while (candidate.exists()) {
                candidate = File(productsDir, "${stem}_$n.$ext")
                n++
            }
        }
        val written = runCatching {
            candidate.writeBytes(bytes)
            candidate.absolutePath
        }.getOrNull()
        if (written != null) registry[name] = written
        return written
    }
}
