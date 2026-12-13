package com.rherale.centimo.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.BackupMergeResult
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.domain.SyncEntityType
import com.rherale.centimo.domain.SyncTombstone
import kotlinx.serialization.json.Json

class ReceiptDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE receipts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                image_path TEXT NOT NULL,
                image_sha256 TEXT NOT NULL,
                merchant_name TEXT NOT NULL,
                store_branch TEXT NOT NULL,
                store_address TEXT NOT NULL,
                city TEXT NOT NULL,
                receipt_type TEXT NOT NULL,
                date_iso TEXT NOT NULL,
                time_str TEXT NOT NULL,
                payment_method TEXT NOT NULL,
                subtotal REAL,
                tax_total REAL,
                discount_total REAL NOT NULL,
                total REAL NOT NULL,
                currency TEXT NOT NULL,
                raw_ocr_text TEXT NOT NULL,
                analysis_engine TEXT NOT NULL,
                needs_review INTEGER NOT NULL,
                discrepancy_amount REAL NOT NULL,
                drive_photo_file_id TEXT,
                drive_photo_link TEXT,
                is_shared_household INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                sync_uid TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE receipt_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                receipt_id INTEGER NOT NULL REFERENCES receipts(id) ON DELETE CASCADE,
                raw_name TEXT NOT NULL,
                normalized_name TEXT NOT NULL,
                category TEXT NOT NULL,
                subcategory TEXT NOT NULL,
                quantity REAL NOT NULL,
                unit TEXT NOT NULL,
                unit_price REAL,
                discount REAL NOT NULL,
                total_price REAL NOT NULL,
                iva_percent REAL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE category_rules (
                normalized_pattern TEXT PRIMARY KEY,
                category TEXT NOT NULL,
                subcategory TEXT NOT NULL,
                display_name TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_receipts_sha256 ON receipts(image_sha256)")
        db.execSQL("CREATE INDEX idx_receipts_date ON receipts(date_iso DESC, time_str DESC)")
        db.execSQL("CREATE INDEX idx_receipts_sync_uid ON receipts(sync_uid)")
        db.execSQL("CREATE INDEX idx_items_receipt_id ON receipt_items(receipt_id)")
        createNutritionTables(db)
        createInsightsTables(db)
        createSyncTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching {
                db.execSQL("ALTER TABLE receipts ADD COLUMN is_shared_household INTEGER NOT NULL DEFAULT 0")
            }
            createNutritionTables(db)
        }
        if (oldVersion < 3) {
            createInsightsTables(db)
        }
        if (oldVersion < 4) {
            runCatching { db.execSQL("ALTER TABLE receipts ADD COLUMN sync_uid TEXT NOT NULL DEFAULT ''") }
            runCatching { db.execSQL("ALTER TABLE receipts ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0") }
            db.execSQL(
                """
                UPDATE receipts
                SET sync_uid = CASE
                    WHEN image_sha256 != '' THEN 'sha256:' || image_sha256
                    ELSE 'manual:' || id || ':' || created_at
                END
                WHERE sync_uid = ''
                """.trimIndent()
            )
            db.execSQL("UPDATE receipts SET updated_at = created_at WHERE updated_at = 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_receipts_sync_uid ON receipts(sync_uid)")
            runCatching { db.execSQL("ALTER TABLE shopping_list_items ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0") }
            db.execSQL("UPDATE shopping_list_items SET updated_at = created_at WHERE updated_at = 0")
            createSyncTables(db)
        }
        if (oldVersion < 5) {
            runCatching {
                db.execSQL("ALTER TABLE category_rules ADD COLUMN display_name TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    private fun createSyncTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_tombstones (
                entity_type TEXT NOT NULL,
                entity_key TEXT NOT NULL,
                deleted_at INTEGER NOT NULL,
                PRIMARY KEY (entity_type, entity_key)
            )
            """.trimIndent()
        )
    }

    private fun createInsightsTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS budgets (
                budget_key TEXT PRIMARY KEY,
                monthly_limit_eur REAL NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS shopping_list_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                category TEXT NOT NULL,
                reason TEXT NOT NULL,
                source TEXT NOT NULL,
                is_checked INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS store_locations_cache (
                location_key TEXT PRIMARY KEY,
                merchant_name TEXT NOT NULL,
                address_label TEXT NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createNutritionTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS product_nutrition_cache (
                match_key TEXT PRIMARY KEY,
                barcode TEXT,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_nutrition_barcode ON product_nutrition_cache(barcode)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS diet_insights_cache (
                period_key TEXT PRIMARY KEY,
                basket_hash TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    fun existsBySha256(sha256: String): Boolean {
        if (sha256.isBlank()) return false
        readableDatabase.rawQuery(
            "SELECT 1 FROM receipts WHERE image_sha256 = ? LIMIT 1",
            arrayOf(sha256)
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    fun insertReceipt(receipt: Receipt): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val receiptId = db.insertOrThrow("receipts", null, receipt.toContentValues())
            for (item in receipt.items) {
                db.insertOrThrow("receipt_items", null, item.toContentValues(receiptId))
            }
            db.setTransactionSuccessful()
            return receiptId
        } finally {
            db.endTransaction()
        }
    }

    fun updateReceipt(receipt: Receipt) {
        require(receipt.id > 0L) { "Receipt id must be > 0 to update" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "receipts",
                receipt.toContentValues(),
                "id = ?",
                arrayOf(receipt.id.toString())
            )
            db.delete("receipt_items", "receipt_id = ?", arrayOf(receipt.id.toString()))
            for (item in receipt.items) {
                db.insertOrThrow("receipt_items", null, item.toContentValues(receipt.id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateDrivePhotoInfo(receiptId: Long, fileId: String, webViewLink: String?) {
        val values = ContentValues().apply {
            put("drive_photo_file_id", fileId)
            put("drive_photo_link", webViewLink)
        }
        writableDatabase.update("receipts", values, "id = ?", arrayOf(receiptId.toString()))
    }

    fun clearAllDrivePhotoInfo() {
        val values = ContentValues().apply {
            putNull("drive_photo_file_id")
            putNull("drive_photo_link")
        }
        writableDatabase.update("receipts", values, null, null)
    }

    fun deleteReceipt(receiptId: Long) {
        writableDatabase.delete("receipts", "id = ?", arrayOf(receiptId.toString()))
    }

    fun getAllReceipts(): List<Receipt> {
        val db = readableDatabase
        val itemsByReceipt = mutableMapOf<Long, MutableList<ReceiptItem>>()
        db.rawQuery("SELECT * FROM receipt_items ORDER BY id ASC", null).use { c ->
            while (c.moveToNext()) {
                val rId = c.getLong(c.getColumnIndexOrThrow("receipt_id"))
                val item = ReceiptItem(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    receiptId = rId,
                    rawName = c.getString(c.getColumnIndexOrThrow("raw_name")),
                    normalizedName = c.getString(c.getColumnIndexOrThrow("normalized_name")),
                    category = ExpenseCategory.fromKeyOrName(c.getString(c.getColumnIndexOrThrow("category"))),
                    subcategory = c.getString(c.getColumnIndexOrThrow("subcategory")),
                    quantity = c.getDouble(c.getColumnIndexOrThrow("quantity")),
                    unit = c.getString(c.getColumnIndexOrThrow("unit")),
                    unitPrice = c.getDoubleOrNull("unit_price"),
                    discount = c.getDouble(c.getColumnIndexOrThrow("discount")),
                    totalPrice = c.getDouble(c.getColumnIndexOrThrow("total_price")),
                    ivaPercent = c.getDoubleOrNull("iva_percent")
                )
                itemsByReceipt.getOrPut(rId) { mutableListOf() }.add(item)
            }
        }

        val receipts = mutableListOf<Receipt>()
        db.rawQuery(
            "SELECT * FROM receipts ORDER BY date_iso DESC, time_str DESC, created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(c.getColumnIndexOrThrow("id"))
                val typeStr = c.getString(c.getColumnIndexOrThrow("receipt_type"))
                val type = ReceiptType.entries.firstOrNull { it.name == typeStr } ?: ReceiptType.SUPERMERCADO
                receipts.add(
                    Receipt(
                        id = id,
                        imagePath = c.getString(c.getColumnIndexOrThrow("image_path")),
                        imageSha256 = c.getString(c.getColumnIndexOrThrow("image_sha256")),
                        merchantName = c.getString(c.getColumnIndexOrThrow("merchant_name")),
                        storeBranch = c.getString(c.getColumnIndexOrThrow("store_branch")),
                        storeAddress = c.getString(c.getColumnIndexOrThrow("store_address")),
                        city = c.getString(c.getColumnIndexOrThrow("city")),
                        receiptType = type,
                        dateIso = c.getString(c.getColumnIndexOrThrow("date_iso")),
                        timeStr = c.getString(c.getColumnIndexOrThrow("time_str")),
                        paymentMethod = c.getString(c.getColumnIndexOrThrow("payment_method")),
                        subtotal = c.getDoubleOrNull("subtotal"),
                        taxTotal = c.getDoubleOrNull("tax_total"),
                        discountTotal = c.getDouble(c.getColumnIndexOrThrow("discount_total")),
                        total = c.getDouble(c.getColumnIndexOrThrow("total")),
                        currency = c.getString(c.getColumnIndexOrThrow("currency")),
                        rawOcrText = c.getString(c.getColumnIndexOrThrow("raw_ocr_text")),
                        analysisEngine = c.getString(c.getColumnIndexOrThrow("analysis_engine")),
                        needsReview = c.getInt(c.getColumnIndexOrThrow("needs_review")) == 1,
                        discrepancyAmount = c.getDouble(c.getColumnIndexOrThrow("discrepancy_amount")),
                        drivePhotoFileId = c.getStringOrNull("drive_photo_file_id"),
                        drivePhotoLink = c.getStringOrNull("drive_photo_link"),
                        isSharedHousehold = c.getInt(c.getColumnIndexOrThrow("is_shared_household")) == 1,
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                        syncUid = c.getStringOrNull("sync_uid").orEmpty().ifBlank {
                            val sha = c.getString(c.getColumnIndexOrThrow("image_sha256"))
                            val ca = c.getLong(c.getColumnIndexOrThrow("created_at"))
                            if (sha.isNotBlank()) "sha256:$sha" else "manual:$id:$ca"
                        },
                        updatedAt = c.getDoubleOrNull("updated_at")?.toLong()?.takeIf { it > 0L }
                            ?: c.getLong(c.getColumnIndexOrThrow("created_at")),
                        items = itemsByReceipt[id] ?: emptyList()
                    )
                )
            }
        }
        return receipts
    }

    fun upsertCategoryRule(rule: CategoryRule) {
        val values = ContentValues().apply {
            put("normalized_pattern", rule.normalizedPattern.trim().uppercase())
            put("category", rule.category.name)
            put("subcategory", rule.subcategory)
            put("display_name", rule.displayName.trim())
            put("updated_at", rule.updatedAt)
        }
        writableDatabase.insertWithOnConflict(
            "category_rules",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteCategoryRule(pattern: String) {
        val p = pattern.trim().uppercase()
        if (p.isEmpty()) return
        writableDatabase.delete("category_rules", "normalized_pattern = ?", arrayOf(p))
    }

    fun getAllCategoryRules(): List<CategoryRule> {
        val rules = mutableListOf<CategoryRule>()
        readableDatabase.rawQuery("SELECT * FROM category_rules ORDER BY updated_at DESC", null).use { c ->
            val displayIdx = c.getColumnIndex("display_name")
            while (c.moveToNext()) {
                rules.add(
                    CategoryRule(
                        normalizedPattern = c.getString(c.getColumnIndexOrThrow("normalized_pattern")),
                        category = ExpenseCategory.fromKeyOrName(c.getString(c.getColumnIndexOrThrow("category"))),
                        subcategory = c.getString(c.getColumnIndexOrThrow("subcategory")),
                        displayName = if (displayIdx >= 0 && !c.isNull(displayIdx)) c.getString(displayIdx) else "",
                        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return rules
    }

    fun updateCategoryForMatchingItems(
        pattern: String,
        category: ExpenseCategory,
        subcategory: String,
        displayName: String = ""
    ): Int {
        val p = pattern.trim().uppercase()
        if (p.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("category", category.name)
            put("subcategory", subcategory)
            if (displayName.isNotBlank()) {
                put("normalized_name", displayName.trim())
            }
        }
        val useContains = p.length >= 4
        val whereClause = if (useContains) {
            "UPPER(normalized_name) = ? OR UPPER(raw_name) = ? OR UPPER(normalized_name) LIKE ? OR UPPER(raw_name) LIKE ?"
        } else {
            "UPPER(normalized_name) = ? OR UPPER(raw_name) = ?"
        }
        val likeArg = "%$p%"
        val whereArgs = if (useContains) arrayOf(p, p, likeArg, likeArg) else arrayOf(p, p)
        val updatedCount = writableDatabase.update("receipt_items", values, whereClause, whereArgs)
        if (updatedCount > 0) {
            val touchArgs = if (useContains) {
                arrayOf<Any>(now, p, p, likeArg, likeArg)
            } else {
                arrayOf<Any>(now, p, p)
            }
            writableDatabase.execSQL(
                """
                UPDATE receipts
                SET updated_at = ?
                WHERE id IN (
                    SELECT DISTINCT receipt_id FROM receipt_items
                    WHERE $whereClause
                )
                """.trimIndent(),
                touchArgs
            )
        }
        return updatedCount
    }

    fun getAllNutritionCache(): Map<String, ProductNutrition> {
        val out = linkedMapOf<String, ProductNutrition>()
        readableDatabase.rawQuery("SELECT payload_json FROM product_nutrition_cache", null).use { c ->
            while (c.moveToNext()) {
                val raw = c.getString(0)
                runCatching { json.decodeFromString<ProductNutrition>(raw) }
                    .getOrNull()
                    ?.let { out[it.matchKey] = it }
            }
        }
        return out
    }

    fun upsertNutrition(nutrition: ProductNutrition) {
        val payload = json.encodeToString(ProductNutrition.serializer(), nutrition)
        val values = ContentValues().apply {
            put("match_key", nutrition.matchKey)
            if (nutrition.barcode != null) put("barcode", nutrition.barcode) else putNull("barcode")
            put("payload_json", payload)
            put("updated_at", nutrition.updatedAt)
        }
        writableDatabase.insertWithOnConflict(
            "product_nutrition_cache",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun clearNutritionCache() {
        writableDatabase.delete("product_nutrition_cache", null, null)
        writableDatabase.delete("diet_insights_cache", null, null)
    }

    fun getDietInsight(periodKey: String, expectedBasketHash: String): AiDietCoachingReport? {
        readableDatabase.rawQuery(
            "SELECT basket_hash, payload_json FROM diet_insights_cache WHERE period_key = ? LIMIT 1",
            arrayOf(periodKey)
        ).use { c ->
            if (!c.moveToFirst()) return null
            val savedHash = c.getString(0)
            if (savedHash != expectedBasketHash) return null
            val raw = c.getString(1)
            return runCatching { json.decodeFromString<AiDietCoachingReport>(raw) }.getOrNull()
        }
    }

    fun upsertDietInsight(periodKey: String, basketHash: String, report: AiDietCoachingReport) {
        val payload = json.encodeToString(AiDietCoachingReport.serializer(), report)
        val values = ContentValues().apply {
            put("period_key", periodKey)
            put("basket_hash", basketHash)
            put("payload_json", payload)
            put("created_at", report.generatedAt)
        }
        writableDatabase.insertWithOnConflict(
            "diet_insights_cache",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // --- Budgets ---

    fun getAllBudgets(): List<BudgetEntry> {
        val list = mutableListOf<BudgetEntry>()
        readableDatabase.rawQuery("SELECT budget_key, monthly_limit_eur, updated_at FROM budgets", null).use { c ->
            while (c.moveToNext()) {
                list += BudgetEntry(
                    budgetKey = c.getString(0),
                    monthlyLimitEur = c.getDouble(1),
                    updatedAt = c.getLong(2)
                )
            }
        }
        return list
    }

    fun upsertBudget(key: String, monthlyLimitEur: Double) {
        val values = ContentValues().apply {
            put("budget_key", key)
            put("monthly_limit_eur", monthlyLimitEur)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("budgets", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteBudget(key: String) {
        writableDatabase.delete("budgets", "budget_key = ?", arrayOf(key))
    }

    // --- Shopping List ---

    fun getAllShoppingListItems(): List<ShoppingListItem> {
        val list = mutableListOf<ShoppingListItem>()
        readableDatabase.rawQuery(
            "SELECT id, name, category, reason, source, is_checked, created_at, updated_at FROM shopping_list_items ORDER BY is_checked ASC, created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val src = runCatching { ShoppingItemSource.valueOf(c.getString(4)) }.getOrDefault(ShoppingItemSource.MANUAL)
                val created = c.getLong(6)
                val updated = c.getLong(7).takeIf { it > 0L } ?: created
                list += ShoppingListItem(
                    id = c.getLong(0),
                    name = c.getString(1),
                    category = ExpenseCategory.fromKeyOrName(c.getString(2)),
                    reason = c.getString(3),
                    source = src,
                    isChecked = c.getInt(5) == 1,
                    createdAt = created,
                    updatedAt = updated
                )
            }
        }
        return list
    }

    fun insertShoppingItem(item: ShoppingListItem): Long {
        val values = ContentValues().apply {
            put("name", item.name.trim())
            put("category", item.category.name)
            put("reason", item.reason)
            put("source", item.source.name)
            put("is_checked", if (item.isChecked) 1 else 0)
            put("created_at", item.createdAt)
            put("updated_at", item.updatedAt)
        }
        return writableDatabase.insertOrThrow("shopping_list_items", null, values)
    }

    fun toggleShoppingItem(id: Long, checked: Boolean) {
        val values = ContentValues().apply {
            put("is_checked", if (checked) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("shopping_list_items", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteShoppingItem(id: Long) {
        writableDatabase.delete("shopping_list_items", "id = ?", arrayOf(id.toString()))
    }

    fun clearCheckedShoppingItems() {
        writableDatabase.delete("shopping_list_items", "is_checked = 1", null)
    }

    // --- Store Geocoding Cache ---

    fun getAllStoreLocations(): Map<String, GeocodedStoreLocation> {
        val map = linkedMapOf<String, GeocodedStoreLocation>()
        readableDatabase.rawQuery(
            "SELECT location_key, merchant_name, address_label, latitude, longitude, updated_at FROM store_locations_cache",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                map[key] = GeocodedStoreLocation(
                    locationKey = key,
                    merchantName = c.getString(1),
                    addressLabel = c.getString(2),
                    latitude = c.getDouble(3),
                    longitude = c.getDouble(4),
                    updatedAt = c.getLong(5)
                )
            }
        }
        return map
    }

    fun upsertStoreLocation(loc: GeocodedStoreLocation) {
        val values = ContentValues().apply {
            put("location_key", loc.locationKey)
            put("merchant_name", loc.merchantName)
            put("address_label", loc.addressLabel)
            put("latitude", loc.latitude)
            put("longitude", loc.longitude)
            put("updated_at", loc.updatedAt)
        }
        writableDatabase.insertWithOnConflict("store_locations_cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // --- Cloud Sync Helpers & Tombstones ---

    fun updateReceiptImagePath(receiptId: Long, imagePath: String) {
        val values = ContentValues().apply { put("image_path", imagePath) }
        writableDatabase.update("receipts", values, "id = ?", arrayOf(receiptId.toString()))
    }

    fun clearLocalImagePaths(receiptIds: List<Long>) {
        if (receiptIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply { put("image_path", "") }
            receiptIds.forEach { id ->
                db.update("receipts", values, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getAllTombstones(): List<SyncTombstone> {
        val list = mutableListOf<SyncTombstone>()
        readableDatabase.rawQuery(
            "SELECT entity_type, entity_key, deleted_at FROM sync_tombstones",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val type = runCatching { SyncEntityType.valueOf(c.getString(0)) }.getOrNull() ?: continue
                list += SyncTombstone(
                    entityType = type,
                    entityKey = c.getString(1),
                    deletedAt = c.getLong(2)
                )
            }
        }
        return list
    }

    fun upsertTombstone(entityType: SyncEntityType, entityKey: String, deletedAt: Long = System.currentTimeMillis()) {
        if (entityKey.isBlank()) return
        val values = ContentValues().apply {
            put("entity_type", entityType.name)
            put("entity_key", entityKey)
            put("deleted_at", deletedAt)
        }
        writableDatabase.insertWithOnConflict("sync_tombstones", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteTombstone(entityType: SyncEntityType, entityKey: String) {
        writableDatabase.delete(
            "sync_tombstones",
            "entity_type = ? AND entity_key = ?",
            arrayOf(entityType.name, entityKey)
        )
    }

    fun applyMergedState(result: BackupMergeResult) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val keepIds = result.receipts.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
            readableDatabase.rawQuery("SELECT id FROM receipts", null).use { c ->
                val toDelete = mutableListOf<Long>()
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    if (id !in keepIds) toDelete += id
                }
                toDelete.forEach { id ->
                    db.delete("receipts", "id = ?", arrayOf(id.toString()))
                }
            }

            result.receipts.forEach { r ->
                val normalized = r.copy(syncUid = r.resolvedSyncUid)
                if (normalized.id > 0L) {
                    val updated = db.update("receipts", normalized.toContentValues(), "id = ?", arrayOf(normalized.id.toString()))
                    if (updated > 0) {
                        db.delete("receipt_items", "receipt_id = ?", arrayOf(normalized.id.toString()))
                        normalized.items.forEach { item ->
                            db.insertOrThrow("receipt_items", null, item.toContentValues(normalized.id))
                        }
                    } else {
                        val newId = db.insertOrThrow("receipts", null, normalized.toContentValues())
                        normalized.items.forEach { item ->
                            db.insertOrThrow("receipt_items", null, item.toContentValues(newId))
                        }
                    }
                } else {
                    val newId = db.insertOrThrow("receipts", null, normalized.toContentValues())
                    normalized.items.forEach { item ->
                        db.insertOrThrow("receipt_items", null, item.toContentValues(newId))
                    }
                }
            }

            db.delete("category_rules", null, null)
            result.categoryRules.forEach { rule ->
                val values = ContentValues().apply {
                    put("normalized_pattern", rule.normalizedPattern.trim().uppercase())
                    put("category", rule.category.name)
                    put("subcategory", rule.subcategory)
                    put("display_name", rule.displayName.trim())
                    put("updated_at", rule.updatedAt)
                }
                db.insertWithOnConflict("category_rules", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.delete("budgets", null, null)
            result.budgets.forEach { b ->
                val values = ContentValues().apply {
                    put("budget_key", b.budgetKey)
                    put("monthly_limit_eur", b.monthlyLimitEur)
                    put("updated_at", b.updatedAt)
                }
                db.insertWithOnConflict("budgets", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.delete("shopping_list_items", null, null)
            result.shoppingList.forEach { item ->
                val values = ContentValues().apply {
                    put("name", item.name.trim())
                    put("category", item.category.name)
                    put("reason", item.reason)
                    put("source", item.source.name)
                    put("is_checked", if (item.isChecked) 1 else 0)
                    put("created_at", item.createdAt)
                    put("updated_at", item.updatedAt)
                }
                db.insertOrThrow("shopping_list_items", null, values)
            }

            result.nutritionCache.values.forEach { nutrition ->
                val payload = json.encodeToString(ProductNutrition.serializer(), nutrition)
                val values = ContentValues().apply {
                    put("match_key", nutrition.matchKey)
                    if (nutrition.barcode != null) put("barcode", nutrition.barcode) else putNull("barcode")
                    put("payload_json", payload)
                    put("updated_at", nutrition.updatedAt)
                }
                db.insertWithOnConflict("product_nutrition_cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            result.storeLocations.values.forEach { loc ->
                val values = ContentValues().apply {
                    put("location_key", loc.locationKey)
                    put("merchant_name", loc.merchantName)
                    put("address_label", loc.addressLabel)
                    put("latitude", loc.latitude)
                    put("longitude", loc.longitude)
                    put("updated_at", loc.updatedAt)
                }
                db.insertWithOnConflict("store_locations_cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.delete("sync_tombstones", null, null)
            result.tombstones.forEach { t ->
                val values = ContentValues().apply {
                    put("entity_type", t.entityType.name)
                    put("entity_key", t.entityKey)
                    put("deleted_at", t.deletedAt)
                }
                db.insertWithOnConflict("sync_tombstones", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Receipt.toContentValues(): ContentValues = ContentValues().apply {
        put("image_path", imagePath)
        put("image_sha256", imageSha256)
        put("merchant_name", merchantName)
        put("store_branch", storeBranch)
        put("store_address", storeAddress)
        put("city", city)
        put("receipt_type", receiptType.name)
        put("date_iso", dateIso)
        put("time_str", timeStr)
        put("payment_method", paymentMethod)
        if (subtotal != null) put("subtotal", subtotal) else putNull("subtotal")
        if (taxTotal != null) put("tax_total", taxTotal) else putNull("tax_total")
        put("discount_total", discountTotal)
        put("total", total)
        put("currency", currency)
        put("raw_ocr_text", rawOcrText)
        put("analysis_engine", analysisEngine)
        put("needs_review", if (needsReview) 1 else 0)
        put("discrepancy_amount", discrepancyAmount)
        if (drivePhotoFileId != null) put("drive_photo_file_id", drivePhotoFileId) else putNull("drive_photo_file_id")
        if (drivePhotoLink != null) put("drive_photo_link", drivePhotoLink) else putNull("drive_photo_link")
        put("is_shared_household", if (isSharedHousehold) 1 else 0)
        put("created_at", createdAt)
        put("sync_uid", resolvedSyncUid)
        put("updated_at", updatedAt)
    }

    private fun ReceiptItem.toContentValues(receiptId: Long): ContentValues = ContentValues().apply {
        put("receipt_id", receiptId)
        put("raw_name", rawName)
        put("normalized_name", normalizedName)
        put("category", category.name)
        put("subcategory", subcategory)
        put("quantity", quantity)
        put("unit", unit)
        if (unitPrice != null) put("unit_price", unitPrice) else putNull("unit_price")
        put("discount", discount)
        put("total_price", totalPrice)
        if (ivaPercent != null) put("iva_percent", ivaPercent) else putNull("iva_percent")
    }

    private fun android.database.Cursor.getDoubleOrNull(column: String): Double? {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) null else getDouble(idx)
    }

    private fun android.database.Cursor.getStringOrNull(column: String): String? {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) null else getString(idx)
    }

    companion object {
        private const val DB_NAME = "centimo.db"
        private const val DB_VERSION = 5

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
