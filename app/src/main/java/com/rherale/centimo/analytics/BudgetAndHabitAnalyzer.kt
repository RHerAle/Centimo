package com.rherale.centimo.analytics

import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.BudgetPace
import com.rherale.centimo.domain.BudgetProgressItem
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.MonthlyBudgetSummary
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/**
 * Calcula el progreso del presupuesto mensual y su proyección lineal de gasto a fin de mes.
 */
object BudgetAndHabitAnalyzer {

    fun analyzeMonth(
        receipts: List<Receipt>,
        budgets: List<BudgetEntry>,
        targetMonth: YearMonth = YearMonth.now(),
        referenceDate: LocalDate = LocalDate.now()
    ): MonthlyBudgetSummary {
        val monthKey = "%04d-%02d".format(targetMonth.year, targetMonth.monthValue)
        val monthReceipts = receipts.filter { it.monthKey == monthKey }

        val daysInMonth = targetMonth.lengthOfMonth()
        val isCurrentMonth = referenceDate.year == targetMonth.year && referenceDate.monthValue == targetMonth.monthValue
        val elapsedDays = if (isCurrentMonth) referenceDate.dayOfMonth.coerceIn(1, daysInMonth) else daysInMonth

        val totalSpent = round2(monthReceipts.sumOf { it.total })
        val projectedTotal = if (isCurrentMonth) round2((totalSpent / elapsedDays) * daysInMonth) else totalSpent

        val budgetMap = budgets.associateBy { it.budgetKey }

        val globalLimit = budgetMap[BudgetKeys.GLOBAL]?.monthlyLimitEur
        val globalProgress = globalLimit?.takeIf { it > 0.0 }?.let { limit ->
            BudgetProgressItem(
                budgetKey = BudgetKeys.GLOBAL,
                label = "Presupuesto total",
                spentEur = totalSpent,
                limitEur = limit,
                projectedEur = projectedTotal,
                pace = evaluatePace(totalSpent, projectedTotal, limit)
            )
        }

        val breakdown = budgets.filter { it.budgetKey != BudgetKeys.GLOBAL && it.monthlyLimitEur > 0.0 }
            .mapNotNull { entry ->
                when {
                    entry.budgetKey.startsWith("TYPE:") -> {
                        val typeName = entry.budgetKey.removePrefix("TYPE:")
                        val type = ReceiptType.entries.firstOrNull { it.name == typeName } ?: return@mapNotNull null
                        val spent = round2(monthReceipts.filter { it.receiptType == type }.sumOf { it.total })
                        val projected = if (isCurrentMonth) round2((spent / elapsedDays) * daysInMonth) else spent
                        BudgetProgressItem(
                            budgetKey = entry.budgetKey,
                            label = "${type.iconEmoji} ${type.displayName}",
                            spentEur = spent,
                            limitEur = entry.monthlyLimitEur,
                            projectedEur = projected,
                            pace = evaluatePace(spent, projected, entry.monthlyLimitEur)
                        )
                    }
                    entry.budgetKey.startsWith("CAT:") -> {
                        val catName = entry.budgetKey.removePrefix("CAT:")
                        val cat = ExpenseCategory.entries.firstOrNull { it.name == catName } ?: return@mapNotNull null
                        val spent = round2(
                            monthReceipts.flatMap { it.items }
                                .filter { it.category == cat && it.totalPrice > 0.0 }
                                .sumOf { it.totalPrice }
                        )
                        val projected = if (isCurrentMonth) round2((spent / elapsedDays) * daysInMonth) else spent
                        BudgetProgressItem(
                            budgetKey = entry.budgetKey,
                            label = "${cat.emoji} ${cat.displayName}",
                            spentEur = spent,
                            limitEur = entry.monthlyLimitEur,
                            projectedEur = projected,
                            pace = evaluatePace(spent, projected, entry.monthlyLimitEur)
                        )
                    }
                    else -> null
                }
            }
            .sortedByDescending { it.spentEur / it.limitEur }

        return MonthlyBudgetSummary(
            monthKey = monthKey,
            dayOfMonth = elapsedDays,
            daysInMonth = daysInMonth,
            totalSpentEur = totalSpent,
            projectedMonthEndEur = projectedTotal,
            globalBudget = globalProgress,
            breakdownBudgets = breakdown
        )
    }

    private fun evaluatePace(spent: Double, projected: Double, limit: Double): BudgetPace = when {
        spent > limit -> BudgetPace.OVER_BUDGET
        projected > limit * 1.03 || spent >= limit * 0.85 -> BudgetPace.TIGHT
        else -> BudgetPace.ON_TRACK
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
