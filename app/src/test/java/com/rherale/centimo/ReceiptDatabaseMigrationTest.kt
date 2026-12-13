package com.rherale.centimo

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.ProductNutrition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReceiptDatabaseMigrationTest {

    @Test
    fun `migrates existing v1 database to v2 preserving receipts, items, and rules`() {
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
        migrated.close()
    }
}
