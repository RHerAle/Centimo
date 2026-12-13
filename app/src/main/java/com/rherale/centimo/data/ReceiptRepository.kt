package com.rherale.centimo.data

import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ShoppingListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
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
        val reconciled = reconcile(receipt)
        val id = db.insertReceipt(reconciled)
        _receipts.value = db.getAllReceipts()
        id
    }

    suspend fun updateReceipt(receipt: Receipt) = withContext(Dispatchers.IO) {
        val reconciled = reconcile(receipt)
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
        db.upsertBudget(key, monthlyLimitEur)
        _budgets.value = db.getAllBudgets()
    }

    suspend fun deleteBudget(key: String) = withContext(Dispatchers.IO) {
        db.deleteBudget(key)
        _budgets.value = db.getAllBudgets()
    }

    suspend fun insertShoppingItems(items: List<ShoppingListItem>) = withContext(Dispatchers.IO) {
        items.forEach { db.insertShoppingItem(it) }
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun toggleShoppingItem(id: Long, checked: Boolean) = withContext(Dispatchers.IO) {
        db.toggleShoppingItem(id, checked)
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun deleteShoppingItem(id: Long) = withContext(Dispatchers.IO) {
        db.deleteShoppingItem(id)
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun clearCheckedShoppingItems() = withContext(Dispatchers.IO) {
        db.clearCheckedShoppingItems()
        _shoppingList.value = db.getAllShoppingListItems()
    }

    suspend fun upsertStoreLocation(loc: GeocodedStoreLocation) = withContext(Dispatchers.IO) {
        db.upsertStoreLocation(loc)
        _storeLocations.value = _storeLocations.value + (loc.locationKey to loc)
    }

    suspend fun deleteReceipt(receipt: Receipt) = withContext(Dispatchers.IO) {
        db.deleteReceipt(receipt.id)
        if (receipt.imagePath.isNotBlank()) {
            runCatching { File(receipt.imagePath).delete() }
        }
        _receipts.value = db.getAllReceipts()
    }

    suspend fun saveCategoryOverride(
        pattern: String,
        category: ExpenseCategory,
        subcategory: String = category.defaultSubcategory,
        applyToExisting: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val clean = pattern.trim()
        if (clean.isEmpty()) return@withContext
        db.upsertCategoryRule(
            CategoryRule(
                normalizedPattern = clean.uppercase(),
                category = category,
                subcategory = subcategory
            )
        )
        if (applyToExisting) {
            db.updateCategoryForMatchingItems(clean, category, subcategory)
        }
        _categoryRules.value = db.getAllCategoryRules()
        _receipts.value = db.getAllReceipts()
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
