package com.rherale.centimo.domain

import kotlinx.serialization.Serializable

@Serializable
enum class SyncEntityType {
    RECEIPT,
    BUDGET,
    SHOPPING_ITEM
}

@Serializable
data class SyncTombstone(
    val entityType: SyncEntityType,
    val entityKey: String,
    val deletedAt: Long
)

@Serializable
data class BackupReceiptEntry(
    val receipt: Receipt,
    val backupPhotoFileName: String? = null
)

@Serializable
data class CentimoBackupSnapshot(
    val schemaVersion: Int = 1,
    val appVersion: String = "",
    val exportedAt: Long = System.currentTimeMillis(),
    val receipts: List<BackupReceiptEntry> = emptyList(),
    val categoryRules: List<CategoryRule> = emptyList(),
    val budgets: List<BudgetEntry> = emptyList(),
    val shoppingList: List<ShoppingListItem> = emptyList(),
    val nutritionCache: List<ProductNutrition> = emptyList(),
    val storeLocations: List<GeocodedStoreLocation> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList()
)

data class BackupMergeResult(
    val receipts: List<Receipt>,
    val categoryRules: List<CategoryRule>,
    val budgets: List<BudgetEntry>,
    val shoppingList: List<ShoppingListItem>,
    val nutritionCache: Map<String, ProductNutrition>,
    val storeLocations: Map<String, GeocodedStoreLocation>,
    val tombstones: List<SyncTombstone>,
    val receiptsAdded: Int,
    val receiptsUpdated: Int,
    val receiptsDeleted: Int,
    val backupPhotoByUid: Map<String, String> = emptyMap()
)

data class DuplicateReceiptMatch(
    val existingReceipt: Receipt,
    val reason: String
)

data class PendingDuplicateConfirmation(
    val candidate: Receipt,
    val match: DuplicateReceiptMatch
)
