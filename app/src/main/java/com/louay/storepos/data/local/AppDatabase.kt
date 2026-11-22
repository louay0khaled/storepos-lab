package com.louay.storepos.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProductEntity::class,
        InventoryEntity::class,
        CustomerEntity::class,
        InvoiceEntity::class,
        InvoiceItemEntity::class,
        PaymentEntity::class,
        DebtEntity::class,
        SettingEntity::class,
        ReturnEntity::class,
        CategoryEntity::class,
        ProductVariantEntity::class,
        HeldSaleEntity::class,
        SupplierEntity::class,
        PurchaseInvoiceEntity::class,
        PurchaseItemEntity::class,
        SupplierPaymentEntity::class,
        AiActionEntity::class
    ],
    version = 12,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun customerDao(): CustomerDao
    abstract fun invoiceDao(): InvoiceDao
    abstract fun invoiceItemDao(): InvoiceItemDao
    abstract fun paymentDao(): PaymentDao
    abstract fun debtDao(): DebtDao
    abstract fun settingDao(): SettingDao
    abstract fun returnDao(): ReturnDao
    abstract fun categoryDao(): CategoryDao
    abstract fun variantDao(): VariantDao
    abstract fun heldSaleDao(): HeldSaleDao
    abstract fun supplierDao(): SupplierDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun purchaseItemDao(): PurchaseItemDao
    abstract fun supplierPaymentDao(): SupplierPaymentDao
    abstract fun aiActionDao(): AiActionDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /**
         * v1 → v2 (app v1.5): products gain a nullable barcode column and the new
         * `returns` table (table #9) appears. The CREATE TABLE below mirrors exactly
         * what Room generates for [ReturnEntity] on a fresh v2 install (same column
         * order, types and nullability), so migrated and fresh schemas are identical.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN barcode TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `returns` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`invoiceId` INTEGER NOT NULL, " +
                        "`customerId` INTEGER, " +
                        "`total` INTEGER NOT NULL, " +
                        "`itemsJson` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
            }
        }

        /**
         * v2 → v3 (app v1.6): owner-defined categories (table #10) and simple
         * product variants (table #11), products gain a nullable categoryId, and
         * invoice_items gain variantId/variantName sale snapshots. The CREATE
         * TABLEs mirror exactly what Room generates for [CategoryEntity] and
         * [ProductVariantEntity] on a fresh v3 install — same column order,
         * types, nullability and defaults (entities declare
         * @ColumnInfo(defaultValue = "0") where the SQL says DEFAULT 0).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `categories` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL DEFAULT 0)"
                )
                db.execSQL("ALTER TABLE products ADD COLUMN categoryId INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `product_variants` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`productId` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`sellPrice` REAL, " +
                        "`purchasePrice` REAL, " +
                        "`barcode` TEXT, " +
                        "`quantity` REAL NOT NULL DEFAULT 0, " +
                        "`createdAt` INTEGER NOT NULL DEFAULT 0)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_product_variants_productId` " +
                        "ON `product_variants` (`productId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_product_variants_barcode` " +
                        "ON `product_variants` (`barcode`)"
                )
                db.execSQL("ALTER TABLE invoice_items ADD COLUMN variantId INTEGER")
                db.execSQL("ALTER TABLE invoice_items ADD COLUMN variantName TEXT")
            }
        }

        /**
         * v3 → v4 (app v1.8.1): `returns` gains `cashRefunded` — the cash part of
         * a return that was physically handed back to the customer, i.e. the
         * persisted half of the return split (see [ReturnEntity.cashRefunded]).
         * A pure ADD COLUMN with DEFAULT 0: every pre-existing return reads as
         * «no cash was handed back», which is exactly the accounting-fix model
         * for legacy data (their lump مرتجع credit rows stay in payments as
         * history and are excluded from cash-paid by the ledger). No data is
         * touched, so the upgrade is lossless by construction.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE returns ADD COLUMN `cashRefunded` REAL NOT NULL DEFAULT 0")
            }
        }

        /**
         * v4 → v5 (app v1.11): the new `held_sales` table (table #12) for
         * parked carts («تعليق البيعة»). The CREATE TABLE mirrors exactly
         * what Room generates for [HeldSaleEntity] on a fresh v5 install —
         * same column order (entity field order), types and nullability;
         * the entity declares no @ColumnInfo defaults, so the SQL carries
         * no DEFAULT clauses. Pure table creation: no existing data moves.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `held_sales` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`label` TEXT NOT NULL, " +
                        "`customerId` INTEGER, " +
                        "`linesJson` TEXT NOT NULL, " +
                        "`totalAtHold` REAL NOT NULL)"
                )
            }
        }

        /**
         * v5 → v6 (app v1.2): the buying side — suppliers (table #13),
         * purchase_invoices (#14) and purchase_items (#15). The CREATE TABLEs
         * mirror exactly what Room generates for the entities on a fresh v6
         * install — same column order (entity field order), types and
         * nullability; the entities declare no @ColumnInfo defaults, so the
         * SQL carries no DEFAULT clauses. purchase_items keeps the FK to its
         * invoice (ON DELETE CASCADE) and the two indices invoice_items has.
         * Pure table creation: no existing data moves.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `suppliers` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`phone` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `purchase_invoices` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`serial` TEXT NOT NULL, " +
                        "`supplierId` INTEGER, " +
                        "`supplierName` TEXT NOT NULL, " +
                        "`supplierPhone` TEXT NOT NULL, " +
                        "`total` REAL NOT NULL, " +
                        "`paid` REAL NOT NULL, " +
                        "`remaining` REAL NOT NULL, " +
                        "`paymentMode` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `purchase_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`invoiceId` INTEGER NOT NULL, " +
                        "`productId` INTEGER NOT NULL, " +
                        "`productName` TEXT NOT NULL, " +
                        "`unit` TEXT NOT NULL, " +
                        "`quantity` REAL NOT NULL, " +
                        "`unitCost` REAL NOT NULL, " +
                        "`lineTotal` REAL NOT NULL, " +
                        "`variantId` INTEGER, " +
                        "`variantName` TEXT, " +
                        "FOREIGN KEY(`invoiceId`) REFERENCES `purchase_invoices`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_purchase_items_invoiceId` " +
                        "ON `purchase_items` (`invoiceId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_purchase_items_productId` " +
                        "ON `purchase_items` (`productId`)"
                )
            }
        }

        /**
         * v6 → v7 (app v1.2-dev.3): dual currency. `invoices` and
         * `purchase_invoices` each gain the same four columns: `currency`
         * (TEXT NOT NULL DEFAULT 'SYP' — matching the entities'
         * @ColumnInfo(defaultValue = "SYP"), so every pre-existing invoice
         * reads as a lira invoice), plus the nullable captured-rate/total
         * snapshot columns `rateSellOld`, `rateBuyOld`, `totalCurrency`
         * (REAL, no default). Pure ADD COLUMNs: no data moves, and the
         * SYP-canonical money columns are untouched.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE invoices ADD COLUMN `currency` TEXT NOT NULL DEFAULT 'SYP'")
                db.execSQL("ALTER TABLE invoices ADD COLUMN `rateSellOld` REAL")
                db.execSQL("ALTER TABLE invoices ADD COLUMN `rateBuyOld` REAL")
                db.execSQL("ALTER TABLE invoices ADD COLUMN `totalCurrency` REAL")
                db.execSQL("ALTER TABLE purchase_invoices ADD COLUMN `currency` TEXT NOT NULL DEFAULT 'SYP'")
                db.execSQL("ALTER TABLE purchase_invoices ADD COLUMN `rateSellOld` REAL")
                db.execSQL("ALTER TABLE purchase_invoices ADD COLUMN `rateBuyOld` REAL")
                db.execSQL("ALTER TABLE purchase_invoices ADD COLUMN `totalCurrency` REAL")
            }
        }

        /**
         * v7 → v8 (app v1.2-dev.6): USD price pegging. `products` and
         * `product_variants` each gain a nullable `usdSellPrice` (REAL, no
         * default): null = the row is priced manually in SYP exactly as
         * before; a value = the sell price follows the dollar, resolved at
         * read time from this base × the current saved quote. Pure ADD
         * COLUMNs — no stored price is read, converted or rewritten.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN `usdSellPrice` REAL")
                db.execSQL("ALTER TABLE product_variants ADD COLUMN `usdSellPrice` REAL")
            }
        }

        /**
         * v8 → v9 (app v1.2-dev.7 calculations audit): two exactness fixes.
         * (1) `invoice_items` gains `unitCost` — the cost snapshot profit is
         * computed from (the variant's purchase price when set, else the
         * product's), backfilled best-effort from CURRENT prices for
         * existing rows; checkout writes it exactly from v9 on.
         * (2) `returns.total` changes INTEGER → REAL: a refund is the exact
         * Σ qty × snapshot unit price, and whole-pound rounding at write
         * time over-refunded fractional-quantity returns (0.5-unit events).
         * SQLite cannot retype a column in place, so `returns` is rebuilt
         * with the exact fresh-install v9 shape (same column order as the
         * entity) and its rows copied across with the total cast to REAL.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE invoice_items ADD COLUMN `unitCost` REAL NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE invoice_items SET unitCost = COALESCE(" +
                        "(SELECT COALESCE(v.purchasePrice, p.purchasePrice) FROM products p " +
                        "LEFT JOIN product_variants v ON v.id = invoice_items.variantId " +
                        "WHERE p.id = invoice_items.productId), 0)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `returns_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`invoiceId` INTEGER NOT NULL, " +
                        "`customerId` INTEGER, " +
                        "`total` REAL NOT NULL, " +
                        "`itemsJson` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`cashRefunded` REAL NOT NULL DEFAULT 0)"
                )
                db.execSQL(
                    "INSERT INTO `returns_new` " +
                        "(`id`, `invoiceId`, `customerId`, `total`, `itemsJson`, `createdAt`, `cashRefunded`) " +
                        "SELECT `id`, `invoiceId`, `customerId`, CAST(`total` AS REAL), " +
                        "`itemsJson`, `createdAt`, `cashRefunded` FROM `returns`"
                )
                db.execSQL("DROP TABLE IF EXISTS `returns`")
                db.execSQL("ALTER TABLE `returns_new` RENAME TO `returns`")
            }
        }

        /**
         * v9 → v10 (app v1.3): the buy-side USD peg — the exact mirror of
         * v7 → v8 on the purchase side. `products` and `product_variants`
         * each gain a nullable `usdBuyPrice` (REAL, no default): null = the
         * cost is priced manually in SYP exactly as before; a value = the
         * purchase price follows the dollar, resolved at read time from
         * this base × the current saved quote's BUY rate. Pure ADD
         * COLUMNs — no stored price is read, converted or rewritten.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN `usdBuyPrice` REAL")
                db.execSQL("ALTER TABLE product_variants ADD COLUMN `usdBuyPrice` REAL")
            }
        }

        /**
         * v10 → v11 (app v1.3): supplier settlements — the new
         * `supplier_payments` table (table #16), the mirror of `payments`
         * on the buying side. The CREATE TABLE mirrors exactly what Room
         * generates for [SupplierPaymentEntity] on a fresh v11 install —
         * same column order (entity field order), types and nullability;
         * the entity declares no @ColumnInfo defaults, so the SQL carries
         * no DEFAULT clauses. Pure table creation: no existing data moves,
         * and every pre-existing supplier simply has zero settlements, so
         * their ledger balances equal the old purchase-time figures.
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `supplier_payments` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`supplierId` INTEGER NOT NULL, " +
                        "`amount` REAL NOT NULL, " +
                        "`note` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_supplier_payments_supplierId` " +
                        "ON `supplier_payments` (`supplierId`)"
                )
            }
        }

        /**
         * v11 → v12 (AI assistant Wave 2): the audit log — the new
         * `ai_actions` table (table #17), one row per confirmed /
         * cancelled / failed assistant write action (spec §5). The
         * CREATE TABLE mirrors exactly what Room generates for
         * [AiActionEntity] on a fresh v12 install — same column order
         * (entity field order), types and nullability; the entity
         * declares no @ColumnInfo defaults, so the SQL carries no
         * DEFAULT clauses. Pure table creation: no existing data moves,
         * and every pre-existing shop simply starts with an empty log.
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ai_actions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`createdAtMs` INTEGER NOT NULL, " +
                        "`commandText` TEXT NOT NULL, " +
                        "`toolName` TEXT NOT NULL, " +
                        "`argsJson` TEXT NOT NULL, " +
                        "`resultSummary` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`reversibleJson` TEXT, " +
                        "`relatedId` INTEGER)"
                )
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "storepos.db"
            ).addMigrations(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12
            )
                .build().also { instance = it }
        }
    }
}
