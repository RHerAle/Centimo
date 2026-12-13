package com.rherale.centimo

import com.rherale.centimo.analytics.BudgetAndHabitAnalyzer
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.BudgetPace
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BudgetAndHabitAnalyzerTest {

    private val sampleReceipts = listOf(
        Receipt(
            id = 1L,
            merchantName = "Mercadona",
            receiptType = ReceiptType.SUPERMERCADO,
            dateIso = "2026-10-05",
            total = 90.00,
            items = listOf(
                ReceiptItem(
                    rawName = "TOMATE",
                    normalizedName = "Tomate pera",
                    category = ExpenseCategory.FRUTAS_VERDURAS,
                    totalPrice = 45.00
                ),
                ReceiptItem(
                    rawName = "POLLO",
                    normalizedName = "Pechuga de pollo",
                    category = ExpenseCategory.CARNICERIA_PESCADERIA,
                    totalPrice = 45.00
                )
            )
        ),
        Receipt(
            id = 2L,
            merchantName = "Bar Turia",
            receiptType = ReceiptType.RESTAURANTE_BAR,
            dateIso = "2026-10-12",
            total = 60.00,
            items = listOf(
                ReceiptItem(
                    rawName = "CENA TAPAS",
                    normalizedName = "Cena tapas",
                    category = ExpenseCategory.RESTAURACION_BARES,
                    totalPrice = 60.00
                )
            )
        ),
        Receipt(
            id = 3L,
            merchantName = "Consum",
            receiptType = ReceiptType.SUPERMERCADO,
            dateIso = "2026-09-28",
            total = 120.00
        )
    )

    @Test
    fun computes_linear_projection_and_pace_states_for_current_month() {
        val budgets = listOf(
            BudgetEntry(BudgetKeys.GLOBAL, 400.0),
            BudgetEntry(BudgetKeys.forType(ReceiptType.RESTAURANTE_BAR), 100.0),
            BudgetEntry(BudgetKeys.forCategory(ExpenseCategory.FRUTAS_VERDURAS), 40.0)
        )

        val summary = BudgetAndHabitAnalyzer.analyzeMonth(
            receipts = sampleReceipts,
            budgets = budgets,
            targetMonth = YearMonth.of(2026, 10),
            referenceDate = LocalDate.of(2026, 10, 15)
        )

        assertEquals("2026-10", summary.monthKey)
        assertEquals(15, summary.dayOfMonth)
        assertEquals(31, summary.daysInMonth)
        assertEquals(150.00, summary.totalSpentEur, 0.01)
        assertEquals(310.00, summary.projectedMonthEndEur, 0.01)

        val global = summary.globalBudget
        assertNotNull(global)
        assertEquals(BudgetPace.ON_TRACK, global!!.pace)

        val bars = summary.breakdownBudgets.first { it.budgetKey == BudgetKeys.forType(ReceiptType.RESTAURANTE_BAR) }
        assertEquals(60.00, bars.spentEur, 0.01)
        assertEquals(124.00, bars.projectedEur, 0.01)
        assertEquals(BudgetPace.TIGHT, bars.pace)

        val fruit = summary.breakdownBudgets.first { it.budgetKey == BudgetKeys.forCategory(ExpenseCategory.FRUTAS_VERDURAS) }
        assertEquals(45.00, fruit.spentEur, 0.01)
        assertEquals(BudgetPace.OVER_BUDGET, fruit.pace)
    }

    @Test
    fun closed_past_month_uses_actual_spend_without_extrapolation() {
        val summary = BudgetAndHabitAnalyzer.analyzeMonth(
            receipts = sampleReceipts,
            budgets = listOf(BudgetEntry(BudgetKeys.GLOBAL, 200.0)),
            targetMonth = YearMonth.of(2026, 9),
            referenceDate = LocalDate.of(2026, 10, 15)
        )

        assertEquals("2026-09", summary.monthKey)
        assertEquals(30, summary.dayOfMonth)
        assertEquals(120.00, summary.totalSpentEur, 0.01)
        assertEquals(120.00, summary.projectedMonthEndEur, 0.01)
        assertEquals(BudgetPace.ON_TRACK, summary.globalBudget?.pace)
    }
}
