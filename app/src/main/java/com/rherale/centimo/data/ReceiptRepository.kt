package com.rherale.centimo.data

import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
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

    suspend fun loadAll() = withContext(Dispatchers.IO) {
        _receipts.value = db.getAllReceipts()
        _categoryRules.value = db.getAllCategoryRules()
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
