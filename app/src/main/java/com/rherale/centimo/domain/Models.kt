package com.rherale.centimo.domain

import kotlinx.serialization.Serializable

@Serializable
enum class ReceiptType(val displayName: String, val iconEmoji: String) {
    SUPERMERCADO("Supermercado", "🛒"),
    CARNICERIA_MERCADO("Carnicería / Mercado", "🥩"),
    RESTAURANTE_BAR("Bar / Restaurante", "🍽️"),
    BAZAR_HOGAR("Bazar / Hogar", "🏠"),
    TIENDA_ROPA("Moda / Complementos", "👕"),
    FARMACIA("Farmacia", "💊"),
    GASOLINERA("Gasolinera", "⛽"),
    OTROS("Otros", "🧾")
}

@Serializable
enum class ExpenseCategory(
    val displayName: String,
    val emoji: String,
    val colorHex: Long,
    val defaultSubcategory: String
) {
    FRUTAS_VERDURAS("Frutas y Verduras", "🥬", 0xFF2D6A4F, "Frescos"),
    CARNICERIA_PESCADERIA("Carnicería y Pescadería", "🥩", 0xFFC84B31, "Carne y Pescado"),
    LACTEOS_HUEVOS("Lácteos y Huevos", "🧀", 0xFFE9A825, "Lácteos"),
    PANADERIA_BOLLERIA("Panadería y Bollería", "🥖", 0xFFD4813B, "Pan y Horno"),
    DESPENSA_PASTA("Despensa y Pasta", "🍝", 0xFF8C5E3C, "Alimentación seca"),
    PLATOS_PREPARADOS("Platos Preparados y Congelados", "🍕", 0xFFD95D39, "Preparados"),
    BEBIDAS("Bebidas", "🥤", 0xFF2E6F95, "Agua y Bebidas"),
    SNACKS_DULCES("Snacks y Dulces", "🍫", 0xFF9E4770, "Aperitivos y Dulces"),
    HIGIENE_PERSONAL("Higiene y Cuidado Personal", "🧴", 0xFF457B9D, "Higiene"),
    LIMPIEZA_HOGAR("Limpieza y Hogar", "🧹", 0xFF3D7A74, "Limpieza"),
    BAZAR_ROPA_OTROS("Bazar, Ropa y Otros", "🛍️", 0xFF6B5B95, "Bazar y Hogar"),
    RESTAURACION_BARES("Bares y Restaurantes", "🍽️", 0xFFBC4749, "Restauración"),
    FARMACIA_SALUD("Farmacia y Parafarmacia", "💊", 0xFF2A9D8F, "Farmacia"),
    COMBUSTIBLE_TRANSPORTE("Gasolina y Transporte", "⛽", 0xFF4A5568, "Movilidad"),
    DESCUENTOS_PROMOS("Descuentos y Promos", "🏷️", 0xFF5C6B73, "Descuentos");

    val isFoodCategory: Boolean
        get() = when (this) {
            HIGIENE_PERSONAL,
            LIMPIEZA_HOGAR,
            BAZAR_ROPA_OTROS,
            RESTAURACION_BARES,
            FARMACIA_SALUD,
            COMBUSTIBLE_TRANSPORTE,
            DESCUENTOS_PROMOS -> false
            else -> true
        }

    companion object {
        fun fromKeyOrName(value: String?): ExpenseCategory {
            if (value.isNullOrBlank()) return DESPENSA_PASTA
            val normalized = value.trim().uppercase()
                .replace("Á", "A").replace("É", "E").replace("Í", "I")
                .replace("Ó", "O").replace("Ú", "U")
            entries.firstOrNull { it.name == normalized }?.let { return it }
            return when {
                "FRUTA" in normalized || "VERDURA" in normalized -> FRUTAS_VERDURAS
                "CARN" in normalized || "PESC" in normalized -> CARNICERIA_PESCADERIA
                "LACT" in normalized || "HUEVO" in normalized || "QUESO" in normalized -> LACTEOS_HUEVOS
                "PAN" in normalized || "BOLL" in normalized -> PANADERIA_BOLLERIA
                "DESP" in normalized || "PASTA" in normalized || "ARROZ" in normalized -> DESPENSA_PASTA
                "PLATO" in normalized || "CONGEL" in normalized || "PIZZA" in normalized -> PLATOS_PREPARADOS
                "BEBIDA" in normalized || "AGUA" in normalized || "CERVEZA" in normalized -> BEBIDAS
                "SNACK" in normalized || "DULCE" in normalized || "FRUTO" in normalized -> SNACKS_DULCES
                "HIGIENE" in normalized || "CUIDADO" in normalized -> HIGIENE_PERSONAL
                "LIMPIEZA" in normalized || "HOGAR" in normalized -> LIMPIEZA_HOGAR
                "RESTAUR" in normalized || "BAR" in normalized || "CAFE" in normalized || "TAPA" in normalized -> RESTAURACION_BARES
                "FARMAC" in normalized || "MEDIC" in normalized -> FARMACIA_SALUD
                "GASOLIN" in normalized || "COMBUST" in normalized || "DIESEL" in normalized || "TRANSP" in normalized -> COMBUSTIBLE_TRANSPORTE
                "DESC" in normalized || "PROMO" in normalized -> DESCUENTOS_PROMOS
                "BAZAR" in normalized || "ROPA" in normalized || "OTRO" in normalized -> BAZAR_ROPA_OTROS
                else -> DESPENSA_PASTA
            }
        }
    }
}

@Serializable
data class ReceiptItem(
    val id: Long = 0L,
    val receiptId: Long = 0L,
    val rawName: String,
    val normalizedName: String,
    val category: ExpenseCategory,
    val subcategory: String = category.defaultSubcategory,
    val quantity: Double = 1.0,
    val unit: String = "ud",
    val unitPrice: Double? = null,
    val discount: Double = 0.0,
    val totalPrice: Double,
    val ivaPercent: Double? = null
)

@Serializable
data class Receipt(
    val id: Long = 0L,
    val imagePath: String = "",
    val imageSha256: String = "",
    val merchantName: String,
    val storeBranch: String = "",
    val storeAddress: String = "",
    val city: String = "Valencia",
    val receiptType: ReceiptType = ReceiptType.SUPERMERCADO,
    val dateIso: String = "", // YYYY-MM-DD
    val timeStr: String = "", // HH:mm
    val paymentMethod: String = "",
    val subtotal: Double? = null,
    val taxTotal: Double? = null,
    val discountTotal: Double = 0.0,
    val total: Double = 0.0,
    val currency: String = "EUR",
    val rawOcrText: String = "",
    val analysisEngine: String = "ocr-heuristico",
    val needsReview: Boolean = false,
    val discrepancyAmount: Double = 0.0,
    val drivePhotoFileId: String? = null,
    val drivePhotoLink: String? = null,
    val isSharedHousehold: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val syncUid: String = "",
    val updatedAt: Long = createdAt,
    val items: List<ReceiptItem> = emptyList()
) {
    val resolvedSyncUid: String
        get() = syncUid.ifBlank {
            if (imageSha256.isNotBlank()) "sha256:$imageSha256" else "manual:$id:$createdAt"
        }
    val itemsSum: Double
        get() = items.sumOf { it.totalPrice }

    val monthKey: String
        get() = if (dateIso.length >= 7) dateIso.substring(0, 7) else "Sin fecha"

    val isAnalyzedByAi: Boolean
        get() = analysisEngine.endsWith("-texto") || analysisEngine.endsWith("-vision")

    val isPendingAiAnalysis: Boolean
        get() = !isAnalyzedByAi && analysisEngine != "manual"

    val fullLocationLabel: String
        get() {
            val parts = mutableListOf<String>()
            val branch = storeBranch.trim()
            val addr = storeAddress.trim()
            val c = city.trim()
            if (branch.isNotBlank() && (addr.isBlank() || (!addr.contains(branch, ignoreCase = true) && !branch.contains(addr, ignoreCase = true)))) {
                parts += branch
            }
            if (addr.isNotBlank()) {
                parts += addr
            }
            if (c.isNotBlank() && parts.none { it.contains(c, ignoreCase = true) }) {
                parts += c
            }
            return parts.joinToString(" · ")
        }
}

@Serializable
data class CategoryRule(
    val normalizedPattern: String,
    val category: ExpenseCategory,
    val subcategory: String = category.defaultSubcategory,
    val displayName: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

enum class AnalysisMode(val displayName: String, val description: String) {
    HYBRID_SMART(
        "Híbrido en Cascada (Recomendado)",
        "Capa 1 ML Kit (~0,2s) → Capa 2 PaddleOCR v5 integrado si hay dudas → Capa 3/4 IA local si hace falta"
    ),
    OCR_PLUS_LLM_TEXT(
        "OCR + IA Texto (Más rápido)",
        "Usa ML Kit para leer el texto y el modelo local para estructurar y categorizar"
    ),
    VISION_PLUS_OCR(
        "Visión Multimodal + OCR",
        "Envía la imagen y el OCR al modelo multimodal (más preciso en tickets arrugados)"
    )
}

enum class AcceleratorPreference(val displayName: String) {
    AUTO("Automático (NPU → GPU FP16 → CPU)"),
    GPU("GPU (FP16 OpenCL/Vulkan)"),
    CPU("CPU (4 núcleos big XNNPACK)")
}

enum class AiEngineRuntime(val label: String) {
    LITERT_LM("LiteRT-LM"),
    LLAMA_CPP("llama.cpp KleidiAI")
}

data class AiModelSpec(
    val id: String,
    val displayName: String,
    val badge: String,
    val description: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val ramEstimateGb: Float,
    val supportsVision: Boolean,
    val isRecommended: Boolean = false,
    val runtime: AiEngineRuntime = AiEngineRuntime.LITERT_LM,
    val legacyFileNames: List<String> = emptyList()
) {
    val sizeGbLabel: String
        get() = String.format(java.util.Locale.US, "%.2f GB", expectedSizeBytes / 1_000_000_000.0)
}

object AiModelCatalog {
    val models: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "qwen-3.5-4b",
            displayName = "Qwen 3.5 4B (Texto INT4)",
            badge = "Recomendado · Mejor precisión",
            description = "Exportación LiteRT-LM 0.20 (GPU composite). Mejor comprensión en español y extracción JSON sobre tickets reales con Doble OCR espacial.",
            fileName = "Qwen3.5-4B_mixed_int4_gpu_composite_v0200.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-4B/resolve/main/Qwen3.5-4B_mixed_int4_gpu_composite_v0200.litertlm",
            expectedSizeBytes = 2_698_231_808L,
            ramEstimateGb = 3.0f,
            supportsVision = false,
            isRecommended = true,
            legacyFileNames = listOf("Qwen3.5-4B_mixed_int4.litertlm")
        ),
        AiModelSpec(
            id = "gemma-4-e4b",
            displayName = "Gemma 4 E4B (Multimodal)",
            badge = "Multimodal · Visión + Texto",
            description = "Modelo oficial de Google con visión + texto en formato LiteRT-LM. Útil si quieres enviar la foto directamente en tickets muy arrugados.",
            fileName = "gemma-4-E4B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
            expectedSizeBytes = 3_659_530_240L,
            ramEstimateGb = 3.5f,
            supportsVision = true
        ),
        AiModelSpec(
            id = "gemma-4-e2b",
            displayName = "Gemma 4 E2B (Ligero Multimodal)",
            badge = "Ligero · Visión + Texto",
            description = "Versión compacta de Gemma 4 con soporte de imagen y respuesta más rápida.",
            fileName = "gemma-4-E2B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            expectedSizeBytes = 2_588_147_712L,
            ramEstimateGb = 2.6f,
            supportsVision = true
        ),
        AiModelSpec(
            id = "qwen-3.5-2b-vl",
            displayName = "Qwen 3.5 2B VL (Visión INT8)",
            badge = "Alternativa Visión",
            description = "Modelo compacto Qwen multimodal con torre de visión integrada.",
            fileName = "Qwen3.5-2B-VL_int8.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-2B/resolve/main/Qwen3.5-2B-VL_int8.litertlm",
            expectedSizeBytes = 3_152_429_056L,
            ramEstimateGb = 3.2f,
            supportsVision = true
        ),
        AiModelSpec(
            id = "qwen-3.5-4b-gguf",
            displayName = "Qwen 3.5 4B (GGUF · KleidiAI)",
            badge = "Motor C++ Nativo · Turbo",
            description = "Formato GGUF Q4_0 optimizado para ARM KleidiAI i8mm + Zero-Prefill KV-Cache nativo en llama.cpp. Sin pérdida de precisión y ultra ágil en CPU ARM64.",
            fileName = "Qwen3.5-4B-Q4_0.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/main/Qwen3.5-4B-Q4_0.gguf",
            expectedSizeBytes = 2_583_221_408L,
            ramEstimateGb = 3.1f,
            supportsVision = false,
            runtime = AiEngineRuntime.LLAMA_CPP
        ),
        AiModelSpec(
            id = "gemma-4-e4b-gguf",
            displayName = "Gemma 4 E4B (GGUF · KleidiAI)",
            badge = "Motor C++ Nativo · Speculative",
            description = "Gemma 4 E4B en formato GGUF Q4_0 para llama.cpp + ARM KleidiAI i8mm + Zero-Prefill KV-Cache + Prompt-Lookup Speculative Decoding exacto.",
            fileName = "gemma-4-E4B-it-Q4_0.gguf",
            downloadUrl = "https://huggingface.co/unsloth/gemma-4-E4B-it-GGUF/resolve/main/gemma-4-E4B-it-Q4_0.gguf",
            expectedSizeBytes = 4_836_002_944L,
            ramEstimateGb = 4.9f,
            supportsVision = false,
            runtime = AiEngineRuntime.LLAMA_CPP
        ),
        AiModelSpec(
            id = "centimo-bitnet-2b-gguf",
            displayName = "Centimo-BitNet-2B v2.0 (Ternario 1.58-bit)",
            badge = "Ternario 1.58-bit · 0.82 GB",
            description = "Modelo ternario nativo 1.58-bit entrenado para tickets españoles (SN-TLoRA + IA-GBNF + kernel ARMv8.0-A TQ2_0 SMLAL). Funciona incluso en móviles de 3 GB de RAM.",
            fileName = "Centimo-BitNet-1.58b-2B-ES-Receipts-v2.0-TQ2_0.gguf",
            downloadUrl = "https://huggingface.co/RHerAle/Centimo-BitNet-1.58b-2B-ES-Receipts-v2.0/resolve/main/Centimo-BitNet-1.58b-2B-ES-Receipts-v2.0-TQ2_0.gguf",
            expectedSizeBytes = 816_236_992L,
            ramEstimateGb = 1.0f,
            supportsVision = false,
            runtime = AiEngineRuntime.LLAMA_CPP,
            legacyFileNames = listOf(
                "Centimo-BitNet-2B.gguf",
                "Centimo-BitNet-2B-v2.gguf",
                "bitnet-2b-centimo-v19-tq2_0.gguf"
            )
        )
    )

    fun byId(id: String?): AiModelSpec =
        models.firstOrNull { it.id == id } ?: models.first()
}

data class DownloadState(
    val modelId: String? = null,
    val isDownloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedMbps: Double = 0.0,
    val error: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class BatchProgress(
    val isRunning: Boolean = false,
    val title: String = "",
    val current: Int = 0,
    val total: Int = 0,
    val importedCount: Int = 0,
    val skippedDuplicates: Int = 0,
    val reviewNeededCount: Int = 0,
    val failedCount: Int = 0,
    val currentLabel: String = "",
    val engineStatusLabel: String = "",
    val completedMessage: String? = null
)

data class SyncProgress(
    val isSyncing: Boolean = false,
    val stepLabel: String = "",
    val current: Int = 0,
    val total: Int = 0,
    val error: String? = null,
    val completedMessage: String? = null,
    val authExpired: Boolean = false
)
