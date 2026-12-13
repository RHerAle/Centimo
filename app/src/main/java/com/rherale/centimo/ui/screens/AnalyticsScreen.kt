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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.rherale.centimo.BuildConfig
import com.rherale.centimo.analytics.PriceIntelligenceEngine
import com.rherale.centimo.analytics.StoreGeocoder
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.PricePoint
import com.rherale.centimo.domain.ProductPriceSeries
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.MerchantAvatar
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.util.Locale

@Composable
fun AnalyticsScreen(
    receipts: List<Receipt>,
    storeLocations: Map<String, GeocodedStoreLocation> = emptyMap(),
    isGeocodingStores: Boolean = false,
    onGeocodeStores: () -> Unit = {},
    onOpenReceipt: (Long) -> Unit = {},
    initialTab: Int = 0,
    modifier: Modifier = Modifier
) {
    var tabIndex by remember { mutableIntStateOf(initialTab) }
    var expandedCategory by remember { mutableStateOf<ExpenseCategory?>(null) }
    var expandedPriceKey by remember { mutableStateOf<String?>(null) }
    var selectedMapKey by remember { mutableStateOf<String?>(null) }

    val allItems = remember(receipts) { receipts.flatMap { it.items } }
    val totalPositive = remember(allItems) {
        allItems.filter { it.totalPrice > 0.0 }.sumOf { it.totalPrice }.takeIf { it > 0.0 } ?: 1.0
    }

    val categoryStats = remember(receipts) {
        ExpenseCategory.entries.mapNotNull { cat ->
            val items = allItems.filter { it.category == cat }
            if (items.isEmpty()) null else Triple(cat, items, items.sumOf { it.totalPrice })
        }.sortedByDescending { it.third }
    }

    val locationStats = remember(receipts) {
        receipts.groupBy { StoreGeocoder.locationKey(it) }
            .values.sortedByDescending { list -> list.sumOf { it.total } }
    }
    val totalAllReceipts = remember(receipts) {
        receipts.sumOf { it.total }.takeIf { it > 0.0 } ?: 1.0
    }
    val priceReport = remember(receipts) {
        PriceIntelligenceEngine.analyze(receipts)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Análisis e inteligencia", style = MaterialTheme.typography.headlineMedium)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val labels = listOf("Categorías", "Precios", "Tiendas", "Mapa")
                labels.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = tabIndex == idx,
                        onClick = { tabIndex = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = labels.size)
                    ) {
                        Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (receipts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Importa o escanea facturas para ver el análisis.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (tabIndex) {
                // 0: Categorías
                0 -> {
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
                                    ) { Text(category.emoji) }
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
                }

                // 1: Precios e Inflación Personal
                1 -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Inflación personal y Comparador", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Inflación media", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        val infl = priceReport.averageInflationPercent
                                        val inflText = infl?.let {
                                            String.format(Locale.forLanguageTag("es-ES"), "%+.1f%%", it)
                                        } ?: "—"
                                        val inflColor = when {
                                            infl == null -> MaterialTheme.colorScheme.onSurface
                                            infl > 2.0 -> Color(0xFFC84B31)
                                            infl < -1.0 -> Color(0xFF2D6A4F)
                                            else -> MaterialTheme.colorScheme.primary
                                        }
                                        Text(inflText, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = inflColor)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Ahorro eligiendo súper", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            Formatters.euro(priceReport.estimatedMonthlySavingsEur),
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF2D6A4F)
                                        )
                                    }
                                }
                                Text(
                                    "${priceReport.trackedProductsCount} productos recurrentes con histórico de precios comparable (€/kg, €/L o €/ud).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (priceReport.series.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    "Cuando repitas la compra de un mismo producto en varias fechas o supermercados verás aquí su gráfica de precios y dónde sale más barato.",
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(priceReport.series, key = { it.productKey }) { series ->
                            PriceSeriesCard(
                                series = series,
                                isExpanded = expandedPriceKey == series.productKey || priceReport.series.firstOrNull()?.productKey == series.productKey && expandedPriceKey == null,
                                onToggle = {
                                    expandedPriceKey = if (expandedPriceKey == series.productKey) "" else series.productKey
                                }
                            )
                        }
                    }
                }

                // 2: Tiendas / Ubicaciones
                2 -> {
                    items(locationStats) { list ->
                        val sample = list.first()
                        val sum = list.sumOf { it.total }
                        val avg = sum / list.size
                        val share = (sum / totalAllReceipts).toFloat().coerceIn(0f, 1f)
                        val itemsCount = list.sumOf { it.items.size }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenReceipt(sample.id) },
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

                // 3: Mapa interactivo OpenStreetMap
                3 -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Outlined.Map, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text("Mapa de gastos (OSM)", style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text(
                                        "${storeLocations.size}/${locationStats.size} ubicadas",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                val mappedEntries = remember(locationStats, storeLocations) {
                                    locationStats.mapNotNull { list ->
                                        val sample = list.first()
                                        val key = StoreGeocoder.locationKey(sample)
                                        val loc = storeLocations[key] ?: return@mapNotNull null
                                        Triple(loc, list.size, list.sumOf { it.total })
                                    }
                                }

                                OsmStoreMapBox(
                                    points = mappedEntries,
                                    onMarkerSelected = { key -> selectedMapKey = key },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(310.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )

                                Button(
                                    onClick = onGeocodeStores,
                                    enabled = !isGeocodingStores,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isGeocodingStores) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Ubicando comercios...")
                                    } else {
                                        Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Ubicar comercios en el mapa")
                                    }
                                }
                            }
                        }
                    }

                    selectedMapKey?.let { key ->
                        locationStats.firstOrNull { StoreGeocoder.locationKey(it.first()) == key }?.let { list ->
                            val sample = list.first()
                            item {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenReceipt(sample.id) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        MerchantAvatar(sample.merchantName)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sample.merchantName, style = MaterialTheme.typography.titleMedium)
                                            Text(sample.fullLocationLabel, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        Text(Formatters.euro(list.sumOf { it.total }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Zonas / Barrios resumen
                    item {
                        val byCity = remember(receipts) {
                            receipts.groupBy { it.city.ifBlank { "Valencia" } }
                                .entries.sortedByDescending { e -> e.value.sumOf { it.total } }
                        }
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Resumen por localidad", style = MaterialTheme.typography.titleMedium)
                                byCity.forEach { (city, list) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("$city (${list.size} visitas)", style = MaterialTheme.typography.bodyMedium)
                                        Text(Formatters.euro(list.sumOf { it.total }), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceSeriesCard(
    series: ProductPriceSeries,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val inflColor = when {
        series.inflationPercent > 1.5 -> Color(0xFFC84B31)
        series.inflationPercent < -1.0 -> Color(0xFF2D6A4F)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        series.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${series.points.size} compras · Más barato: ${series.cheapestMerchant} (${Formatters.euro(series.minPrice)}/${series.unit})",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF2D6A4F)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = inflColor.copy(alpha = 0.13f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (series.inflationPercent >= 0.0) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown,
                            contentDescription = null,
                            tint = inflColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            String.format(Locale.forLanguageTag("es-ES"), "%+.1f%%", series.inflationPercent),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = inflColor
                        )
                    }
                }
            }

            if (isExpanded) {
                PriceSparklineCanvas(
                    points = series.points,
                    lineColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                series.storeStats.forEach { stat ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${stat.merchantName} (${stat.purchaseCount}x)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (stat.merchantName == series.cheapestMerchant) FontWeight.Bold else FontWeight.Normal
                        )
                        Text(
                            "Min ${Formatters.euro(stat.minPrice)} · Med ${Formatters.euro(stat.avgPrice)}/${series.unit}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceSparklineCanvas(
    points: List<PricePoint>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val minP = points.minOf { it.unitPrice }
    val maxP = points.maxOf { it.unitPrice }
    val range = (maxP - minP).takeIf { it > 0.001 } ?: 1.0

    Canvas(modifier = modifier) {
        val pad = 8.dp.toPx()
        val w = (size.width - pad * 2).coerceAtLeast(1f)
        val h = (size.height - pad * 2).coerceAtLeast(1f)

        val coords = points.mapIndexed { idx, pt ->
            val x = if (points.size == 1) w / 2f + pad else pad + (idx.toFloat() / (points.size - 1)) * w
            val y = pad + h - (((pt.unitPrice - minP) / range).toFloat() * h)
            Offset(x, y)
        }

        val path = Path()
        coords.forEachIndexed { idx, off ->
            if (idx == 0) path.moveTo(off.x, off.y) else path.lineTo(off.x, off.y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
        coords.forEach { off ->
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = off)
        }
    }
}

@Composable
private fun OsmStoreMapBox(
    points: List<Triple<GeocodedStoreLocation, Int, Double>>,
    onMarkerSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            mapViewRef?.onDetach()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            Configuration.getInstance().apply {
                osmdroidBasePath = File(ctx.cacheDir, "osmdroid").apply { mkdirs() }
                osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles").apply { mkdirs() }
                userAgentValue = "Centimo/${BuildConfig.VERSION_NAME}"
            }
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(13.0)
                val first = points.firstOrNull()?.first
                controller.setCenter(
                    if (first != null) GeoPoint(first.latitude, first.longitude)
                    else GeoPoint(39.4699, -0.3763) // Valencia centro por defecto
                )
                mapViewRef = this
            }
        },
        update = { mapView ->
            mapView.overlays.clear()
            points.forEach { (loc, visits, totalEur) ->
                val marker = Marker(mapView).apply {
                    position = GeoPoint(loc.latitude, loc.longitude)
                    title = "${loc.merchantName} · ${Formatters.euro(totalEur)}"
                    snippet = "${loc.addressLabel} ($visits visitas)"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { m, _ ->
                        onMarkerSelected(loc.locationKey)
                        m.showInfoWindow()
                        true
                    }
                }
                mapView.overlays.add(marker)
            }
            points.firstOrNull()?.first?.let { first ->
                mapView.controller.setCenter(GeoPoint(first.latitude, first.longitude))
            }
            mapView.invalidate()
        }
    )
}
