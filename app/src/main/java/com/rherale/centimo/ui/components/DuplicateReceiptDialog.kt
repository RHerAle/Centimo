package com.rherale.centimo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rherale.centimo.domain.PendingDuplicateConfirmation
import com.rherale.centimo.ui.Formatters

@Composable
fun DuplicateReceiptDialog(
    pending: PendingDuplicateConfirmation?,
    onDiscard: () -> Unit,
    onOpenExisting: (Long) -> Unit,
    onConfirmSaveBoth: () -> Unit
) {
    if (pending == null) return
    var step by remember(pending.candidate.resolvedSyncUid, pending.match.existingReceipt.id) {
        mutableIntStateOf(1)
    }

    AlertDialog(
        onDismissRequest = onDiscard,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                if (step == 1) "Posible ticket duplicado"
                else "¿Confirmas contar dos veces este ticket?"
            )
        },
        text = {
            DuplicateReceiptDialogContent(
                pending = pending,
                step = step
            )
        },
        confirmButton = {
            if (step == 1) {
                Button(onClick = onDiscard) {
                    Text("Descartar (Recomendado)")
                }
            } else {
                Button(
                    onClick = onConfirmSaveBoth,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Sí, contar ambos")
                }
            }
        },
        dismissButton = {
            if (step == 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onOpenExisting(pending.match.existingReceipt.id) }) {
                        Text("Ver guardado")
                    }
                    OutlinedButton(onClick = { step = 2 }) {
                        Text("Guardar igualmente")
                    }
                }
            } else {
                TextButton(onClick = onDiscard) {
                    Text("No, descartar")
                }
            }
        }
    )
}

@Composable
fun DuplicateReceiptDialogContent(
    pending: PendingDuplicateConfirmation,
    step: Int,
    modifier: Modifier = Modifier
) {
    val existing = pending.match.existingReceipt
    val candidate = pending.candidate

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (step == 1) {
            Text(
                text = pending.match.reason,
                style = MaterialTheme.typography.bodyMedium
            )
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Guardado:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${existing.merchantName} · ${Formatters.euro(existing.total)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Nuevo escaneo:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${candidate.merchantName} · ${Formatters.euro(candidate.total)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            Text(
                text = "Por defecto Céntimo no unifica ni suma dos fotos de un mismo ticket.",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Text(
                text = "Segunda confirmación requerida: si continúas, esta compra (${Formatters.euro(candidate.total)}) quedará registrada dos veces y se sumará doble en tu gasto mensual, presupuestos, nutrición y Excel.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
