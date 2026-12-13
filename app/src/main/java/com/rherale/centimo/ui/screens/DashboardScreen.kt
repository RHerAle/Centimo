package com.rherale.centimo.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.TableView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.BudgetPace
import com.rherale.centimo.domain.DietWindowReport
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.HealthScoreTier
import com.rherale.centimo.domain.MonthlyBudgetSummary
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.MerchantAvatar

@Composable
fun DashboardScreen(
    receipts: List<Receipt>,
    settings: AppSettings,
    downloadedModelIds: Set<String>,
    nutritionSummary: DietWindowReport? = null,
    budgetSummary: MonthlyBudgetSummary? = null,
    shoppingPendingCount: Int = 0,
    onOpenScanSheet: () -> Unit,
    onImportZip: () -> Unit,
    onExportExcel: () -> Unit,
    onSyncDrive: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenCategoryAnalytics: () -> Unit,
    onOpenNutrition: () -> Unit = {},
    onOpenShoppingList: () -> Unit = {},
    onSaveBudget: (String, Double) -> Unit = { _, _ -> },
    onDeleteBudget: (String) -> Unit = {},
    onOpenReceipt: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedMonth by remember { mutableStateOf("ALL") }
    var showBudgetDialog by remember { mutableStateOf(false) }

    val availableMonths = remember(receipts) {
        receipts.map { it.monthKey }
            .filter { it != "Sin fecha" }
            .distinct()
            .sortedDescending()
    }

    val filteredReceipts = remember(receipts, selectedMonth) {
        if (selectedMonth == "ALL") receipts
        else receipts.filter { it.monthKey == selectedMonth }
    }

    val activeSpec = AiModelCatalog.byId(settings.activeModelId)
    val isAiReady = activeSpec.id in downloadedModelIds

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Céntimo", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Hasta el último céntimo · Control de gastos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // AI Engine Status Banner
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAiSettings),
                shape = RoundedCornerShape(16.dp),
                color = if (isAiReady) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                border = BorderStroke(
                    1.dp,
                    if (isAiReady) MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (isAiReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAiReady) "${activeSpec.displayName} · Activo en local"
                            else "Modo OCR rápido · Descarga ${activeSpec.displayName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isAiReady) settings.analysisMode.displayName
                            else "Pulsa aquí para descargar el modelo desde Hugging Face (${activeSpec.sizeGbLabel})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (receipts.isEmpty()) {
            item {
                EmptyDashboardCard(
                    onImportZip = onImportZip,
                    onRestoreFromDrive = onSyncDrive,
                    onScan = onOpenScanSheet,
                    onOpenAiSettings = onOpenAiSettings
                )
            }
            return@LazyColumn
        }

        // Month filter chips
        if (availableMonths.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedMonth == "ALL",
                            onClick = { selectedMonth = "ALL" },
                            label = { Text("Todos (${receipts.size})") }
                        )
                    }
                    items(availableMonths) { m ->
                        FilterChip(
                            selected = selectedMonth == m,
                            onClick = { selectedMonth = m },
                            label = { Text(Formatters.monthLabel(m)) }
                        )
                    }
                }
            }
        }

        // Hero Spend Card
        item {
            val totalSpent = filteredReceipts.sumOf { it.total }
            val avgTicket = if (filteredReceipts.isNotEmpty()) totalSpent / filteredReceipts.size else 0.0
            val totalItems = filteredReceipts.sumOf { it.items.size }
            val reviewCount = filteredReceipts.count { it.needsReview }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = if (selectedMonth == "ALL") "Gasto total acumulado"
                        else "Gasto en ${Formatters.monthLabel(selectedMonth)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = Formatters.euro(totalSpent),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        KpiMini("Tickets", filteredReceipts.size.toString())
                        KpiMini("Ticket medio", Formatters.euro(avgTicket))
                        KpiMini("Productos", totalItems.toString())
                        KpiMini("Por revisar", reviewCount.toString())
                    }
                }
            }
        }

        // Quick actions strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill(
                    icon = Icons.Outlined.FolderZip,
                    label = "ZIP",
                    onClick = onImportZip,
                    modifier = Modifier.weight(1f)
                )
                QuickActionPill(
                    icon = Icons.Outlined.TableView,
                    label = "Excel",
                    onClick = onExportExcel,
                    modifier = Modifier.weight(1f)
                )
                QuickActionPill(
                    icon = Icons.Outlined.CloudSync,
                    label = "Drive",
                    onClick = onSyncDrive,
                    modifier = Modifier.weight(1f)
                )
                QuickActionPill(
                    icon = Icons.Outlined.ShoppingCart,
                    label = if (shoppingPendingCount > 0) "Lista ($shoppingPendingCount)" else "Lista",
                    onClick = onOpenShoppingList,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Monthly Budget & Projection Card
        if (budgetSummary != null) {
            item {
                MonthlyBudgetCard(
                    summary = budgetSummary,
                    onClick = { showBudgetDialog = true }
                )
            }
        }

        // Category Donut Breakdown
        item {
            CategoryBreakdownCard(
                receipts = filteredReceipts,
                onViewAll = onOpenCategoryAnalytics
            )
        }

        // Nutrition Summary Card (30d)
        if (nutritionSummary != null && nutritionSummary.foodItemsCount > 0) {
            item {
                val avg = nutritionSummary.averageScore
                val tier = avg?.let { HealthScoreTier.fromScore(it) }
                val accent = tier?.let { Color(it.colorHex) } ?: MaterialTheme.colorScheme.secondary
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenNutrition),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = accent.copy(alpha = 0.14f),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Eco, contentDescription = null, tint = accent)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Nutrición de tu cesta (30 días)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (avg != null) {
                                    "Nota media $avg/100 (${tier!!.labelEs}) · ${nutritionSummary.nova1Pct}% frescos NOVA 1"
                                } else {
                                    "${nutritionSummary.pendingItemsCount} productos listos para analizar en Open Food Facts"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            "Abrir →",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Top Locations in Valencia
        item {
            LocationsSummaryCard(
                receipts = filteredReceipts,
                onOpenReceipt = onOpenReceipt
            )
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }

    if (showBudgetDialog && budgetSummary != null) {
        EditBudgetsDialog(
            summary = budgetSummary,
            onDismiss = { showBudgetDialog = false },
            onSave = onSaveBudget,
            onDelete = onDeleteBudget
        )
    }
}

@Composable
private fun MonthlyBudgetCard(
    summary: MonthlyBudgetSummary,
    onClick: () -> Unit
) {
    val g = summary.globalBudget
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Presupuesto (${Formatters.monthLabel(summary.monthKey)})", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    if (g == null) "Configurar →" else "Editar →",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (g == null) {
                Text(
                    "Gasto este mes: ${Formatters.euro(summary.totalSpentEur)} · Proyección fin de mes: ${Formatters.euro(summary.projectedMonthEndEur)} (día ${summary.dayOfMonth}/${summary.daysInMonth})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val pct = (g.spentEur / g.limitEur).toFloat().coerceIn(0f, 1f)
                val barColor = when (g.pace) {
                    BudgetPace.ON_TRACK -> Color(0xFF2D6A4F)
                    BudgetPace.TIGHT -> Color(0xFFD97706)
                    BudgetPace.OVER_BUDGET -> Color(0xFFC84B31)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${Formatters.euro(g.spentEur)} de ${Formatters.euro(g.limitEur)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = barColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            g.pace.labelEs,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = barColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { pct },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = barColor,
                    trackColor = barColor.copy(alpha = 0.15f)
                )
                Text(
                    "Proyección fin de mes: ${Formatters.euro(summary.projectedMonthEndEur)} (día ${summary.dayOfMonth}/${summary.daysInMonth})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (summary.breakdownBudgets.isNotEmpty()) {
                    summary.breakdownBudgets.take(3).forEach { sub ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(sub.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${Formatters.euro(sub.spentEur)} / ${Formatters.euro(sub.limitEur)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditBudgetsDialog(
    summary: MonthlyBudgetSummary,
    onDismiss: () -> Unit,
    onSave: (String, Double) -> Unit,
    onDelete: (String) -> Unit
) {
    var globalText by remember { mutableStateOf(summary.globalBudget?.limitEur?.toInt()?.toString() ?: "") }
    val superKey = BudgetKeys.forType(ReceiptType.SUPERMERCADO)
    val barsKey = BudgetKeys.forType(ReceiptType.RESTAURANTE_BAR)
    val existingMap = summary.breakdownBudgets.associateBy { it.budgetKey }
    var superText by remember { mutableStateOf(existingMap[superKey]?.limitEur?.toInt()?.toString() ?: "") }
    var barsText by remember { mutableStateOf(existingMap[barsKey]?.limitEur?.toInt()?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Presupuestos mensuales (€)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Deja un campo vacío para quitar ese límite.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = globalText,
                    onValueChange = { globalText = it },
                    label = { Text("Presupuesto global (€)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = superText,
                    onValueChange = { superText = it },
                    label = { Text("Límite Supermercados (€)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = barsText,
                    onValueChange = { barsText = it },
                    label = { Text("Límite Bares y Restaurantes (€)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                listOf(BudgetKeys.GLOBAL to globalText, superKey to superText, barsKey to barsText).forEach { (k, raw) ->
                    val parsed = SpanishDeterministicParser.parseSpanishDecimal(raw)
                    if (parsed != null && parsed > 0.0) onSave(k, parsed)
                    else onDelete(k)
                }
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun EmptyDashboardCard(
    onImportZip: () -> Unit,
    onRestoreFromDrive: () -> Unit = {},
    onScan: () -> Unit,
    onOpenAiSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Bienvenido a tu control de gastos", style = MaterialTheme.typography.titleLarge)
            Text(
                "Empieza escaneando un ticket con la cámara, importando un archivo .zip o restaurando tus datos desde Google Drive.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onImportZip,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.FolderZip, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Importar facturas desde .zip")
            }
            OutlinedButton(
                onClick = onRestoreFromDrive,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Restaurar desde Google Drive")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onScan,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Escanear")
                }
                OutlinedButton(
                    onClick = onOpenAiSettings,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Modelos IA", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun KpiMini(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CategoryBreakdownCard(
    receipts: List<Receipt>,
    onViewAll: () -> Unit
) {
    val categoryTotals = remember(receipts) {
        val items = receipts.flatMap { it.items }.filter { it.totalPrice > 0.0 }
        val grouped = items.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.totalPrice } }
            .entries
            .sortedByDescending { it.value }
        grouped
    }
    val totalPositive = categoryTotals.sumOf { it.value }.takeIf { it > 0.0 } ?: 1.0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Gasto por categoría", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Ver detalle →",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onViewAll)
                )
            }

            if (categoryTotals.isEmpty()) {
                Text(
                    "Todavía no hay productos categorizados en este periodo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryDonutChart(
                        slices = categoryTotals.map { Color(it.key.colorHex) to (it.value / totalPositive).toFloat() },
                        modifier = Modifier.size(110.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categoryTotals.take(6).forEach { (cat, sum) ->
                            val pct = (sum / totalPositive) * 100.0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(cat.colorHex))
                                )
                                Text(
                                    cat.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${pct.toInt()}% · ${Formatters.euro(sum)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryDonutChart(
    slices: List<Pair<Color, Float>>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.22f
        val diameter = size.minDimension - strokeWidth
        val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
        val arcSize = Size(diameter, diameter)

        var startAngle = -90f
        slices.forEach { (color, fraction) ->
            val sweep = (fraction * 360f).coerceAtLeast(2f)
            drawArc(
                color = color,
                startAngle = startAngle,
                sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            )
            startAngle += sweep
        }
    }
}

@Composable
private fun LocationsSummaryCard(
    receipts: List<Receipt>,
    onOpenReceipt: (Long) -> Unit
) {
    val grouped = remember(receipts) {
        receipts.groupBy { "${it.merchantName}|${it.storeBranch}|${it.city}" }
            .values
            .sortedByDescending { list -> list.sumOf { it.total } }
            .take(5)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Supermercados y ubicaciones", style = MaterialTheme.typography.titleMedium)
            }

            grouped.forEachIndexed { idx, list ->
                val sample = list.first()
                val sum = list.sumOf { it.total }
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenReceipt(sample.id) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MerchantAvatar(sample.merchantName)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            sample.merchantName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            sample.fullLocationLabel.ifBlank { sample.city },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Formatters.euro(sum), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "${list.size} ${if (list.size == 1) "visita" else "visitas"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
