package com.rherale.centimo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.rherale.centimo.MainActivity
import com.rherale.centimo.R
import com.rherale.centimo.analytics.BudgetAndHabitAnalyzer
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.nutrition.DietAnalyzer
import com.rherale.centimo.ui.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CentimoHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                updateAllWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_QUICK_ACTION = "com.rherale.centimo.EXTRA_QUICK_ACTION"
        const val ACTION_SCAN_CAMERA = "scan_camera"

        fun requestUpdate(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, CentimoHomeWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                updateAllWidgets(context, mgr, ids)
            }
        }

        private fun updateAllWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val db = ReceiptDatabase(context)
            val receipts = runCatching { db.getAllReceipts() }.getOrDefault(emptyList())
            val budgets = runCatching { db.getAllBudgets() }.getOrDefault(emptyList())
            val nutrition = runCatching { db.getAllNutritionCache() }.getOrDefault(emptyMap())
            db.close()

            val budgetSummary = BudgetAndHabitAnalyzer.analyzeMonth(receipts, budgets)
            val dietSummary = DietAnalyzer.analyze(receipts, nutrition, DietWindow.DAYS_30)

            val subtitle = buildString {
                val g = budgetSummary.globalBudget
                if (g != null) {
                    append("Presupuesto ${Formatters.euro(g.spentEur)} / ${Formatters.euro(g.limitEur)}")
                } else {
                    append("${receipts.size} facturas guardadas")
                }
                dietSummary.averageScore?.let { score ->
                    append(" · Salud $score/100")
                }
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                1001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val scanIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_QUICK_ACTION, ACTION_SCAN_CAMERA)
            }
            val scanPending = PendingIntent.getActivity(
                context,
                1002,
                scanIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (id in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_centimo).apply {
                    setTextViewText(R.id.widget_spend, Formatters.euro(budgetSummary.totalSpentEur))
                    setTextViewText(R.id.widget_subtitle, subtitle)
                    setOnClickPendingIntent(R.id.widget_root, openPending)
                    setOnClickPendingIntent(R.id.widget_scan_btn, scanPending)
                }
                appWidgetManager.updateAppWidget(id, views)
            }
        }
    }
}
