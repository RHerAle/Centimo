package com.rherale.centimo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.ProductNutrition
import java.util.Locale

data class NutritionSheetState(
    val merchantName: String,
    val productTitle: String,
    val category: ExpenseCategory,
    val matchKey: String,
    val nutrition: ProductNutrition? = null,
    val isLoading: Boolean = false,
    val isLoadingAlternatives: Boolean = false,
    val error: String? = null
)

@Composable
fun NutritionScoreBadge(
    nutrition: ProductNutrition?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierColor = nutrition?.let { Color(it.tier.colorHex) } ?: MaterialTheme.colorScheme.outline
    val bg = nutrition?.let { tierColor.copy(alpha = 0.14f) }
        ?: MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val label = if (nutrition != null) {
        buildString {
            append("${nutrition.healthScore}/100")
            nutrition.nutriScoreGrade?.let { append(" · $it") }
        }
    } else {
        "Evaluar"
    }

    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, tierColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (nutrition != null) tierColor else MaterialTheme.colorScheme.onSurfaceVariant)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (nutrition != null) tierColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductNutritionBottomSheet(
    state: NutritionSheetState,
    onDismiss: () -> Unit,
    onScanBarcode: () -> Unit,
    onLoadAlternatives: () -> Unit,
    onRetryLookup: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        ProductNutritionSheetContent(
            state = state,
            onScanBarcode = onScanBarcode,
            onLoadAlternatives = onLoadAlternatives,
            onRetryLookup = onRetryLookup
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductNutritionSheetContent(
    state: NutritionSheetState,
    onScanBarcode: () -> Unit,
    onLoadAlternatives: () -> Unit,
    onRetryLookup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    val nutrition = state.nutrition

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!nutrition?.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = nutrition.imageUrl,
                    contentDescription = nutrition.matchedProductName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Eco,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = nutrition?.matchedProductName ?: state.productTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val brandLine = listOfNotNull(
                    nutrition?.matchedBrand?.takeIf { it.isNotBlank() },
                    state.merchantName.takeIf { it.isNotBlank() }
                ).distinctBy { it.lowercase() }.joinToString(" · ")
                if (brandLine.isNotBlank()) {
                    Text(
                        brandLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (nutrition != null) {
                    Text(
                        "${nutrition.source.labelEs} · ${nutrition.confidence.labelEs}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (nutrition != null) {
                val color = Color(nutrition.tier.colorHex)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = color.copy(alpha = 0.14f),
                    border = BorderStroke(1.5.dp, color)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "${nutrition.healthScore}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = color
                        )
                        Text(
                            nutrition.tier.labelEs,
                            style = MaterialTheme.typography.labelMedium,
                            color = color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (state.isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                Spacer(Modifier.width(10.dp))
                Text("Consultando Open Food Facts...", style = MaterialTheme.typography.bodyMedium)
            }
        } else if (nutrition == null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        state.error ?: "No encontramos una coincidencia exacta automática para «${state.productTitle}».",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onScanBarcode, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Escanear EAN")
                        }
                        OutlinedButton(onClick = onRetryLookup, modifier = Modifier.weight(1f)) {
                            Text("Reintentar")
                        }
                    }
                }
            }
        } else {
            // Quality pills: Nutri-Score, NOVA, Eco, Food group
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                nutrition.nutriScoreGrade?.let { g ->
                    QualityTagPill("Nutri-Score $g", gradeColor(g))
                }
                nutrition.novaGroup?.let { nova ->
                    QualityTagPill("NOVA $nova (${novaLabel(nova)})", novaColor(nova))
                }
                QualityTagPill("${nutrition.foodGroup.emoji} ${nutrition.foodGroup.displayName}", MaterialTheme.colorScheme.primary)
                if (nutrition.isOrganic) {
                    QualityTagPill("Ecológico / Bio", Color(0xFF2D6A4F))
                }
                nutrition.barcode?.let { ean ->
                    QualityTagPill("EAN $ean", MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Positives & Negatives
            if (nutrition.positives.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Lo positivo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFF2D6A4F))
                    nutrition.positives.forEach { p ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Color(0xFF2D6A4F), modifier = Modifier.size(16.dp))
                            Text(p, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (nutrition.negatives.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Puntos a vigilar", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFFC84B31))
                    nutrition.negatives.forEach { n ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = Color(0xFFC84B31), modifier = Modifier.size(16.dp))
                            Text(n, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            // Additives list
            if (nutrition.additives.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Aditivos detectados (${nutrition.additives.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        nutrition.additives.take(8).forEach { ad ->
                            val c = Color(ad.risk.colorHex)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(c)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${ad.code} · ${ad.nameEs}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(ad.noteEs, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(ad.risk.labelEs, style = MaterialTheme.typography.labelMedium, color = c, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Nutriments per 100g
            val nm = nutrition.nutriments
            val macroCells = listOfNotNull(
                nm.energyKcal?.let { "Energía" to "${it.toInt()} kcal" },
                nm.proteinsG?.let { "Proteína" to "${fmt(it)} g" },
                nm.fiberG?.let { "Fibra" to "${fmt(it)} g" },
                nm.saturatedFatG?.let { "Grasa sat." to "${fmt(it)} g" },
                nm.sugarsG?.let { "Azúcares" to "${fmt(it)} g" },
                nm.saltG?.let { "Sal" to "${fmt(it)} g" }
            )
            if (macroCells.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Valores nutricionales (por 100 g)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        macroCells.forEach { (k, v) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Healthier alternatives
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
            if (nutrition.alternatives.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(
                            "Alternativas más saludables en España",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    nutrition.alternatives.forEach { alt ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(alt.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    val sub = listOfNotNull(
                                        alt.brand.takeIf { it.isNotBlank() },
                                        alt.store.takeIf { it.isNotBlank() && !alt.store.equals(alt.brand, ignoreCase = true) },
                                        alt.reasonEs.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xFF2D6A4F)
                                ) {
                                    Text(
                                        "${alt.score}/100",
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (nutrition.healthScore < 70 && !nutrition.leafCategoryTag.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onLoadAlternatives,
                    enabled = !state.isLoadingAlternatives,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isLoadingAlternatives) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Buscando mejores opciones...")
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buscar alternativas más saludables")
                    }
                }
            }

            // Barcode binding CTA
            if (state.matchKey.isNotBlank() && !state.matchKey.startsWith("BARCODE|")) {
                OutlinedButton(
                    onClick = onScanBarcode,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Vincular código de barras exacto (EAN)")
                }
            }
        }

        Text(
            "Datos abiertos de Open Food Facts y tablas de referencia. Información orientativa, no consejo médico.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun QualityTagPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

private fun gradeColor(grade: String): Color = when (grade.uppercase()) {
    "A" -> Color(0xFF2D6A4F)
    "B" -> Color(0xFF6A994E)
    "C" -> Color(0xFFD97706)
    "D" -> Color(0xFFEA580C)
    else -> Color(0xFFC84B31)
}

private fun novaColor(nova: Int): Color = when (nova) {
    1 -> Color(0xFF2D6A4F)
    2, 3 -> Color(0xFFD97706)
    else -> Color(0xFFC84B31)
}

private fun novaLabel(nova: Int): String = when (nova) {
    1 -> "Fresco"
    2 -> "Ingrediente"
    3 -> "Procesado"
    else -> "Ultraprocesado"
}

private fun fmt(v: Double): String = String.format(Locale.forLanguageTag("es-ES"), "%.1f", v)
