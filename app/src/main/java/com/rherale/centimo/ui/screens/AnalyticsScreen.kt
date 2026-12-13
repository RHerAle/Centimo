package com.rherale.centimo.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.MerchantAvatar

@Composable
fun AnalyticsScreen(
    receipts: List<Receipt>,
    modifier: Modifier = Modifier
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    var expandedCategory by remember { mutableStateOf<ExpenseCategory?>(null) }

    val allItems = remember(receipts) { receipts.flatMap { it.items } }
    val totalPositive = remember(allItems) {
        allItems.filter { it.totalPrice > 0.0 }.sumOf { it.totalPrice }.takeIf { it > 0.0 } ?: 1.0
    }

    val categoryStats = remember(receipts) {
        ExpenseCategory.entries.mapNotNull { cat ->
            val items = allItems.filter { it.category == cat }
            if (items.isEmpty()) null
            else {
                val sum = items.sumOf { it.totalPrice }
                Triple(cat, items, sum)
            }
        }.sortedByDescending { it.third }
    }

    val locationStats = remember(receipts) {
        receipts.groupBy {
            listOf(it.merchantName, it.storeBranch, it.storeAddress, it.city).joinToString("|")
        }.values.sortedByDescending { list -> list.sumOf { it.total } }
    }
    val totalAllReceipts = remember(receipts) {
        receipts.sumOf { it.total }.takeIf { it > 0.0 } ?: 1.0
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Análisis de gastos", style = MaterialTheme.typography.headlineMedium)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) { Text("Por categoría") }
                SegmentedButton(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) { Text("Por ubicación") }
            }
        }

        if (receipts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Importa o escanea facturas para ver el desglose.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (tabIndex == 0) {
                items(categoryStats, key = { it.first.name }) { (category, items, sum) ->
                    val isExpanded = expandedCategory == category
                    val pct = (sum / totalPositive).toFloat().coerceIn(0f, 1f)
                    val color = Color(category.colorHex)

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedCategory = if (isExpanded) null else category },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(color.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(category.emoji)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(category.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${items.size} compras · ${(pct * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(Formatters.euro(sum), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Icon(
                                    imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null
                                )
                            }

                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = color,
                                trackColor = color.copy(alpha = 0.14f)
                            )

                            if (isExpanded) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                val aggregated = items.groupBy { it.normalizedName }
                                    .entries
                                    .sortedByDescending { e -> e.value.sumOf { it.totalPrice } }
                                aggregated.forEach { (prodName, list) ->
                                    val pSum = list.sumOf { it.totalPrice }
                                    val avg = pSum / list.size
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                prodName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${list.size}x · media ${Formatters.euro(avg)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            Formatters.euro(pSum),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(locationStats) { list ->
                    val sample = list.first()
                    val sum = list.sumOf { it.total }
                    val avg = sum / list.size
                    val share = (sum / totalAllReceipts).toFloat().coerceIn(0f, 1f)
                    val itemsCount = list.sumOf { it.items.size }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MerchantAvatar(sample.merchantName)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sample.merchantName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        sample.fullLocationLabel.ifBlank { sample.city },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(Formatters.euro(sum), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { share },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            val visitLabel = if (list.size == 1) "1 visita" else "${list.size} visitas"
                            Text(
                                "$visitLabel · $itemsCount artículos · Ticket medio ${Formatters.euro(avg)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
