package com.rherale.centimo.data

import com.rherale.centimo.BuildConfig
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.BackupMergeResult
import com.rherale.centimo.domain.BackupReceiptEntry
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.CentimoBackupSnapshot
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.domain.SyncEntityType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

class ReceiptRepository(private val db: ReceiptDatabase) {

    private val _receipts = MutableStateFlow<List<Receipt>>(emptyList())
    val receipts: StateFlow<List<Receipt>> = _receipts.asStateFlow()

    private val _categoryRules = MutableStateFlow<List<CategoryRule>>(emptyList())
    val categoryRules: StateFlow<List<CategoryRule>> = _categoryRules.asStateFlow()

    private val _nutritionByKey = MutableStateFlow<Map<String, ProductNutrition>>(emptyMap())
    val nutritionByKey: StateFlow<Map<String, ProductNutrition>> = _nutritionByKey.asStateFlow()

    private val _budgets = MutableStateFlow<List<BudgetEntry>>(emptyList())
    val budgets: StateFlow<List<BudgetEntry>> = _budgets.asStateFlow()

    private val _shoppingList = MutableStateFlow<List<ShoppingListItem>>(emptyList())
    val shoppingList: StateFlow<List<ShoppingListItem>> = _shoppingList.asStateFlow()

    private val _storeLocations = MutableStateFlow<Map<String, GeocodedStoreLocation>>(emptyMap())
    val storeLocations: StateFlow<Map<String, GeocodedStoreLocation>> = _storeLocations.asStateFlow()

    suspend fun loadAll() = withContext(Dispatchers.IO) {
        _receipts.value = db.getAllReceipts()
        _categoryRules.value = db.getAllCategoryRules()
        _nutritionByKey.value = db.getAllNutritionCache()
        _budgets.value = db.getAllBudgets()
        _shoppingList.value = db.getAllShoppingListItems()
        _storeLocations.value = db.getAllStoreLocations()
    }

    suspend fun hasSha256(sha256: String): Boolean = withContext(Dispatchers.IO) {
        db.existsBySha256(sha256)
    }

    suspend fun insertReceipt(receipt: Receipt): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val uid = receipt.syncUid.ifBlank {
            if (receipt.imageSha256.isNotBlank()) "sha256:${receipt.imageSha256}" else "manual:${UUID.randomUUID()}"
        }
        val stamped = receipt.copy(
            syncUid = uid,
            updatedAt = if (receipt.updatedAt > 0L) receipt.updatedAt else now
        )
        val reconciled = reconcile(stamped)
        db.deleteTombstone(SyncEntityType.RECEIPT, uid)
        val id = db.insertReceipt(reconciled)
        _receipts.value = db.getAllReceipts()
        id
    }

    suspend fun updateReceipt(receipt: Receipt) = withContext(Dispatchers.IO) {
        val stamped = receipt.copy(
            syncUid = receipt.resolvedSyncUid,
            updatedAt = System.currentTimeMillis()
        )
        val reconciled = reconcile(stamped)
        db.updateReceipt(reconciled)
        _receipts.value = db.getAllReceipts()
    }

    suspend fun updateDrivePhoto(receiptId: Long, fileId: String, link: String?) =
        withContext(Dispatchers.IO) {
            db.updateDrivePhotoInfo(receiptId, fileId, link)
            _receipts.value = db.getAllReceipts()
        }

    suspend fun clearAllDrivePhotoLinks() = withContext(Dispatchers.IO) {
        db.clearAllDrivePhotoInfo()
        _receipts.value = db.getAllReceipts()
    }

    suspend fun upsertNutrition(nutrition: ProductNutrition) = withContext(Dispatchers.IO) {
        db.upsertNutrition(nutrition)
        _nutritionByKey.value = _nutritionByKey.value + (nutrition.matchKey to nutrition)
    }

    suspend fun clearNutritionCache() = withContext(Dispatchers.IO) {
        db.clearNutritionCache()
        _nutritionByKey.value = emptyMap()
    }

    suspend fun getCachedDietInsight(periodKey: String, basketHash: String): AiDietCoachingReport? =
        withContext(Dispatchers.IO) {
            db.getDietInsight(periodKey, basketHash)
        }

    suspend fun saveDietInsight(periodKey: String, basketHash: String, report: AiDietCoachingReport) =
        withContext(Dispatchers.IO) {
            db.upsertDietInsight(periodKey, basketHash, report)
        }

    suspend fun upsertBudget(key: String, monthlyLimitEur: Double) = withContext(Dispatchers.IO) {
        db.deleteTombstone(SyncEntityType.BUDGET, key)
        db.upsertBudget(key, monthlyLimitEur)
        _budgets.value = db.getAllBudgets()
    }

    suspend fun deleteBudget(key: String) = withContext(Dispatchers.IO) {
        db.upsertTombstone(SyncEntityType.BUDGET, key)
        db.deleteBudget(key)
        _budgets.value = db.getAllBudgets()
    }

    suspend fun insertShoppingItems(items: List<ShoppingListItem>) = withContext(Dispatchers.IO) {
        items.forEach {
            db.deleteTombstone(SyncEntityType.SHOPPING_ITEM, it.normalizedKey)
            db.insertShoppingItem(it)
        }
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun toggleShoppingItem(id: Long, checked: Boolean) = withContext(Dispatchers.IO) {
        db.toggleShoppingItem(id, checked)
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun deleteShoppingItem(id: Long) = withContext(Dispatchers.IO) {
        _shoppingList.value.firstOrNull { it.id == id }?.let {
            db.upsertTombstone(SyncEntityType.SHOPPING_ITEM, it.normalizedKey)
        }
        db.deleteShoppingItem(id)
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun clearCheckedShoppingItems() = withContext(Dispatchers.IO) {
        _shoppingList.value.filter { it.isChecked }.forEach {
            db.upsertTombstone(SyncEntityType.SHOPPING_ITEM, it.normalizedKey)
        }
        db.clearCheckedShoppingItems()
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun upsertStoreLocation(loc: GeocodedStoreLocation) = withContext(Dispatchers.IO) {
        db.upsertStoreLocation(loc)
        _storeLocations.value = _storeLocations.value + (loc.locationKey to loc)
    }

    suspend fun deleteReceipt(receipt: Receipt) = withContext(Dispatchers.IO) {
        db.upsertTombstone(SyncEntityType.RECEIPT, receipt.resolvedSyncUid)
        db.deleteReceipt(receipt.id)
        if (receipt.imagePath.isNotBlank()) {
            runCatching { File(receipt.imagePath).delete() }
        }
        _receipts.value = db.getAllReceipts()
    }

    suspend fun buildLocalSnapshotForMerge(appVersion: String = BuildConfig.VERSION_NAME): CentimoBackupSnapshot =
        withContext(Dispatchers.IO) {
            CentimoBackupSnapshot(
                schemaVersion = 1,
                appVersion = appVersion,
                exportedAt = System.currentTimeMillis(),
                receipts = db.getAllReceipts().map { BackupReceiptEntry(it.copy(syncUid = it.resolvedSyncUid)) },
                categoryRules = db.getAllCategoryRules(),
                budgets = db.getAllBudgets(),
                shoppingList = db.getAllShoppingListItems(),
                nutritionCache = db.getAllNutritionCache().values.toList(),
                storeLocations = db.getAllStoreLocations().values.toList(),
                tombstones = db.getAllTombstones()
            )
        }

    suspend fun exportSnapshot(
        appVersion: String = BuildConfig.VERSION_NAME,
        photoNameByUid: Map<String, String> = emptyMap()
    ): CentimoBackupSnapshot = withContext(Dispatchers.IO) {
        val currentReceipts = db.getAllReceipts()
        val entries = currentReceipts.map { r ->
            val uid = r.resolvedSyncUid
            val sanitized = r.copy(id = 0L, imagePath = "", syncUid = uid)
            BackupReceiptEntry(
                receipt = sanitized,
                backupPhotoFileName = photoNameByUid[uid]
            )
        }
        CentimoBackupSnapshot(
            schemaVersion = 1,
            appVersion = appVersion,
            exportedAt = System.currentTimeMillis(),
            receipts = entries,
            categoryRules = db.getAllCategoryRules(),
            budgets = db.getAllBudgets(),
            shoppingList = db.getAllShoppingListItems(),
            nutritionCache = db.getAllNutritionCache().values.toList(),
            storeLocations = db.getAllStoreLocations().values.toList(),
            tombstones = db.getAllTombstones()
        )
    }

    suspend fun applyMergedSnapshot(result: BackupMergeResult) = withContext(Dispatchers.IO) {
        db.applyMergedState(result)
        loadAll()
    }

    suspend fun updateReceiptImagePath(receiptId: Long, imagePath: String) = withContext(Dispatchers.IO) {
        db.updateReceiptImagePath(receiptId, imagePath)
        _receipts.value = db.getAllReceipts()
    }

    suspend fun freeSyncedLocalPhotos(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val all = db.getAllReceipts()
        val freedIds = mutableListOf<Long>()
        var freedBytes = 0L
        all.forEach { r ->
            if (!r.drivePhotoFileId.isNullOrBlank() && r.imagePath.isNotBlank()) {
                val f = File(r.imagePath)
                val len = if (f.exists()) f.length() else 0L
                if (!f.exists() || f.delete()) {
                    freedBytes += len
                    freedIds += r.id
                }
            }
        }
        if (freedIds.isNotEmpty()) {
            db.clearLocalImagePaths(freedIds)
            _receipts.value = db.getAllReceipts()
        }
        freedIds.size to freedBytes
    }

    suspend fun saveCategoryOverride(
        pattern: String,
        category: ExpenseCategory,
        subcategory: String = category.defaultSubcategory,
        displayName: String = "",
        applyToExisting: Boolean = true
    ): Int = withContext(Dispatchers.IO) {
        val clean = pattern.trim()
        if (clean.isEmpty()) return@withContext 0
        db.upsertCategoryRule(
            CategoryRule(
                normalizedPattern = clean.uppercase(),
                category = category,
                subcategory = subcategory,
                displayName = displayName.trim()
            )
        )
        val affected = if (applyToExisting) {
            db.updateCategoryForMatchingItems(clean, category, subcategory, displayName.trim())
        } else {
            0
        }
        _categoryRules.value = db.getAllCategoryRules()
        _receipts.value = db.getAllReceipts()
        affected
    }

    suspend fun deleteCategoryRule(pattern: String) = withContext(Dispatchers.IO) {
        db.deleteCategoryRule(pattern)
        _categoryRules.value = db.getAllCategoryRules()
    }

    suspend fun applyAllPersonalRulesToExisting(): Int = withContext(Dispatchers.IO) {
        val rules = db.getAllCategoryRules()
        var totalAffected = 0
        rules.forEach { rule ->
            totalAffected += db.updateCategoryForMatchingItems(
                pattern = rule.normalizedPattern,
                category = rule.category,
                subcategory = rule.subcategory,
                displayName = rule.displayName
            )
        }
        if (totalAffected > 0) {
            _receipts.value = db.getAllReceipts()
        }
        totalAffected
    }

    private fun reconcile(receipt: Receipt): Receipt {
        val itemsSum = receipt.items.sumOf { it.totalPrice }
        val discrepancy = ((receipt.total - itemsSum) * 100.0).roundToInt() / 100.0
        val needsReview = abs(discrepancy) > 0.03 || receipt.items.isEmpty() || receipt.total <= 0.0
        return receipt.copy(
            discrepancyAmount = discrepancy,
            needsReview = needsReview
        )
    }
}
