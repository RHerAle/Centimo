package com.rherale.centimo.nutrition

import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.MatchConfidence
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.NutritionSyncProgress
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class NutritionCoordinator(
    private val repository: ReceiptRepository,
    private val offClient: OpenFoodFactsClient
) {

    fun resolveInstantOffline(merchantName: String, item: ReceiptItem): ProductNutrition? {
        if (!item.category.isFoodCategory) return null
        val key = NutritionKeys.matchKey(merchantName, item.normalizedName)
        repository.nutritionByKey.value[key]?.let { return it }
        return FreshFoodNutritionCatalog.match(
            merchantName = merchantName,
            rawName = item.rawName,
            normalizedName = item.normalizedName,
            category = item.category
        )
    }

    suspend fun enrichItem(
        merchantName: String,
        item: ReceiptItem,
        allowNetwork: Boolean,
        forceRefresh: Boolean = false
    ): ProductNutrition? {
        if (!item.category.isFoodCategory) return null
        val key = NutritionKeys.matchKey(merchantName, item.normalizedName)

        if (!forceRefresh) {
            repository.nutritionByKey.value[key]?.let { return it }
        }

        FreshFoodNutritionCatalog.match(
            merchantName = merchantName,
            rawName = item.rawName,
            normalizedName = item.normalizedName,
            category = item.category
        )?.let { fresh ->
            repository.upsertNutrition(fresh)
            return fresh
        }

        if (!allowNetwork) return null

        val query = ProductMatchScorer.buildSearchQuery(merchantName, item.rawName, item.normalizedName)
        if (query.isBlank()) return null

        val candidates = offClient.searchProducts(query, pageSize = 5)
        val (best, confidence) = ProductMatchScorer.pickBest(
            merchantName = merchantName,
            rawName = item.rawName,
            normalizedName = item.normalizedName,
            candidates = candidates
        ) ?: return null

        val detail = best.code.takeIf { it.isNotBlank() }?.let { offClient.fetchProductByBarcode(it) }
        val finalCandidate = detail?.candidate ?: best
        val nutriments = detail?.nutriments ?: com.rherale.centimo.domain.NutrimentsPer100g()

        val nutrition = offClient.toProductNutrition(
            matchKey = key,
            rawOrNormalizedName = item.normalizedName,
            category = item.category,
            candidate = finalCandidate,
            nutriments = nutriments,
            source = NutritionSource.OFF_SEARCH,
            confidence = confidence
        )
        repository.upsertNutrition(nutrition)
        return nutrition
    }

    fun enrichAllPending(
        receipts: List<Receipt>,
        allowNetwork: Boolean
    ): Flow<NutritionSyncProgress> = flow {
        val pendingByKey = linkedMapOf<String, Pair<String, ReceiptItem>>()
        val cached = repository.nutritionByKey.value

        for (receipt in receipts) {
            for (item in receipt.items) {
                if (!item.category.isFoodCategory || item.totalPrice <= 0.0) continue
                val key = NutritionKeys.matchKey(receipt.merchantName, item.normalizedName)
                if (!cached.containsKey(key) && !pendingByKey.containsKey(key)) {
                    pendingByKey[key] = receipt.merchantName to item
                }
            }
        }

        val pendingList = pendingByKey.values.toList()
        if (pendingList.isEmpty()) {
            emit(
                NutritionSyncProgress(
                    isRunning = false,
                    completedMessage = "Todos los productos alimentarios ya están evaluados."
                )
            )
            return@flow
        }

        var freshResolved = 0
        var offResolved = 0
        var unmatched = 0

        pendingList.forEachIndexed { idx, (merchant, item) ->
            emit(
                NutritionSyncProgress(
                    isRunning = true,
                    current = idx + 1,
                    total = pendingList.size,
                    currentLabel = "${item.normalizedName} ($merchant)"
                )
            )

            val fresh = FreshFoodNutritionCatalog.match(
                merchantName = merchant,
                rawName = item.rawName,
                normalizedName = item.normalizedName,
                category = item.category
            )
            if (fresh != null) {
                repository.upsertNutrition(fresh)
                freshResolved++
            } else if (allowNetwork) {
                val found = enrichItem(merchant, item, allowNetwork = true, forceRefresh = true)
                if (found != null) offResolved++ else unmatched++
            } else {
                unmatched++
            }
        }

        val summary = buildString {
            append("Análisis completado: ")
            append("${freshResolved + offResolved} productos evaluados ")
            append("($freshResolved frescos, $offResolved Open Food Facts)")
            if (unmatched > 0) append(" · $unmatched sin coincidencia exacta")
        }
        emit(
            NutritionSyncProgress(
                isRunning = false,
                current = pendingList.size,
                total = pendingList.size,
                completedMessage = summary
            )
        )
    }.flowOn(Dispatchers.IO)

    suspend fun bindBarcodeToProduct(
        merchantName: String,
        normalizedName: String,
        category: ExpenseCategory,
        barcode: String
    ): Result<ProductNutrition> {
        val cleanCode = barcode.trim().filter { it.isDigit() }
        if (cleanCode.isEmpty()) {
            return Result.failure(IllegalArgumentException("Código de barras vacío o no válido."))
        }
        val detail = offClient.fetchProductByBarcode(cleanCode)
            ?: return Result.failure(IllegalStateException("Código $cleanCode no encontrado en Open Food Facts."))

        val key = NutritionKeys.matchKey(merchantName, normalizedName)
        var nutrition = offClient.toProductNutrition(
            matchKey = key,
            rawOrNormalizedName = normalizedName,
            category = category,
            candidate = detail.candidate,
            nutriments = detail.nutriments,
            source = NutritionSource.BARCODE,
            confidence = MatchConfidence.EXACT
        )
        nutrition = loadAlternativesInto(nutrition, merchantName)
        repository.upsertNutrition(nutrition)
        return Result.success(nutrition)
    }

    suspend fun scanStandaloneBarcode(barcode: String): Result<ProductNutrition> {
        val cleanCode = barcode.trim().filter { it.isDigit() }
        if (cleanCode.isEmpty()) {
            return Result.failure(IllegalArgumentException("Código de barras vacío o no válido."))
        }
        val detail = offClient.fetchProductByBarcode(cleanCode)
            ?: return Result.failure(IllegalStateException("Producto ($cleanCode) no encontrado en Open Food Facts."))

        var nutrition = offClient.toProductNutrition(
            matchKey = NutritionKeys.barcodeKey(cleanCode),
            rawOrNormalizedName = detail.candidate.name,
            category = ExpenseCategory.DESPENSA_PASTA,
            candidate = detail.candidate,
            nutriments = detail.nutriments,
            source = NutritionSource.BARCODE,
            confidence = MatchConfidence.EXACT
        )
        nutrition = loadAlternativesInto(nutrition, null)
        repository.upsertNutrition(nutrition)
        return Result.success(nutrition)
    }

    suspend fun loadAlternativesInto(
        nutrition: ProductNutrition,
        preferredStore: String?
    ): ProductNutrition {
        if (nutrition.alternatives.isNotEmpty()) return nutrition
        val leafTag = nutrition.leafCategoryTag ?: return nutrition
        val alts = offClient.findHealthierAlternatives(
            leafCategoryTag = leafTag,
            currentScore = nutrition.healthScore,
            currentBarcode = nutrition.barcode,
            preferredStore = preferredStore
        )
        if (alts.isEmpty()) return nutrition
        val updated = nutrition.copy(alternatives = alts)
        repository.upsertNutrition(updated)
        return updated
    }
}
