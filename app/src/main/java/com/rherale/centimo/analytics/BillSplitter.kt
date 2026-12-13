package com.rherale.centimo.analytics

import com.rherale.centimo.domain.BillSplitResult
import com.rherale.centimo.domain.BillSplitShare
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.ui.Formatters
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reparte cualquier ticket entre varios participantes (a partes iguales o por plato/artículo)
 * con ajuste exacto al céntimo y texto listo para compartir por WhatsApp / Bizum.
 */
object BillSplitter {

    fun splitEqually(
        receipt: Receipt,
        participants: List<String>,
        extraTipEur: Double = 0.0
    ): BillSplitResult {
        val cleanNames = participants.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            .ifEmpty { listOf("Tú", "Persona 2") }
        val grandTotalCents = ((receipt.total + extraTipEur.coerceAtLeast(0.0)) * 100.0).roundToInt()
        val baseCents = grandTotalCents / cleanNames.size
        var remainder = grandTotalCents % cleanNames.size

        val shares = cleanNames.map { name ->
            val cents = baseCents + if (remainder > 0) {
                remainder--
                1
            } else {
                0
            }
            BillSplitShare(
                participantName = name,
                amountEur = cents / 100.0,
                itemDescriptions = listOf("Reparto equitativo (${cleanNames.size} personas)")
            )
        }
        val grandTotal = grandTotalCents / 100.0
        return BillSplitResult(
            merchantName = receipt.merchantName,
            dateIso = receipt.dateIso,
            totalEur = grandTotal,
            shares = shares,
            whatsappText = buildWhatsappText(receipt, grandTotal, extraTipEur, shares)
        )
    }

    fun splitByItems(
        receipt: Receipt,
        participants: List<String>,
        assignments: Map<Int, Set<String>>,
        extraTipEur: Double = 0.0
    ): BillSplitResult {
        val cleanNames = participants.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            .ifEmpty { listOf("Tú") }

        val rawSubtotal = mutableMapOf<String, Double>().apply {
            cleanNames.forEach { this[it] = 0.0 }
        }
        val itemsList = mutableMapOf<String, MutableList<String>>().apply {
            cleanNames.forEach { this[it] = mutableListOf() }
        }

        val positiveItems = receipt.items.withIndex().filter { it.value.totalPrice > 0.0 }
        if (positiveItems.isEmpty()) {
            return splitEqually(receipt, cleanNames, extraTipEur)
        }

        for ((idx, item) in positiveItems) {
            val assigned = assignments[idx]?.filter { it in cleanNames }?.takeIf { it.isNotEmpty() }
                ?: cleanNames
            val perPerson = item.totalPrice / assigned.size
            for (person in assigned) {
                rawSubtotal[person] = (rawSubtotal[person] ?: 0.0) + perPerson
                val suffix = if (assigned.size > 1) " (1/${assigned.size})" else ""
                itemsList[person]?.add("${item.normalizedName}$suffix")
            }
        }

        val itemsPositiveSum = positiveItems.sumOf { it.value.totalPrice }.coerceAtLeast(0.01)
        val targetTotal = (receipt.total + extraTipEur.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val targetTotalCents = (targetTotal * 100.0).roundToInt()

        // Escala proporcionalmente al total real (incluye descuentos negativos o propina) y cuadra céntimos exactos
        val scaledCents = cleanNames.associateWith { name ->
            val ratio = (rawSubtotal[name] ?: 0.0) / itemsPositiveSum
            (targetTotalCents * ratio).roundToInt()
        }.toMutableMap()

        var diff = targetTotalCents - scaledCents.values.sum()
        val orderedBySpend = cleanNames.sortedByDescending { rawSubtotal[it] ?: 0.0 }
        var cursor = 0
        while (diff != 0 && orderedBySpend.isNotEmpty()) {
            val targetName = orderedBySpend[cursor % orderedBySpend.size]
            if (diff > 0) {
                scaledCents[targetName] = (scaledCents[targetName] ?: 0) + 1
                diff--
            } else if ((scaledCents[targetName] ?: 0) > 0) {
                scaledCents[targetName] = (scaledCents[targetName] ?: 0) - 1
                diff++
            }
            cursor++
            if (cursor > orderedBySpend.size * 5) break
        }

        val shares = cleanNames.map { name ->
            BillSplitShare(
                participantName = name,
                amountEur = (scaledCents[name] ?: 0) / 100.0,
                itemDescriptions = itemsList[name]?.takeIf { it.isNotEmpty() } ?: listOf("Sin artículos asignados")
            )
        }
        val grandTotal = targetTotalCents / 100.0
        return BillSplitResult(
            merchantName = receipt.merchantName,
            dateIso = receipt.dateIso,
            totalEur = grandTotal,
            shares = shares,
            whatsappText = buildWhatsappText(receipt, grandTotal, extraTipEur, shares)
        )
    }

    private fun buildWhatsappText(
        receipt: Receipt,
        grandTotal: Double,
        extraTipEur: Double,
        shares: List<BillSplitShare>
    ): String = buildString {
        append("🧾 Cuenta ${receipt.merchantName}")
        if (receipt.dateIso.isNotBlank()) append(" (${receipt.dateIso})")
        appendLine(" · Total: ${Formatters.euro(grandTotal)}")
        if (extraTipEur > 0.005) {
            appendLine("(Incluye propina de ${Formatters.euro(extraTipEur)})")
        }
        shares.forEach { share ->
            appendLine("• ${share.participantName}: ${Formatters.euro(share.amountEur)}")
        }
        append("Enviado con Céntimo · Listo para Bizum")
    }
}
