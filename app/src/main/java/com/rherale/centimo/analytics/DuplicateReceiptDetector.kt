package com.rherale.centimo.analytics

import com.rherale.centimo.domain.DuplicateReceiptMatch
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import java.util.Locale
import kotlin.math.abs

/**
 * Detecta si un ticket recién escaneado/importado corresponde a uno ya registrado,
 * ya sea por hash binario exacto o por coincidencia lógica (comercio, fecha, importe y hora/productos)
 * cuando se fotografía el mismo ticket desde ángulos distintos.
 */
object DuplicateReceiptDetector {

    fun findPotentialDuplicate(
        candidate: Receipt,
        existing: List<Receipt>
    ): DuplicateReceiptMatch? {
        if (existing.isEmpty()) return null

        val candSha = candidate.imageSha256.trim()
        if (candSha.isNotBlank()) {
            existing.firstOrNull { it.imageSha256.trim() == candSha }?.let { exact ->
                val dateLabel = exact.dateIso.ifBlank { "sin fecha" }
                return DuplicateReceiptMatch(
                    existingReceipt = exact,
                    reason = "Esta imagen exacta ya está guardada (${exact.merchantName} · $dateLabel · ${euroText(exact.total)})."
                )
            }
        }

        val candMerchant = normalizeMerchant(candidate.merchantName)
        val candDate = candidate.dateIso.trim()
        if (candMerchant.isBlank() || candDate.isBlank() || candidate.total <= 0.0) {
            return null
        }

        val candTime = candidate.timeStr.trim()
        val candItemKeys = extractItemKeys(candidate)

        for (other in existing) {
            if (normalizeMerchant(other.merchantName) != candMerchant) continue
            if (other.dateIso.trim() != candDate) continue
            if (abs(candidate.total - other.total) > 0.02) continue

            val otherTime = other.timeStr.trim()
            val matched = if (candTime.isNotBlank() && otherTime.isNotBlank()) {
                candTime == otherTime
            } else {
                val otherItemKeys = extractItemKeys(other)
                if (candItemKeys.isNotEmpty() && otherItemKeys.isNotEmpty()) {
                    val intersection = candItemKeys.intersect(otherItemKeys).size
                    val minSize = minOf(candItemKeys.size, otherItemKeys.size).coerceAtLeast(1)
                    intersection.toDouble() / minSize >= 0.45
                } else {
                    candItemKeys.isEmpty() && otherItemKeys.isEmpty() ||
                        abs(candidate.items.size - other.items.size) <= 1
                }
            }

            if (matched) {
                val timePart = if (otherTime.isNotBlank()) " a las $otherTime" else ""
                return DuplicateReceiptMatch(
                    existingReceipt = other,
                    reason = "Ya existe un ticket de ${other.merchantName} del $candDate$timePart por ${euroText(other.total)}."
                )
            }
        }

        return null
    }

    private fun extractItemKeys(receipt: Receipt): Set<String> =
        receipt.items.asSequence()
            .filter { it.category != ExpenseCategory.DESCUENTOS_PROMOS && it.totalPrice > 0.0 }
            .map { item ->
                PriceIntelligenceEngine.canonicalProductKey(item.normalizedName)
                    .ifBlank { item.normalizedName.trim().lowercase() }
            }
            .filter { it.length >= 2 }
            .toSet()

    private fun normalizeMerchant(raw: String): String =
        raw.trim().lowercase().replace(Regex("""[^a-z0-9áéíóúñ]+"""), " ").trim()

    private fun euroText(amount: Double): String =
        String.format(Locale.forLanguageTag("es-ES"), "%.2f €", amount)
}
