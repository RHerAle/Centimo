package com.rherale.centimo

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.rherale.centimo.ai.LiteRtLmReceiptEngine
import com.rherale.centimo.ai.MlKitOcrEngine
import com.rherale.centimo.ai.ModelDownloadManager
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.data.ZipBatchImporter
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.export.LocalShareExporter
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ZipBackupRestoreTest {

    @Test
    fun `exports full zip with Centimo_Backup json and restores 1 to 1 on fresh device without OCR`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        ctx.deleteDatabase("centimo.db")

        val dbA = ReceiptDatabase(ctx)
        val repoA = ReceiptRepository(dbA)
        repoA.loadAll()

        val photoFile = File(ctx.filesDir, "sample_ticket.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        }
        val editedReceipt = Receipt(
            imagePath = photoFile.absolutePath,
            imageSha256 = "sha_zip_1",
            merchantName = "Consum Editado Manual",
            storeBranch = "447 - V.Serpis",
            dateIso = "2026-10-12",
            timeStr = "19:00",
            total = 8.50,
            analysisEngine = "manual-edit",
            items = listOf(
                ReceiptItem(
                    rawName = "QUESO CURADO",
                    normalizedName = "Queso curado oveja",
                    category = ExpenseCategory.LACTEOS_HUEVOS,
                    totalPrice = 8.50
                )
            )
        )
        repoA.insertReceipt(editedReceipt)
        repoA.saveCategoryOverride("QUESO CURADO OVEJA", ExpenseCategory.LACTEOS_HUEVOS)
        repoA.upsertBudget(BudgetKeys.GLOBAL, 420.0)
        repoA.insertShoppingItems(
            listOf(
                ShoppingListItem(
                    name = "Garbanzos cocidos",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    reason = "Reposición",
                    source = ShoppingItemSource.RESTOCK
                )
            )
        )
        repoA.upsertNutrition(
            ProductNutrition(
                matchKey = "CONSUM EDITADO MANUAL|QUESO CURADO OVEJA",
                matchedProductName = "Queso curado oveja",
                healthScore = 72,
                foodGroup = DietaryFoodGroup.LACTEOS,
                source = NutritionSource.OFF_SEARCH
            )
        )
        repoA.upsertStoreLocation(
            GeocodedStoreLocation("CONSUM|447", "Consum", "C/ Serpis, Valencia", 39.475, -0.345)
        )

        val exporter = LocalShareExporter(ctx)
        val photoMap = exporter.buildBackupPhotoNameMap(repoA.receipts.value)
        val snapshot = repoA.exportSnapshot(appVersion = "1.3.0", photoNameByUid = photoMap)
        val zipFile = exporter.generateBackupZip(repoA.receipts.value, repoA.nutritionByKey.value, snapshot)
        dbA.close()

        // Dispositivo B limpio
        ctx.deleteDatabase("centimo.db")
        photoFile.delete()
        val dbB = ReceiptDatabase(ctx)
        val repoB = ReceiptRepository(dbB)
        repoB.loadAll()
        assertTrue(repoB.receipts.value.isEmpty())

        val coordinator = ReceiptAnalysisCoordinator(
            ctx,
            MlKitOcrEngine(),
            LiteRtLmReceiptEngine(ctx),
            ModelDownloadManager(ctx)
        )
        val importer = ZipBatchImporter(ctx, coordinator, repoB)
        val events = importer.importZip(
            zipUri = Uri.fromFile(zipFile),
            activeModelId = "gemma-4-e4b",
            analysisMode = AnalysisMode.HYBRID_SMART,
            accelerator = AcceleratorPreference.AUTO
        ).toList()

        val last = events.last()
        assertEquals(1, last.importedCount)
        assertEquals(1, repoB.receipts.value.size)
        val restored = repoB.receipts.value.single()
        assertEquals("Consum Editado Manual", restored.merchantName)
        assertEquals("Queso curado oveja", restored.items.single().normalizedName)
        assertTrue(restored.imagePath.isNotBlank() && File(restored.imagePath).exists())
        assertEquals(420.0, repoB.budgets.value.single().monthlyLimitEur, 0.01)
        assertEquals("Garbanzos cocidos", repoB.shoppingList.value.single().name)
        assertEquals(72, repoB.nutritionByKey.value["CONSUM EDITADO MANUAL|QUESO CURADO OVEJA"]?.healthScore)
        assertEquals(39.475, repoB.storeLocations.value["CONSUM|447"]!!.latitude, 0.0001)
        dbB.close()
    }
}
