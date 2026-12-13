package com.rherale.centimo.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.MerchantAvatar
import com.rherale.centimo.ui.components.ReconciliationBadge
import java.io.File

private enum class ReceiptFilter { ALL, REVIEW, NOT_SYNCED }

@Composable
fun ReceiptsScreen(
    receipts: List<Receipt>,
    onOpenReceipt: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ReceiptFilter.ALL) }
    var selectedMerchant by remember { mutableStateOf<String?>(null) }

    val chains = remember(receipts) {
        receipts.map { it.merchantName }.distinct().sorted()
    }

    val filtered = remember(receipts, query, filter, selectedMerchant) {
        receipts.filter { r ->
            val matchesFilter = when (filter) {
                ReceiptFilter.ALL -> true
                ReceiptFilter.REVIEW -> r.needsReview
                ReceiptFilter.NOT_SYNCED -> r.drivePhotoFileId.isNullOrBlank()
            }
            val matchesChain = selectedMerchant == null || r.merchantName == selectedMerchant
            val q = query.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                r.merchantName.lowercase().contains(q) ||
                r.storeBranch.lowercase().contains(q) ||
                r.storeAddress.lowercase().contains(q) ||
                r.city.lowercase().contains(q) ||
                r.dateIso.contains(q) ||
                r.items.any {
                    it.normalizedName.lowercase().contains(q) || it.rawName.lowercase().contains(q)
                }
            matchesFilter && matchesChain && matchesQuery
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Facturas (${filtered.size})",
                style = MaterialTheme.typography.headlineMedium
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Buscar comercio, calle, producto o fecha...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filter == ReceiptFilter.ALL && selectedMerchant == null,
                        onClick = { filter = ReceiptFilter.ALL; selectedMerchant = null },
                        label = { Text("Todas (${receipts.size})") }
                    )
                }
                item {
                    val revCount = receipts.count { it.needsReview }
                    FilterChip(
                        selected = filter == ReceiptFilter.REVIEW,
                        onClick = {
                            filter = if (filter == ReceiptFilter.REVIEW) ReceiptFilter.ALL else ReceiptFilter.REVIEW
                        },
                        label = { Text("Por revisar ($revCount)") }
                    )
                }
                item {
                    val unsyncedCount = receipts.count { it.drivePhotoFileId.isNullOrBlank() }
                    FilterChip(
                        selected = filter == ReceiptFilter.NOT_SYNCED,
                        onClick = {
                            filter = if (filter == ReceiptFilter.NOT_SYNCED) ReceiptFilter.ALL else ReceiptFilter.NOT_SYNCED
                        },
                        label = { Text("Sin Drive ($unsyncedCount)") }
                    )
                }
                items(chains) { chain ->
                    FilterChip(
                        selected = selectedMerchant == chain,
                        onClick = { selectedMerchant = if (selectedMerchant == chain) null else chain },
                        label = { Text(chain) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    if (receipts.isEmpty()) "Aún no hay facturas guardadas" else "No hay resultados para ese filtro",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Pulsa el botón Escanear para añadir tickets o importar tu archivo .zip.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { receipt ->
                    ReceiptCardRow(receipt = receipt, onClick = { onOpenReceipt(receipt.id) })
                }
            }
        }
    }
}

@Composable
private fun ReceiptCardRow(receipt: Receipt, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val imgFile = remember(receipt.imagePath) { File(receipt.imagePath) }
            if (receipt.imagePath.isNotBlank() && imgFile.exists()) {
                AsyncImage(
                    model = imgFile,
                    contentDescription = receipt.merchantName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                MerchantAvatar(receipt.merchantName, modifier = Modifier.size(54.dp))
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        receipt.merchantName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = if (!receipt.drivePhotoFileId.isNullOrBlank()) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = if (!receipt.drivePhotoFileId.isNullOrBlank()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    receipt.fullLocationLabel.ifBlank { receipt.city },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${receipt.dateIso.ifBlank { "Sin fecha" }} ${receipt.timeStr} · ${receipt.items.size} artículos",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    Formatters.euro(receipt.total),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                ReconciliationBadge(needsReview = receipt.needsReview)
            }
        }
    }
}
