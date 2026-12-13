package com.rherale.centimo

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.domain.SyncEntityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReceiptDatabaseMigrationTest {

    @Test
    fun `migrates existing v1 database to v3 preserving receipts, items, and v2-v3 tables`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val dbFile = ctx.getDatabasePath("centimo.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v1 ->
            v1.execSQL(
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
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v1.execSQL(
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
            v1.execSQL(
                """
                CREATE TABLE category_rules (
                    normalized_pattern TEXT PRIMARY KEY,
                    category TEXT NOT NULL,
                    subcategory TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v1.execSQL(
                """
                INSERT INTO receipts (
                    id, image_path, image_sha256, merchant_name, store_branch, store_address, city,
                    receipt_type, date_iso, time_str, payment_method, subtotal, tax_total, discount_total,
                    total, currency, raw_ocr_text, analysis_engine, needs_review, discrepancy_amount,
                    drive_photo_file_id, drive_photo_link, created_at
                ) VALUES (
                    1, '', 'sha_v1', 'Consum', '447 - V.Serpis', 'C/ Serpis', 'Valencia',
                    'SUPERMERCADO', '2026-12-12', '15:16', 'Tarjeta', NULL, NULL, 0.0,
                    3.33, 'EUR', 'raw', 'gemma-4-e4b', 0, 0.0,
                    'drv1', NULL, 1000
                )
                """.trimIndent()
            )
            v1.execSQL(
                """
                INSERT INTO receipt_items (
                    receipt_id, raw_name, normalized_name, category, subcategory, quantity, unit,
                    unit_price, discount, total_price, iva_percent
                ) VALUES (
                    1, 'PIÑA NAT.', 'Piña natural', 'FRUTAS_VERDURAS', 'Frescos', 1.0, 'ud',
                    3.33, 0.0, 3.33, 4.0
                )
                """.trimIndent()
            )
            v1.version = 1
        }

        val migrated = ReceiptDatabase(ctx)
        val loadedReceipts = migrated.getAllReceipts()
        assertEquals(1, loadedReceipts.size)
        assertEquals("Consum", loadedReceipts.first().merchantName)
        assertFalse(loadedReceipts.first().isSharedHousehold)
        assertEquals(1, loadedReceipts.first().items.size)

        migrated.upsertNutrition(
            ProductNutrition(
                matchKey = "CONSUM|PIÑA NATURAL",
                matchedProductName = "Piña natural",
                healthScore = 96,
                novaGroup = 1,
                nutriScoreGrade = "A",
                foodGroup = DietaryFoodGroup.FRUTAS,
                source = NutritionSource.OFFLINE_FRESH
            )
        )
        val cache = migrated.getAllNutritionCache()
        assertEquals(96, cache["CONSUM|PIÑA NATURAL"]?.healthScore)

        val coach = AiDietCoachingReport(
            headline = "Cesta equilibrada",
            strengths = listOf("Fruta fresca"),
            watchouts = emptyList(),
            nutrientFocus = listOf("Omega-3"),
            nextShoppingSuggestions = listOf("Sardinas")
        )
        migrated.upsertDietInsight("30d|true", "hash123", coach)
        val loadedCoach = migrated.getDietInsight("30d|true", "hash123")
        assertNotNull(loadedCoach)
        assertEquals("Cesta equilibrada", loadedCoach!!.headline)

        migrated.upsertBudget(BudgetKeys.GLOBAL, 450.0)
        migrated.upsertBudget("TYPE:RESTAURANTE_BAR", 120.0)
        assertEquals(2, migrated.getAllBudgets().size)
        migrated.deleteBudget("TYPE:RESTAURANTE_BAR")
        assertEquals(1, migrated.getAllBudgets().size)

        val shoppingId = migrated.insertShoppingItem(
            ShoppingListItem(
                name = "Leche entera",
                category = ExpenseCategory.LACTEOS_HUEVOS,
                reason = "Cada 7 días",
                source = ShoppingItemSource.RESTOCK
            )
        )
        migrated.toggleShoppingItem(shoppingId, true)
        assertTrue(migrated.getAllShoppingListItems().single().isChecked)
        migrated.clearCheckedShoppingItems()
        assertTrue(migrated.getAllShoppingListItems().isEmpty())

        migrated.upsertStoreLocation(
            GeocodedStoreLocation(
                locationKey = "CONSUM|447",
                merchantName = "Consum",
                addressLabel = "C/ Serpis, Valencia",
                latitude = 39.475,
                longitude = -0.345
            )
        )
        assertEquals(39.475, migrated.getAllStoreLocations()["CONSUM|447"]!!.latitude, 0.0001)
        migrated.close()
    }

    @Test
    fun `migrates existing v2 database to v3 preserving nutrition cache and adding v3 tables`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val dbFile = ctx.getDatabasePath("centimo.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v2 ->
            v2.execSQL(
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
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v2.execSQL(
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
            v2.execSQL(
                """
                CREATE TABLE category_rules (
                    normalized_pattern TEXT PRIMARY KEY,
                    category TEXT NOT NULL,
                    subcategory TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v2.execSQL(
                """
                CREATE TABLE product_nutrition_cache (
                    match_key TEXT PRIMARY KEY,
                    barcode TEXT,
                    payload_json TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v2.execSQL(
                """
                CREATE TABLE diet_insights_cache (
                    period_key TEXT PRIMARY KEY,
                    basket_hash TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v2.execSQL(
                """
                INSERT INTO receipts (
                    id, image_path, image_sha256, merchant_name, store_branch, store_address, city,
                    receipt_type, date_iso, time_str, payment_method, subtotal, tax_total, discount_total,
                    total, currency, raw_ocr_text, analysis_engine, needs_review, discrepancy_amount,
                    drive_photo_file_id, drive_photo_link, is_shared_household, created_at
                ) VALUES (
                    7, '', 'sha_v2', 'Mercadona', 'C/ Blasco Ibanez', 'Av. Blasco Ibanez 40', 'Valencia',
                    'SUPERMERCADO', '2026-10-01', '12:00', 'Tarjeta', NULL, NULL, 0.0,
                    12.50, 'EUR', 'raw', 'gemma-4-e4b', 0, 0.0,
                    NULL, NULL, 1, 2000
                )
                """.trimIndent()
            )
            v2.version = 2
        }

        val migrated = ReceiptDatabase(ctx)
        val receipts = migrated.getAllReceipts()
        assertEquals(1, receipts.size)
        assertTrue(receipts.single().isSharedHousehold)
        assertEquals("sha256:sha_v2", receipts.single().resolvedSyncUid)
        assertEquals(2000L, receipts.single().updatedAt)
        migrated.upsertBudget(BudgetKeys.GLOBAL, 500.0)
        assertEquals(500.0, migrated.getAllBudgets().single().monthlyLimitEur, 0.01)
        migrated.close()
    }

    @Test
    fun `migrates existing v3 database to v4 adding sync_uid, updated_at, and sync_tombstones`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val dbFile = ctx.getDatabasePath("centimo.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v3 ->
            v3.execSQL(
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
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            v3.execSQL(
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
            v3.execSQL("CREATE TABLE category_rules (normalized_pattern TEXT PRIMARY KEY, category TEXT NOT NULL, subcategory TEXT NOT NULL, updated_at INTEGER NOT NULL)")
            v3.execSQL("CREATE TABLE product_nutrition_cache (match_key TEXT PRIMARY KEY, barcode TEXT, payload_json TEXT NOT NULL, updated_at INTEGER NOT NULL)")
            v3.execSQL("CREATE TABLE diet_insights_cache (period_key TEXT PRIMARY KEY, basket_hash TEXT NOT NULL, payload_json TEXT NOT NULL, created_at INTEGER NOT NULL)")
            v3.execSQL("CREATE TABLE budgets (budget_key TEXT PRIMARY KEY, monthly_limit_eur REAL NOT NULL, updated_at INTEGER NOT NULL)")
            v3.execSQL("CREATE TABLE shopping_list_items (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, category TEXT NOT NULL, reason TEXT NOT NULL, source TEXT NOT NULL, is_checked INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)")
            v3.execSQL("CREATE TABLE store_locations_cache (location_key TEXT PRIMARY KEY, merchant_name TEXT NOT NULL, address_label TEXT NOT NULL, latitude REAL NOT NULL, longitude REAL NOT NULL, updated_at INTEGER NOT NULL)")

            v3.execSQL(
                """
                INSERT INTO receipts (
                    id, image_path, image_sha256, merchant_name, store_branch, store_address, city,
                    receipt_type, date_iso, time_str, payment_method, subtotal, tax_total, discount_total,
                    total, currency, raw_ocr_text, analysis_engine, needs_review, discrepancy_amount,
                    drive_photo_file_id, drive_photo_link, is_shared_household, created_at
                ) VALUES (
                    11, '/tmp/f.jpg', 'sha_v3', 'Lidl', 'Av. Puerto', 'Av. Puerto 189', 'Valencia',
                    'SUPERMERCADO', '2026-10-12', '10:00', 'Tarjeta', NULL, NULL, 0.0,
                    22.50, 'EUR', 'raw', 'gemma-4-e4b', 0, 0.0,
                    'drv_11', 'https://drive.google.com/11', 0, 3500
                )
                """.trimIndent()
            )
            v3.execSQL("INSERT INTO shopping_list_items (id, name, category, reason, source, is_checked, created_at) VALUES (5, 'Huevos camperos', 'LACTEOS_HUEVOS', 'Reposición', 'RESTOCK', 0, 3600)")
            v3.version = 3
        }

        val migrated = ReceiptDatabase(ctx)
        val r = migrated.getAllReceipts().single()
        assertEquals("sha256:sha_v3", r.syncUid)
        assertEquals(3500L, r.updatedAt)

        val sItem = migrated.getAllShoppingListItems().single()
        assertEquals(3600L, sItem.updatedAt)

        migrated.upsertTombstone(SyncEntityType.RECEIPT, "sha256:old", 9000L)
        assertEquals(1, migrated.getAllTombstones().size)
        migrated.clearLocalImagePaths(listOf(r.id))
        assertEquals("", migrated.getAllReceipts().single().imagePath)
        migrated.close()
    }
}
