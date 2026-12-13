package com.rherale.centimo.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.nutrition.FreshFoodNutritionCatalog
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.CategoryPickerDialog
import com.rherale.centimo.ui.components.CategoryPill
import com.rherale.centimo.ui.components.NutritionScoreBadge
import com.rherale.centimo.ui.components.SplitBillBottomSheet
import com.rherale.centimo.ui.theme.OliveGreen
import com.rherale.centimo.ui.theme.OliveGreenContainer
import com.rherale.centimo.ui.theme.SaffronContainer
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptDetailScreen(
    receipt: Receipt?,
    nutritionByKey: Map<String, ProductNutrition> = emptyMap(),
    cachedDrivePhotoPath: String? = null,
    isLoadingDrivePhoto: Boolean = false,
    onLoadDrivePhoto: (Receipt) -> Unit = {},
    onOpenItemNutrition: (String, ReceiptItem) -> Unit = { _, _ -> },
    onShareText: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    onUpdateReceipt: (Receipt) -> Unit,
    onUpdateItemCategory: (Receipt, Int, ExpenseCategory, Boolean) -> Unit,
    onSavePersonalRule: (String, String, ExpenseCategory) -> Unit = { _, _, _ -> },
    onReanalyze: (Receipt, AnalysisMode) -> Unit,
    onDeleteReceipt: (Receipt) -> Unit
) {
    if (receipt == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Detalle de factura") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
                        }
                    }
                )
            }
        ) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Text("Factura no encontrada")
            }
        }
        return
    }

    var showZoomImage by remember { mutableStateOf(false) }
    var showEditHeader by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSplitSheet by remember { mutableStateOf(false) }
    var showOcrRaw by remember { mutableStateOf(false) }
    var categoryPickerIdx by remember { mutableIntStateOf(-1) }
    var editingItemIdx by remember { mutableIntStateOf(-2) } // -1 = new item, >=0 = edit index

    val resolvedPhotoPath = remember(receipt.imagePath, cachedDrivePhotoPath) {
        when {
            receipt.imagePath.isNotBlank() && File(receipt.imagePath).exists() -> receipt.imagePath
            !cachedDrivePhotoPath.isNullOrBlank() && File(cachedDrivePhotoPath).exists() -> cachedDrivePhotoPath
            else -> ""
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            receipt.merchantName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${receipt.dateIso.ifBlank { "Sin fecha" }} · ${Formatters.euro(receipt.total)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = { showSplitSheet = true }) {
                        Icon(Icons.Outlined.Group, contentDescription = "Dividir cuenta")
                    }
                    IconButton(onClick = { showEditHeader = true }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Editar datos")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Image preview + Metadata card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (resolvedPhotoPath.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(132.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showZoomImage = true }
                            ) {
                                AsyncImage(
                                    model = File(resolvedPhotoPath),
                                    contentDescription = "Foto del ticket",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp),
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Black.copy(alpha = 0.65f)
                                ) {
                                    Icon(
                                        Icons.Outlined.ZoomIn,
                                        contentDescription = "Ampliar",
                                        tint = Color.White,
                                        modifier = Modifier.padding(4.dp).size(16.dp)
                                    )
                                }
                            }
                        } else if (!receipt.drivePhotoFileId.isNullOrBlank() || !receipt.drivePhotoLink.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(132.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isLoadingDrivePhoto) { onLoadDrivePhoto(receipt) },
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    if (isLoadingDrivePhoto) {
                                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            Icons.Outlined.CloudDone,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        if (isLoadingDrivePhoto) "Cargando..." else "En Drive\nVer foto",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(receipt.merchantName, style = MaterialTheme.typography.titleLarge)
                            if (receipt.storeBranch.isNotBlank()) {
                                Text("Tienda: ${receipt.storeBranch}", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (receipt.storeAddress.isNotBlank()) {
                                Text(
                                    "${receipt.storeAddress} · ${receipt.city}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "Fecha: ${receipt.dateIso.ifBlank { "Sin fecha" }} ${receipt.timeStr}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (receipt.paymentMethod.isNotBlank()) {
                                Text(
                                    "Pago: ${receipt.paymentMethod}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "Motor: ${receipt.analysisEngine}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Arithmetic Reconciliation Banner
            item {
                val itemsSum = receipt.itemsSum
                val diff = receipt.total - itemsSum
                val ok = abs(diff) <= 0.03 && receipt.items.isNotEmpty()
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (ok) OliveGreenContainer else SaffronContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = if (ok) OliveGreen else Color(0xFF7A5200)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (ok) "Cuadre aritmético perfecto"
                                else "Diferencia de ${Formatters.euro(diff)} (revisar artículos o total)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (ok) OliveGreen else Color(0xFF7A5200)
                            )
                            Text(
                                text = "Suma líneas: ${Formatters.euro(itemsSum)} · Total ticket: ${Formatters.euro(receipt.total)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // Re-analyze action row
            if (receipt.imagePath.isNotBlank() && File(receipt.imagePath).exists()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onReanalyze(receipt, AnalysisMode.OCR_PLUS_LLM_TEXT) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Re-analizar IA")
                        }
                        OutlinedButton(
                            onClick = { onReanalyze(receipt, AnalysisMode.VISION_PLUS_OCR) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.ImageSearch, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Re-analizar Visión")
                        }
                    }
                }
            }

            // Items header + Add button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Artículos (${receipt.items.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(onClick = { editingItemIdx = -1 }) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Añadir línea")
                    }
                }
            }

            itemsIndexed(receipt.items) { idx, item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingItemIdx = idx },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.normalizedName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (!item.rawName.equals(item.normalizedName, ignoreCase = true)) {
                                    Text(
                                        "Ticket: ${item.rawName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                Formatters.euro(item.totalPrice),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryPill(
                                category = item.category,
                                onClick = { categoryPickerIdx = idx }
                            )
                            Text(
                                buildString {
                                    append(Formatters.qty(item.quantity, item.unit))
                                    item.unitPrice?.let { append(" · ${Formatters.euro(it)}/${item.unit}") }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (item.category.isFoodCategory && item.totalPrice > 0.0) {
                            val key = NutritionKeys.matchKey(receipt.merchantName, item.normalizedName)
                            val nutrition = nutritionByKey[key] ?: remember(receipt.merchantName, item.rawName, item.normalizedName, item.category) {
                                FreshFoodNutritionCatalog.match(
                                    merchantName = receipt.merchantName,
                                    rawName = item.rawName,
                                    normalizedName = item.normalizedName,
                                    category = item.category
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = nutrition?.matchedProductName ?: "Ver perfil tipo Yuka / Open Food Facts",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                NutritionScoreBadge(
                                    nutrition = nutrition,
                                    onClick = { onOpenItemNutrition(receipt.merchantName, item) }
                                )
                            }
                        }
                    }
                }
            }

            // Raw OCR Inspector
            if (receipt.rawOcrText.isNotBlank()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showOcrRaw = !showOcrRaw },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Texto OCR espacial detectado", style = MaterialTheme.typography.labelMedium)
                                Icon(
                                    if (showOcrRaw) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null
                                )
                            }
                            if (showOcrRaw) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    receipt.rawOcrText,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }

    if (categoryPickerIdx in receipt.items.indices) {
        val targetItem = receipt.items[categoryPickerIdx]
        CategoryPickerDialog(
            currentCategory = targetItem.category,
            productName = targetItem.normalizedName,
            onDismiss = { categoryPickerIdx = -1 },
            onSelect = { cat, rememberRule ->
                onUpdateItemCategory(receipt, categoryPickerIdx, cat, rememberRule)
                categoryPickerIdx = -1
            }
        )
    }

    if (editingItemIdx >= -1) {
        val existing = receipt.items.getOrNull(editingItemIdx)
        EditReceiptItemDialog(
            item = existing,
            onDismiss = { editingItemIdx = -2 },
            onSave = { saved, rememberInDictionary ->
                val list = receipt.items.toMutableList()
                if (editingItemIdx == -1) {
                    list.add(saved)
                } else {
                    list[editingItemIdx] = saved
                }
                onUpdateReceipt(receipt.copy(items = list))
                if (rememberInDictionary && existing != null) {
                    val key = existing.rawName.ifBlank { existing.normalizedName }
                    onSavePersonalRule(key, saved.normalizedName, saved.category)
                }
                editingItemIdx = -2
            },
            onDelete = existing?.let {
                {
                    val list = receipt.items.toMutableList()
                    list.removeAt(editingItemIdx)
                    onUpdateReceipt(receipt.copy(items = list))
                    editingItemIdx = -2
                }
            }
        )
    }

    if (showEditHeader) {
        EditReceiptHeaderDialog(
            receipt = receipt,
            onDismiss = { showEditHeader = false },
            onSave = { updated ->
                onUpdateReceipt(updated)
                showEditHeader = false
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("¿Eliminar factura?") },
            text = { Text("Se eliminará ${receipt.merchantName} (${Formatters.euro(receipt.total)}) y su foto local.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteReceipt(receipt)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") }
            }
        )
    }

    if (showZoomImage && resolvedPhotoPath.isNotBlank()) {
        ZoomableReceiptImageDialog(
            imagePath = resolvedPhotoPath,
            onDismiss = { showZoomImage = false }
        )
    }

    if (showSplitSheet) {
        SplitBillBottomSheet(
            receipt = receipt,
            onDismiss = { showSplitSheet = false },
            onShareText = { txt ->
                showSplitSheet = false
                onShareText(txt)
            },
            onCopiedMessage = onShowMessage
        )
    }
}

@Composable
private fun ZoomableReceiptImageDialog(imagePath: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AsyncImage(
                model = File(imagePath),
                contentDescription = "Imagen completa",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = if (nextScale > 1f) offset + pan else Offset.Zero
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color.White)
            }
        }
    }
}

@Composable
private fun EditReceiptHeaderDialog(
    receipt: Receipt,
    onDismiss: () -> Unit,
    onSave: (Receipt) -> Unit
) {
    var merchant by remember { mutableStateOf(receipt.merchantName) }
    var branch by remember { mutableStateOf(receipt.storeBranch) }
    var address by remember { mutableStateOf(receipt.storeAddress) }
    var city by remember { mutableStateOf(receipt.city) }
    var dateIso by remember { mutableStateOf(receipt.dateIso) }
    var timeStr by remember { mutableStateOf(receipt.timeStr) }
    var payment by remember { mutableStateOf(receipt.paymentMethod) }
    var totalStr by remember { mutableStateOf(receipt.total.toString()) }
    var isShared by remember { mutableStateOf(receipt.isSharedHousehold) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar datos del ticket") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Comercio") }, singleLine = true)
                OutlinedTextField(value = branch, onValueChange = { branch = it }, label = { Text("Tienda / Sucursal") }, singleLine = true)
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Dirección física") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("Ciudad") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(
                        value = totalStr,
                        onValueChange = { totalStr = it },
                        label = { Text("Total (€)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dateIso, onValueChange = { dateIso = it }, label = { Text("Fecha (YYYY-MM-DD)") }, modifier = Modifier.weight(1.3f), singleLine = true)
                    OutlinedTextField(value = timeStr, onValueChange = { timeStr = it }, label = { Text("Hora") }, modifier = Modifier.weight(0.7f), singleLine = true)
                }
                OutlinedTextField(value = payment, onValueChange = { payment = it }, label = { Text("Método de pago") }, singleLine = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Compra compartida (excluir de dieta personal)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = isShared, onCheckedChange = { isShared = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val total = SpanishDeterministicParser.parseSpanishDecimal(totalStr) ?: receipt.total
                onSave(
                    receipt.copy(
                        merchantName = merchant.trim().ifBlank { receipt.merchantName },
                        storeBranch = branch.trim(),
                        storeAddress = address.trim(),
                        city = city.trim().ifBlank { "Valencia" },
                        dateIso = dateIso.trim(),
                        timeStr = timeStr.trim(),
                        paymentMethod = payment.trim(),
                        total = total,
                        isSharedHousehold = isShared
                    )
                )
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun EditReceiptItemDialog(
    item: ReceiptItem?,
    onDismiss: () -> Unit,
    onSave: (ReceiptItem, Boolean) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(item?.normalizedName ?: "") }
    var qtyStr by remember { mutableStateOf((item?.quantity ?: 1.0).toString()) }
    var unit by remember { mutableStateOf(item?.unit ?: "ud") }
    var totalStr by remember { mutableStateOf((item?.totalPrice ?: 0.0).toString()) }
    var category by remember { mutableStateOf(item?.category ?: ExpenseCategory.DESPENSA_PASTA) }
    var rememberInDictionary by remember { mutableStateOf(item != null) }
    var showCatList by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Nuevo producto" else "Editar producto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Producto") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyStr,
                        onValueChange = { qtyStr = it },
                        label = { Text("Cantidad") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unidad") },
                        modifier = Modifier.weight(0.8f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = totalStr,
                        onValueChange = { totalStr = it },
                        label = { Text("Total (€)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                CategoryPill(category = category, onClick = { showCatList = true })
                if (item != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rememberInDictionary = !rememberInDictionary },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = rememberInDictionary,
                            onCheckedChange = { rememberInDictionary = it }
                        )
                        Text(
                            "Recordar nombre y categoría en mi diccionario",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val qty = (SpanishDeterministicParser.parseSpanishDecimal(qtyStr) ?: 1.0).coerceAtLeast(0.001)
                val total = SpanishDeterministicParser.parseSpanishDecimal(totalStr) ?: 0.0
                val cleanName = name.trim().ifBlank { "Producto" }
                val safeUnitPrice = SpanishDeterministicParser.sanitizeUnitPrice(qty, item?.unitPrice, total)
                onSave(
                    (item ?: ReceiptItem(
                        rawName = cleanName,
                        normalizedName = cleanName,
                        category = category,
                        totalPrice = total
                    )).copy(
                        normalizedName = cleanName,
                        rawName = item?.rawName ?: cleanName,
                        quantity = qty,
                        unit = unit.trim().ifBlank { "ud" },
                        unitPrice = safeUnitPrice,
                        totalPrice = total,
                        category = category,
                        subcategory = category.defaultSubcategory
                    ),
                    rememberInDictionary
                )
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Borrar", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )

    if (showCatList) {
        CategoryPickerDialog(
            currentCategory = category,
            productName = name,
            onDismiss = { showCatList = false },
            onSelect = { selected, _ ->
                category = selected
                showCatList = false
            }
        )
    }
}
