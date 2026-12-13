package com.rherale.centimo.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.analytics.BillSplitter
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.ui.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitBillBottomSheet(
    receipt: Receipt,
    onDismiss: () -> Unit,
    onShareText: (String) -> Unit,
    onCopiedMessage: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        SplitBillSheetContent(
            receipt = receipt,
            onShareText = onShareText,
            onCopiedMessage = onCopiedMessage
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitBillSheetContent(
    receipt: Receipt,
    onShareText: (String) -> Unit,
    onCopiedMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var splitMode by remember { mutableIntStateOf(0) } // 0 = Equal, 1 = By Item
    var participants by remember { mutableStateOf(listOf("Tú", "Persona 2")) }
    var newParticipantName by remember { mutableStateOf("") }
    var tipText by remember { mutableStateOf("") }
    val itemAssignments = remember { mutableStateMapOf<Int, Set<String>>() }

    val tipEur = SpanishDeterministicParser.parseSpanishDecimal(tipText)?.coerceAtLeast(0.0) ?: 0.0
    val splitResult = remember(receipt, splitMode, participants, itemAssignments.toMap(), tipEur) {
        if (splitMode == 0) {
            BillSplitter.splitEqually(receipt, participants, tipEur)
        } else {
            BillSplitter.splitByItems(receipt, participants, itemAssignments.toMap(), tipEur)
        }
    }

    val scroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text("Dividir cuenta (Bizum)", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${receipt.merchantName} · Total ${Formatters.euro(receipt.total + tipEur)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = splitMode == 0,
                onClick = { splitMode = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) { Text("Partes iguales") }
            SegmentedButton(
                selected = splitMode == 1,
                onClick = { splitMode = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) { Text("Por artículo") }
        }

        // Participants management
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Participantes (${participants.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                participants.forEach { person ->
                    InputChip(
                        selected = true,
                        onClick = {
                            if (participants.size > 2) {
                                participants = participants - person
                            }
                        },
                        label = { Text(person) },
                        trailingIcon = if (participants.size > 2) {
                            { Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newParticipantName,
                    onValueChange = { newParticipantName = it },
                    label = { Text("Añadir persona") },
                    placeholder = { Text("Ej. Marta") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val clean = newParticipantName.trim()
                        if (clean.isNotBlank() && clean !in participants) {
                            participants = participants + clean
                            newParticipantName = ""
                        }
                    }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Añadir persona")
                }
                OutlinedTextField(
                    value = tipText,
                    onValueChange = { tipText = it },
                    label = { Text("Propina (€)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(110.dp)
                )
            }
        }

        if (splitMode == 1) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            Text(
                "Toca quién compartió cada línea (sin selección = entre todos):",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            receipt.items.forEachIndexed { idx, item ->
                if (item.totalPrice <= 0.0) return@forEachIndexed
                val assigned = itemAssignments[idx].orEmpty()
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                item.normalizedName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(Formatters.euro(item.totalPrice), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            participants.forEach { person ->
                                val selected = person in assigned
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val next = if (selected) assigned - person else assigned + person
                                        if (next.isEmpty()) itemAssignments.remove(idx)
                                        else itemAssignments[idx] = next
                                    },
                                    label = { Text(person) }
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        // Summary per participant
        Text("Resumen para Bizum", style = MaterialTheme.typography.titleMedium)
        splitResult.shares.forEach { share ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(share.participantName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        if (splitMode == 1) {
                            Text(
                                share.itemDescriptions.take(3).joinToString(", "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        Formatters.euro(share.amountEur),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("Cuenta Céntimo", splitResult.whatsappText))
                    onCopiedMessage("Resumen copiado listo para pegar en WhatsApp o Bizum")
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copiar", maxLines = 1)
            }
            Button(
                onClick = { onShareText(splitResult.whatsappText) },
                modifier = Modifier.weight(1.3f)
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Enviar WhatsApp", maxLines = 1)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}
