package com.rherale.centimo.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.DietWindowReport
import com.rherale.centimo.domain.GapSeverity
import com.rherale.centimo.domain.HealthScoreTier
import com.rherale.centimo.domain.NutritionSyncProgress
import com.rherale.centimo.domain.StapleImprovementItem
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.NutritionScoreBadge
import com.rherale.centimo.ui.theme.OliveGreen
import com.rherale.centimo.ui.theme.OliveGreenContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NutritionScreen(
    report: DietWindowReport,
    selectedWindow: DietWindow,
    excludeSharedHousehold: Boolean,
    nutritionLookupEnabled: Boolean,
    syncProgress: NutritionSyncProgress,
    aiCoachingReport: AiDietCoachingReport?,
    isGeneratingAiCoach: Boolean,
    shoppingPendingCount: Int = 0,
    onSelectWindow: (DietWindow) -> Unit,
    onToggleExcludeShared: (Boolean) -> Unit,
    onEnrichAllPending: () -> Unit,
    onScanStandaloneBarcode: () -> Unit,
    onGenerateAiCoaching: () -> Unit,
    onOpenShoppingList: () -> Unit = {},
    onOpenStapleNutrition: (StapleImprovementItem) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Barcode quick action
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Nutrición de tu cesta", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Índice tipo Yuka (Open Food Facts) y variedad alimentaria",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onScanStandaloneBarcode) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("EAN", maxLines = 1)
                }
            }
        }

        // Window filter chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DietWindow.entries) { w ->
                    FilterChip(
                        selected = selectedWindow == w,
                        onClick = { onSelectWindow(w) },
                        label = { Text(w.label) }
                    )
                }
                item {
                    FilterChip(
                        selected = excludeSharedHousehold,
                        onClick = { onToggleExcludeShared(!excludeSharedHousehold) },
                        label = { Text("Solo uso personal") }
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = onOpenShoppingList,
                        leadingIcon = { Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (shoppingPendingCount > 0) "Lista ($shoppingPendingCount)" else "Lista compra") }
                    )
                }
            }
        }

        // Hero Basket Health Score Card
        item {
            val avgScore = report.averageScore
            val tier = avgScore?.let { HealthScoreTier.fromScore(it) }
            val ringColor = tier?.let { Color(it.colorHex) } ?: MaterialTheme.colorScheme.outline

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(96.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ScoreGaugeRing(
                                score = avgScore ?: 0,
                                hasScore = avgScore != null,
                                color = ringColor,
                                modifier = Modifier.fillMaxSize()
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = avgScore?.toString() ?: "—",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ringColor
                                )
                                Text(
                                    text = "/100",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = tier?.let { "Calidad media: ${it.labelEs}" }
                                    ?: "Sin productos evaluados",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${report.receiptsAnalyzed} tickets · ${report.evaluatedItemsCount}/${report.foodItemsCount} alimentos evaluados",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (report.evaluatedItemsCount > 0) {
                                Text(
                                    text = "Frescos NOVA 1: ${report.nova1Pct}% · Ultraprocesados NOVA 4: ${report.nova4Pct}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }

                    if (report.evaluatedItemsCount > 0) {
                        NovaStackedBar(
                            nova1Pct = report.nova1Pct,
                            nova23Pct = report.nova23Pct,
                            nova4Pct = report.nova4Pct
                        )
                    }

                    if (syncProgress.isRunning) {
                        val frac = if (syncProgress.total > 0) syncProgress.current.toFloat() / syncProgress.total else 0f
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Analizando ${syncProgress.current}/${syncProgress.total}: ${syncProgress.currentLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (report.pendingItemsCount > 0 || !syncProgress.completedMessage.isNullOrBlank()) {
                        if (!syncProgress.completedMessage.isNullOrBlank()) {
                            Text(
                                syncProgress.completedMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = OliveGreen
                            )
                        }
                        if (report.pendingItemsCount > 0) {
                            Button(
                                onClick = onEnrichAllPending,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (nutritionLookupEnabled) "Analizar ${report.pendingItemsCount} pendientes (OFF + Frescos)"
                                    else "Evaluar frescos offline (${report.pendingItemsCount} pendientes)"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Coach Nutricional IA Local
        if (report.foodItemsCount > 0) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Guía Dietética IA (100% en tu móvil)", style = MaterialTheme.typography.titleMedium)
                        }

                        if (aiCoachingReport != null) {
                            Text(
                                aiCoachingReport.headline,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (aiCoachingReport.strengths.isNotEmpty()) {
                                CoachSectionList("Puntos fuertes", aiCoachingReport.strengths, Color(0xFF2D6A4F))
                            }
                            if (aiCoachingReport.watchouts.isNotEmpty()) {
                                CoachSectionList("Aspectos a vigilar", aiCoachingReport.watchouts, Color(0xFFD97706))
                            }
                            if (aiCoachingReport.nutrientFocus.isNotEmpty()) {
                                CoachSectionList("Nutrientes a reforzar", aiCoachingReport.nutrientFocus, MaterialTheme.colorScheme.primary)
                            }
                            if (aiCoachingReport.nextShoppingSuggestions.isNotEmpty()) {
                                CoachSectionList("Para tu próxima compra", aiCoachingReport.nextShoppingSuggestions, OliveGreen)
                            }
                            Text(
                                "Generado en local por ${aiCoachingReport.generatedByEngine}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "Usa tu modelo local (Gemma 4 / Qwen 3.5) para interpretar el equilibrio de tu cesta y sugerirte mejoras concretas en tus supermercados.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedButton(
                            onClick = onGenerateAiCoaching,
                            enabled = !isGeneratingAiCoach,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isGeneratingAiCoach) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Pensando con IA local...")
                            } else {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (aiCoachingReport == null) "Generar análisis con IA local" else "Actualizar análisis IA")
                            }
                        }
                    }
                }
            }
        }

        // Posibles carencias y equilibrio
        if (report.detectedGaps.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = Color(0xFFD97706))
                            Text("Posibles huecos nutricionales (${report.detectedGaps.size})", style = MaterialTheme.typography.titleMedium)
                        }

                        report.detectedGaps.forEachIndexed { idx, gap ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            val accent = when (gap.severity) {
                                GapSeverity.HIGH -> Color(0xFFC84B31)
                                GapSeverity.MEDIUM -> Color(0xFFD97706)
                                GapSeverity.INFO -> MaterialTheme.colorScheme.primary
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(gap.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = accent)
                                Text(gap.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "Nutrientes clave: ${gap.missingNutrients.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Ideas para añadir: ${gap.suggestedFoods.joinToString(" · ")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OliveGreen
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mapa de grupos alimentarios
        if (report.foodItemsCount > 0) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Eco, contentDescription = null, tint = OliveGreen)
                            Text("Grupos alimentarios (${report.window.label})", style = MaterialTheme.typography.titleMedium)
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            report.foodGroupStatuses.forEach { st ->
                                val bg = if (st.isHealthyState) OliveGreenContainer.copy(alpha = 0.7f)
                                else Color(0xFFFFF3D1)
                                val fg = if (st.isHealthyState) OliveGreen else Color(0xFF8A5A00)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = bg,
                                    border = BorderStroke(1.dp, fg.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(st.group.emoji)
                                        Column {
                                            Text(st.group.displayName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${st.purchaseCount} compras · ${st.statusLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = fg
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top oportunidades de mejora
        if (report.lowestScoredStaples.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Mayores oportunidades de mejora", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Pulsa en cualquier producto habitual para ver sus aditivos y alternativas más saludables.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        report.lowestScoredStaples.forEachIndexed { idx, staple ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenStapleNutrition(staple) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        staple.normalizedName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${staple.merchantName} · ${staple.purchaseCount}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                NutritionScoreBadge(
                                    nutrition = staple.nutrition,
                                    onClick = { onOpenStapleNutrition(staple) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Aviso orientativo no médico
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Información orientativa basada en tus tickets de compra y Open Food Facts (no incluye comidas fuera del hogar ni porciones exactas). No constituye consejo ni diagnóstico médico.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreGaugeRing(
    score: Int,
    hasScore: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 10.dp.toPx()
        val diameter = size.minDimension - stroke
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        val arcSize = Size(diameter, diameter)

        drawArc(
            color = color.copy(alpha = 0.16f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        if (hasScore) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = ((score.coerceIn(0, 100) / 100f) * 360f).coerceAtLeast(6f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun NovaStackedBar(nova1Pct: Int, nova23Pct: Int, nova4Pct: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
        ) {
            if (nova1Pct > 0) {
                Box(
                    modifier = Modifier
                        .weight(nova1Pct.toFloat())
                        .height(10.dp)
                        .background(Color(0xFF2D6A4F))
                )
            }
            if (nova23Pct > 0) {
                Box(
                    modifier = Modifier
                        .weight(nova23Pct.toFloat())
                        .height(10.dp)
                        .background(Color(0xFFD97706))
                )
            }
            if (nova4Pct > 0) {
                Box(
                    modifier = Modifier
                        .weight(nova4Pct.toFloat())
                        .height(10.dp)
                        .background(Color(0xFFC84B31))
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LegendDot("NOVA 1 ($nova1Pct%)", Color(0xFF2D6A4F))
            LegendDot("NOVA 2-3 ($nova23Pct%)", Color(0xFFD97706))
            LegendDot("NOVA 4 ($nova4Pct%)", Color(0xFFC84B31))
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CoachSectionList(title: String, items: List<String>, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
        items.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("•", color = color, fontWeight = FontWeight.Bold)
                Text(line, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
