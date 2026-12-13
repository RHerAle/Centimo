package com.rherale.centimo

import com.rherale.centimo.data.BackupMergeEngine
import com.rherale.centimo.domain.BackupReceiptEntry
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.CentimoBackupSnapshot
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.domain.SyncEntityType
import com.rherale.centimo.domain.SyncTombstone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergeEngineTest {

    @Test
    fun `merges two devices with LWW edits, tombstones, and preserves cloud photo links`() {
        val sharedOld = Receipt(
            id = 1L,
            imagePath = "/local/shared.jpg",
            imageSha256 = "sha_shared",
            merchantName = "Consum",
            dateIso = "2026-10-05",
            total = 30.00,
            drivePhotoFileId = "drv_shared_1",
            drivePhotoLink = "https://drive.google.com/file/d/drv_shared_1/view",
            createdAt = 1000L,
            syncUid = "sha256:sha_shared",
            updatedAt = 1000L
        )
        val sharedEditedNewerRemote = sharedOld.copy(
            id = 0L,
            imagePath = "",
            merchantName = "Consum V.Serpis",
            total = 31.50,
            drivePhotoFileId = null,
            drivePhotoLink = null,
            updatedAt = 3000L
        )

        val localOnly = Receipt(
            id = 2L,
            imagePath = "/local/local_only.jpg",
            imageSha256 = "sha_local",
            merchantName = "Mercadona",
            dateIso = "2026-10-06",
            total = 15.20,
            createdAt = 1200L,
            syncUid = "sha256:sha_local",
            updatedAt = 1200L
        )
        val remoteOnly = Receipt(
            id = 0L,
            imagePath = "",
            imageSha256 = "sha_remote",
            merchantName = "Lidl",
            dateIso = "2026-10-07",
            total = 22.10,
            drivePhotoFileId = "drv_lidl",
            createdAt = 2000L,
            syncUid = "sha256:sha_remote",
            updatedAt = 2000L
        )
        val deletedLocally = Receipt(
            id = 3L,
            imageSha256 = "sha_deleted",
            merchantName = "Carrefour",
            dateIso = "2026-10-01",
            total = 9.00,
            createdAt = 500L,
            syncUid = "sha256:sha_deleted",
            updatedAt = 500L
        )
        val intentionalDuplicateCopy = Receipt(
            id = 4L,
            imageSha256 = "sha_local",
            merchantName = "Mercadona",
            dateIso = "2026-10-06",
            total = 15.20,
            createdAt = 1500L,
            syncUid = "dup:uuid-1234",
            updatedAt = 1500L
        )

        val local = CentimoBackupSnapshot(
            receipts = listOf(sharedOld, localOnly, deletedLocally, intentionalDuplicateCopy).map { BackupReceiptEntry(it) },
            categoryRules = listOf(CategoryRule("PIZZA", ExpenseCategory.PLATOS_PREPARADOS, updatedAt = 1000L)),
            budgets = listOf(BudgetEntry(BudgetKeys.GLOBAL, 400.0, updatedAt = 1000L)),
            shoppingList = listOf(
                ShoppingListItem(1L, "Leche", ExpenseCategory.LACTEOS_HUEVOS, source = ShoppingItemSource.RESTOCK, isChecked = false, createdAt = 1000L, updatedAt = 1000L)
            ),
            nutritionCache = listOf(ProductNutrition(matchKey = "CONSUM|PIÑA", matchedProductName = "Piña", healthScore = 95, updatedAt = 1000L)),
            storeLocations = listOf(GeocodedStoreLocation("k1", "Consum", "C/ Serpis", 39.47, -0.34, updatedAt = 1000L))
        )

        val remote = CentimoBackupSnapshot(
            receipts = listOf(sharedEditedNewerRemote, remoteOnly).map {
                BackupReceiptEntry(it, backupPhotoFileName = "Fotos_Facturas/${it.merchantName}.jpg")
            },
            categoryRules = listOf(CategoryRule("PIZZA", ExpenseCategory.CARNICERIA_PESCADERIA, updatedAt = 2500L)),
            budgets = listOf(
                BudgetEntry(BudgetKeys.GLOBAL, 500.0, updatedAt = 3000L),
                BudgetEntry("TYPE:GASOLINERA", 120.0, updatedAt = 2000L)
            ),
            shoppingList = listOf(
                ShoppingListItem(0L, "Leche", ExpenseCategory.LACTEOS_HUEVOS, source = ShoppingItemSource.RESTOCK, isChecked = true, createdAt = 1000L, updatedAt = 2500L)
            ),
            tombstones = listOf(SyncTombstone(SyncEntityType.RECEIPT, "sha256:sha_deleted", deletedAt = 5000L))
        )

        val merged = BackupMergeEngine.merge(local, remote)

        assertEquals(1, merged.receiptsAdded)
        assertEquals(1, merged.receiptsUpdated)
        assertEquals(1, merged.receiptsDeleted)
        assertEquals(4, merged.receipts.size) // shared + localOnly + remoteOnly + intentionalDuplicateCopy

        val sharedMerged = merged.receipts.first { it.resolvedSyncUid == "sha256:sha_shared" }
        assertEquals("Consum V.Serpis", sharedMerged.merchantName)
        assertEquals(31.50, sharedMerged.total, 0.001)
        assertEquals("drv_shared_1", sharedMerged.drivePhotoFileId)
        assertEquals("/local/shared.jpg", sharedMerged.imagePath)

        assertFalse(merged.receipts.any { it.resolvedSyncUid == "sha256:sha_deleted" })
        assertTrue(merged.tombstones.any { it.entityKey == "sha256:sha_deleted" })
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, merged.categoryRules.single().category)
        assertEquals(500.0, merged.budgets.first { it.budgetKey == BudgetKeys.GLOBAL }.monthlyLimitEur, 0.01)
        assertTrue(merged.shoppingList.single().isChecked)
        assertTrue("CONSUM|PIÑA" in merged.nutritionCache)
        assertTrue("k1" in merged.storeLocations)
    }

    @Test
    fun `resurrection clears stale tombstone when updatedAt is newer than deletedAt`() {
        val resurrected = Receipt(
            id = 0L,
            imageSha256 = "sha_res",
            merchantName = "Alcampo",
            dateIso = "2026-10-10",
            total = 19.90,
            createdAt = 6000L,
            syncUid = "sha256:sha_res",
            updatedAt = 6000L
        )
        val local = CentimoBackupSnapshot(
            tombstones = listOf(SyncTombstone(SyncEntityType.RECEIPT, "sha256:sha_res", deletedAt = 4000L))
        )
        val remote = CentimoBackupSnapshot(
            receipts = listOf(BackupReceiptEntry(resurrected))
        )

        val merged = BackupMergeEngine.merge(local, remote)

        assertEquals(1, merged.receipts.size)
        assertTrue(merged.tombstones.isEmpty())
    }
}
