package com.rherale.centimo

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.rherale.centimo.ai.DeviceAiBenchmark
import com.rherale.centimo.ai.DeviceHardwareProfile
import com.rherale.centimo.ai.ReceiptJsonParser
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PersonalDictionaryAndBenchmarkTest {

    @Test
    fun `spanish charcuteria and pork cuts categorize as carniceria and fix unitPrice`() {
        val raw = """
            MERCADONA S.A.
            C/ COLON 42 VALENCIA
            13/12/2026 12:15
            DESCRIPCIÓN IMP.(€)
            1 PLUMA 3,95 4,40
            1 CALLOS PRECOCINADOS 3,95
            1 FUET ESPETEC EXTRA 2,50
            1 SOBRASADA IBERICA 2,90
            1 BUTIFARRA FRESCA 3,80
            TOTAL (€) 17,55
        """.trimIndent()

        val parsed = SpanishDeterministicParser.parse(raw)
        assertEquals(5, parsed.items.size)

        val pluma = parsed.items[0]
        assertEquals("Pluma ibérica de cerdo", pluma.normalizedName)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, pluma.category)
        // unitPrice debe corregirse a 4,40 (y NO arrastrar 3,95 de otra columna)
        assertEquals(4.40, pluma.unitPrice ?: 0.0, 0.001)

        val callos = parsed.items[1]
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, callos.category)

        val fuet = parsed.items[2]
        assertEquals("Fuet espetec extra", fuet.normalizedName)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, fuet.category)

        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, parsed.items[3].category)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, parsed.items[4].category)
    }

    @Test
    fun `personal dictionary rule overrides both displayName and category in parser and json`() {
        val rules = listOf(
            CategoryRule(
                normalizedPattern = "PLUMA",
                category = ExpenseCategory.CARNICERIA_PESCADERIA,
                subcategory = "Carne ibérica",
                displayName = "Pluma ibérica de bellota"
            )
        )

        val det = SpanishDeterministicParser.buildItem(
            rawName = "PLUMA",
            quantity = 1.0,
            unit = "ud",
            unitPrice = 3.95,
            discount = 0.0,
            totalPrice = 4.40,
            categoryRules = rules
        )
        assertEquals("Pluma ibérica de bellota", det.normalizedName)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, det.category)
        assertEquals(4.40, det.unitPrice ?: 0.0, 0.001)

        val json = """
            {
              "merchantName": "Consum",
              "total": 4.40,
              "items": [
                {"rawName": "1 PLUMA", "normalizedName": "Pluma", "category": "BAZAR_ROPA_OTROS", "quantity": 1, "unit": "ud", "unitPrice": 3.95, "totalPrice": 4.40}
              ]
            }
        """.trimIndent()
        val fromJson = ReceiptJsonParser.parse(json, "", "", "", "test", rules)
        assertEquals(1, fromJson.items.size)
        assertEquals("Pluma ibérica de bellota", fromJson.items.first().normalizedName)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, fromJson.items.first().category)
        assertEquals(4.40, fromJson.items.first().unitPrice ?: 0.0, 0.001)
    }

    @Test
    fun `database v5 stores personal rule displayName and updates matching receipts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("centimo.db")

        // Crear esquema v4 previo y probar migración a v5 sin pérdida de datos
        val dbFile = context.getDatabasePath("centimo.db")
        dbFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { rawDb ->
            rawDb.version = 4
            rawDb.execSQL(
                """
                CREATE TABLE receipts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT, image_path TEXT NOT NULL, image_sha256 TEXT NOT NULL,
                    merchant_name TEXT NOT NULL, store_branch TEXT NOT NULL, store_address TEXT NOT NULL,
                    city TEXT NOT NULL, receipt_type TEXT NOT NULL, date_iso TEXT NOT NULL, time_str TEXT NOT NULL,
                    payment_method TEXT NOT NULL, subtotal REAL, tax_total REAL, discount_total REAL NOT NULL,
                    total REAL NOT NULL, currency TEXT NOT NULL, raw_ocr_text TEXT NOT NULL,
                    analysis_engine TEXT NOT NULL, needs_review INTEGER NOT NULL, discrepancy_amount REAL NOT NULL,
                    drive_photo_file_id TEXT, drive_photo_link TEXT, is_shared_household INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL, sync_uid TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                CREATE TABLE receipt_items (
                    id INTEGER PRIMARY KEY AUTOINCREMENT, receipt_id INTEGER NOT NULL,
                    raw_name TEXT NOT NULL, normalized_name TEXT NOT NULL, category TEXT NOT NULL,
                    subcategory TEXT NOT NULL, quantity REAL NOT NULL, unit TEXT NOT NULL,
                    unit_price REAL, discount REAL NOT NULL, total_price REAL NOT NULL, iva_percent REAL
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                CREATE TABLE category_rules (
                    normalized_pattern TEXT PRIMARY KEY, category TEXT NOT NULL,
                    subcategory TEXT NOT NULL, updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawDb.execSQL("INSERT INTO category_rules VALUES ('FUET', 'CARNICERIA_PESCADERIA', 'Embutido', 1000)")
        }

        val db = ReceiptDatabase(context)
        try {
            val migratedRules = db.getAllCategoryRules()
            assertEquals(1, migratedRules.size)
            assertEquals("FUET", migratedRules.first().normalizedPattern)
            assertEquals("", migratedRules.first().displayName)

            db.insertReceipt(
                Receipt(
                    merchantName = "Consum",
                    total = 4.40,
                    items = listOf(
                        ReceiptItem(
                            rawName = "1 PLUMA",
                            normalizedName = "Pluma",
                            category = ExpenseCategory.BAZAR_ROPA_OTROS,
                            totalPrice = 4.40
                        )
                    )
                )
            )

            db.upsertCategoryRule(
                CategoryRule(
                    normalizedPattern = "PLUMA",
                    category = ExpenseCategory.CARNICERIA_PESCADERIA,
                    subcategory = "Carne y pescado",
                    displayName = "Pluma ibérica"
                )
            )
            val updated = db.updateCategoryForMatchingItems(
                pattern = "PLUMA",
                category = ExpenseCategory.CARNICERIA_PESCADERIA,
                subcategory = "Carne y pescado",
                displayName = "Pluma ibérica"
            )
            assertEquals(1, updated)
            val item = db.getAllReceipts().first().items.first()
            assertEquals("Pluma ibérica", item.normalizedName)
            assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, item.category)

            db.deleteCategoryRule("PLUMA")
            assertTrue(db.getAllCategoryRules().none { it.normalizedPattern == "PLUMA" })
        } finally {
            db.close()
        }
    }

    @Test
    fun `hardware recommender picks optimal model tier by RAM and real latency`() {
        val flagship16 = DeviceHardwareProfile(
            deviceModel = "Pixel Pro",
            socModel = "Snapdragon 8",
            totalRamGb = 16.0,
            availRamGb = 8.5,
            cpuCores = 8,
            freeStorageGb = 80.0,
            hasVulkanGpu = true,
            primaryAbi = "arm64-v8a"
        )
        assertEquals("qwen-3.5-4b", DeviceAiBenchmark.recommendModel(flagship16, cpuScore = 700).recommendedModelId)
        // Si el modelo 4B en benchmark real superó 35s, recomienda E2B
        assertEquals(
            "gemma-4-e2b",
            DeviceAiBenchmark.recommendModel(
                hardware = flagship16,
                cpuScore = 700,
                measuredLlmMs = 48_000L,
                measuredLlmModelId = "qwen-3.5-4b"
            ).recommendedModelId
        )

        val mid8 = flagship16.copy(totalRamGb = 8.0, availRamGb = 3.5)
        assertEquals("gemma-4-e2b", DeviceAiBenchmark.recommendModel(mid8, cpuScore = 450).recommendedModelId)

        val budget4 = flagship16.copy(totalRamGb = 4.0, availRamGb = 1.4)
        assertEquals("centimo-bitnet-2b-gguf", DeviceAiBenchmark.recommendModel(budget4, cpuScore = 250).recommendedModelId)

        val ultraLow2 = flagship16.copy(totalRamGb = 2.0, availRamGb = 0.6)
        assertNull(DeviceAiBenchmark.recommendModel(ultraLow2, cpuScore = 150).recommendedModelId)
    }

    @Test
    fun `regression cleanup filters garbled payment footers and fixes all screenshot categories`() {
        val messyReceipt = Receipt(
            merchantName = "Consum",
            total = 48.03,
            items = listOf(
                ReceiptItem(rawName = "TSJETA BANZARTÁ", normalizedName = "Tsjeta banzartá", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 12.13),
                ReceiptItem(rawName = "TARAETA BANCARZA", normalizedName = "Taraeta bancarza", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 9.20),
                ReceiptItem(rawName = "NOQUIS PESTO ROJO", normalizedName = "Noquis pesto rojo", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 5.50),
                ReceiptItem(rawName = "BACÓN LONCHAS 150 G", normalizedName = "Bacón lonchas 150 g", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 4.70),
                ReceiptItem(rawName = "OREJA PRECCCINADA", normalizedName = "Oreja precccinada", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 4.60),
                ReceiptItem(rawName = "RALLADOR 4 CARAS", normalizedName = "Rallador 4 caras", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 4.49),
                ReceiptItem(rawName = "AC.OL.VG.EX.1L", normalizedName = "Ac.ol.vg.ex.1l", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 4.35),
                ReceiptItem(rawName = "AC.OL.VG.EX. 1L", normalizedName = "Ac.ol.vg.ex. 1l", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 4.35),
                ReceiptItem(rawName = "PTZEABARBACOAONS", normalizedName = "Ptzeabarbacoaons", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.99),
                ReceiptItem(rawName = "ABRILLANTADOR LAVAV.", normalizedName = "Abrillantador lavav.", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.95),
                ReceiptItem(rawName = "SALTE CAMPESTRE CON", normalizedName = "Salte campestre con", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.90),
                ReceiptItem(rawName = "CH.HYDRA PANTENE", normalizedName = "Ch.hydra pantene", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.89),
                ReceiptItem(rawName = "MELON SAPO PARTIDO", normalizedName = "Melon sapo partido", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.86),
                ReceiptItem(rawName = "ROLLO COCINA JUMBO", normalizedName = "Rollo cocina jumbo", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.85),
                ReceiptItem(rawName = "ARROZ A BANDA 280GR", normalizedName = "Arroz a banda 280gr", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 3.75)
            )
        )

        val cleaned = SpanishDeterministicParser.cleanupAndRecategorizeReceipt(messyReceipt, emptyList())
        // Las 2 líneas falsas de "Tarjeta bancaria" deben haber desaparecido
        assertEquals(13, cleaned.items.size)
        assertTrue(cleaned.items.none { "banz" in it.normalizedName.lowercase() || "bancar" in it.normalizedName.lowercase() })

        val byRaw = cleaned.items.associateBy { it.rawName }
        assertEquals("Ñoquis pesto rojo", byRaw["NOQUIS PESTO ROJO"]!!.normalizedName)
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, byRaw["NOQUIS PESTO ROJO"]!!.category)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, byRaw["BACÓN LONCHAS 150 G"]!!.category)
        assertEquals("Oreja precocinada", byRaw["OREJA PRECCCINADA"]!!.normalizedName)
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, byRaw["OREJA PRECCCINADA"]!!.category)
        assertEquals(ExpenseCategory.BAZAR_ROPA_OTROS, byRaw["RALLADOR 4 CARAS"]!!.category)
        // Ambas variantes de AOVE se unifican bajo el mismo nombre limpio
        assertEquals("Aceite de oliva virgen extra 1L", byRaw["AC.OL.VG.EX.1L"]!!.normalizedName)
        assertEquals("Aceite de oliva virgen extra 1L", byRaw["AC.OL.VG.EX. 1L"]!!.normalizedName)
        assertEquals("Pizza barbacoa", byRaw["PTZEABARBACOAONS"]!!.normalizedName)
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, byRaw["PTZEABARBACOAONS"]!!.category)
        assertEquals(ExpenseCategory.LIMPIEZA_HOGAR, byRaw["ABRILLANTADOR LAVAV."]!!.category)
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, byRaw["SALTE CAMPESTRE CON"]!!.category)
        assertEquals(ExpenseCategory.HIGIENE_PERSONAL, byRaw["CH.HYDRA PANTENE"]!!.category)
        assertEquals(ExpenseCategory.FRUTAS_VERDURAS, byRaw["MELON SAPO PARTIDO"]!!.category)
        assertEquals(ExpenseCategory.LIMPIEZA_HOGAR, byRaw["ROLLO COCINA JUMBO"]!!.category)
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, byRaw["ARROZ A BANDA 280GR"]!!.category)
    }

    @Test
    fun `json parser repairs truncated arrays missing commas and spanish decimals from Gemma`() {
        // Caso real de Gemma 4 cortado a mitad del tercer elemento + coma española + falta coma entre objetos
        val brokenGemmaOutput = """
            Aquí tienes el JSON del ticket:
            ```json
            {
              "merchantName": "Mercadona",
              "city": "Valencia",
              "dateIso": "2026-12-09",
              "total": 6,90,
              "items": [
                {"rawName": "1 FUET ESPETEC", "normalizedName": "Fuet espetec extra", "category": "CARNICERIA_PESCADERIA", "quantity": 1, "unit": "ud", "totalPrice": 2,50}
                {"rawName": "1 PLUMA", "normalizedName": "Pluma ibérica de cerdo", "category": "CARNICERIA_PESCADERIA", "quantity": 1, "unit": "ud", "totalPrice": 4.40},
                {"rawName": "1 LECHE ENTERA", "normalizedName": "Leche ent
        """.trimIndent()

        val parsed = ReceiptJsonParser.parse(brokenGemmaOutput, "", "", "", "gemma-4-e4b-texto")
        assertEquals("Mercadona", parsed.merchantName)
        assertEquals(6.90, parsed.total, 0.001)
        assertEquals(2, parsed.items.size)
        assertEquals("Fuet espetec extra", parsed.items[0].normalizedName)
        assertEquals(2.50, parsed.items[0].totalPrice, 0.001)
        assertEquals("Pluma ibérica de cerdo", parsed.items[1].normalizedName)
        assertEquals(4.40, parsed.items[1].totalPrice, 0.001)
    }

    @Test
    fun `pending AI filter distinguishes OCR tickets from AI and manual tickets`() {
        val ocrHeur = Receipt(merchantName = "Consum", analysisEngine = "ocr-heuristico")
        val ocrVerif = Receipt(merchantName = "Mercadona", analysisEngine = "ocr-verificado")
        val paddle = Receipt(merchantName = "Lidl", analysisEngine = "paddleocr-verificado")
        val gemmaText = Receipt(merchantName = "Consum", analysisEngine = "gemma-4-e4b-texto")
        val gemmaVision = Receipt(merchantName = "Alcampo", analysisEngine = "gemma-4-e4b-vision")
        val manual = Receipt(merchantName = "Bar", analysisEngine = "manual")

        assertTrue(ocrHeur.isPendingAiAnalysis)
        assertTrue(ocrVerif.isPendingAiAnalysis)
        assertTrue(paddle.isPendingAiAnalysis)
        assertTrue(gemmaText.isAnalyzedByAi && !gemmaText.isPendingAiAnalysis)
        assertTrue(gemmaVision.isAnalyzedByAi && !gemmaVision.isPendingAiAnalysis)
        assertTrue(!manual.isAnalyzedByAi && !manual.isPendingAiAnalysis)
    }
}
