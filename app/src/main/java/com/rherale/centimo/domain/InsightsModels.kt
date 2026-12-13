package com.rherale.centimo.domain

import kotlinx.serialization.Serializable

data class PricePoint(
    val dateIso: String,
    val merchantName: String,
    val unitPrice: Double,
    val unit: String,
    val receiptId: Long
)

data class StorePriceStat(
    val merchantName: String,
    val minPrice: Double,
    val avgPrice: Double,
    val lastPrice: Double,
    val purchaseCount: Int
)

data class ProductPriceSeries(
    val productKey: String,
    val displayName: String,
    val unit: String,
    val points: List<PricePoint>,
    val storeStats: List<StorePriceStat>,
    val minPrice: Double,
    val maxPrice: Double,
    val avgPrice: Double,
    val latestPrice: Double,
    val inflationPercent: Double,
    val cheapestMerchant: String,
    val potentialSavingsPerPurchase: Double
)

data class PriceIntelligenceReport(
    val series: List<ProductPriceSeries>,
    val averageInflationPercent: Double?,
    val estimatedMonthlySavingsEur: Double,
    val trackedProductsCount: Int
)

object BudgetKeys {
    const val GLOBAL = "GLOBAL"
    fun forType(type: ReceiptType): String = "TYPE:${type.name}"
    fun forCategory(cat: ExpenseCategory): String = "CAT:${cat.name}"
}

@Serializable
data class BudgetEntry(
    val budgetKey: String,
    val monthlyLimitEur: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

enum class BudgetPace(val labelEs: String) {
    ON_TRACK("En ritmo"),
    TIGHT("Ajustado"),
    OVER_BUDGET("Superado")
}

data class BudgetProgressItem(
    val budgetKey: String,
    val label: String,
    val spentEur: Double,
    val limitEur: Double,
    val projectedEur: Double,
    val pace: BudgetPace
)

data class MonthlyBudgetSummary(
    val monthKey: String,
    val dayOfMonth: Int,
    val daysInMonth: Int,
    val totalSpentEur: Double,
    val projectedMonthEndEur: Double,
    val globalBudget: BudgetProgressItem?,
    val breakdownBudgets: List<BudgetProgressItem>
)

@Serializable
enum class ShoppingItemSource(val labelEs: String) {
    RESTOCK("Reposición"),
    NUTRITION_GAP("Nutrición"),
    MANUAL("Manual")
}

@Serializable
data class ShoppingListItem(
    val id: Long = 0L,
    val name: String,
    val category: ExpenseCategory = ExpenseCategory.DESPENSA_PASTA,
    val reason: String = "",
    val source: ShoppingItemSource = ShoppingItemSource.MANUAL,
    val isChecked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
) {
    val normalizedKey: String
        get() = name.trim().uppercase()
}

@Serializable
data class GeocodedStoreLocation(
    val locationKey: String,
    val merchantName: String,
    val addressLabel: String,
    val latitude: Double,
    val longitude: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

data class BillSplitShare(
    val participantName: String,
    val amountEur: Double,
    val itemDescriptions: List<String>
)

data class BillSplitResult(
    val merchantName: String,
    val dateIso: String,
    val totalEur: Double,
    val shares: List<BillSplitShare>,
    val whatsappText: String
)
