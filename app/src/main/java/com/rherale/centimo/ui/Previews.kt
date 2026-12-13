package com.rherale.centimo.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.domain.AdditiveFinding
import com.rherale.centimo.domain.AdditiveRiskLevel
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.BudgetPace
import com.rherale.centimo.domain.BudgetProgressItem
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.DownloadState
import com.rherale.centimo.domain.DuplicateReceiptMatch
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.HealthierAlternative
import com.rherale.centimo.domain.MatchConfidence
import com.rherale.centimo.domain.MonthlyBudgetSummary
import com.rherale.centimo.domain.NutrimentsPer100g
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.NutritionSyncProgress
import com.rherale.centimo.domain.PendingDuplicateConfirmation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.nutrition.DietAnalyzer
import com.rherale.centimo.ui.components.DuplicateReceiptDialogContent
import com.rherale.centimo.ui.screens.AnalyticsScreen
import com.rherale.centimo.ui.screens.DashboardScreen
import com.rherale.centimo.ui.screens.NutritionScreen
import com.rherale.centimo.ui.screens.ReceiptDetailScreen
import com.rherale.centimo.ui.screens.ReceiptsScreen
import com.rherale.centimo.ui.screens.SettingsAiDriveScreen
import com.rherale.centimo.ui.screens.ShoppingListScreen
import com.rherale.centimo.ui.theme.CentimoTheme
import com.rherale.centimo.update.UpdateUiState

object SamplePreviewData {
    val sampleReceipts: List<Receipt> = listOf(
        Receipt(
            id = 1L,
            merchantName = "Consum",
            storeBranch = "447 - V.Serpis",
            storeAddress = "C/ Serpis (Tienda 447)",
            city = "Valencia",
            receiptType = ReceiptType.SUPERMERCADO,
            dateIso = "2026-12-12",
            timeStr = "15:16",
            paymentMethod = "Tarjeta (Mastercard)",
            subtotal = 27.92,
            taxTotal = 2.25,
            total = 30.17,
            analysisEngine = "gemma-4-e4b-texto",
            drivePhotoFileId = "drive_1",
            drivePhotoLink = "https://drive.google.com/file/d/sample1/view",
            items = listOf(
                ReceiptItem(1L, 1L, "PIÑA NAT. RODAJAS", "Piña natural en rodajas", ExpenseCategory.FRUTAS_VERDURAS, "Fruta y verdura fresca", 1.0, "ud", 3.33, 0.0, 3.33, 4.0),
                ReceiptItem(2L, 1L, "ALCACHOFA TROZ.CON", "Alcachofa troceada Consum", ExpenseCategory.FRUTAS_VERDURAS, "Fruta y verdura fresca", 1.0, "ud", 2.65, 0.0, 2.65, 4.0),
                ReceiptItem(3L, 1L, "ARROZ PRECOC.CONS", "Arroz precocido Consum", ExpenseCategory.DESPENSA_PASTA, "Despensa y salsas", 1.0, "ud", 2.00, 0.0, 2.00, 10.0),
                ReceiptItem(4L, 1L, "SALT.CAMPESTRE CON", "Salteado campestre Consum", ExpenseCategory.PLATOS_PREPARADOS, "Platos preparados", 2.0, "ud", 1.95, 0.0, 3.90, 10.0),
                ReceiptItem(5L, 1L, "PAN DE QUESO 253G M", "Pan de queso 253g", ExpenseCategory.PANADERIA_BOLLERIA, "Panadería y horno", 1.0, "ud", 3.29, 0.0, 3.29, 10.0),
                ReceiptItem(6L, 1L, "PIZZA BARBACOA CONS", "Pizza barbacoa Consum", ExpenseCategory.PLATOS_PREPARADOS, "Platos preparados", 1.0, "ud", 2.50, 0.0, 2.50, 10.0),
                ReceiptItem(7L, 1L, "SALSA SOJA CONSUM", "Salsa de soja Consum", ExpenseCategory.DESPENSA_PASTA, "Despensa y salsas", 1.0, "ud", 1.20, 0.0, 1.20, 10.0),
                ReceiptItem(8L, 1L, "AGUA CONSUM 1,5L", "Agua mineral Consum 1,5L", ExpenseCategory.BEBIDAS, "Agua y bebidas", 6.0, "ud", 0.27, 0.0, 1.62, 10.0),
                ReceiptItem(9L, 1L, "SAL LAVAV.DELTASAL.2", "Sal lavavajillas 2 kg", ExpenseCategory.LIMPIEZA_HOGAR, "Limpieza y consumibles", 1.0, "ud", 1.19, 0.0, 1.19, 21.0),
                ReceiptItem(10L, 1L, "SALTEAR Y LISTO", "Saltear y listo verduras", ExpenseCategory.PLATOS_PREPARADOS, "Platos preparados", 1.0, "ud", 2.99, 0.0, 2.99, 10.0),
                ReceiptItem(11L, 1L, "PRE SIN CAS.PIEL", "Preparado sin cáscara ni piel", ExpenseCategory.FRUTAS_VERDURAS, "Fruta y verdura fresca", 1.0, "ud", 5.50, 0.0, 5.50, 4.0)
            )
        ),
        Receipt(
            id = 2L,
            merchantName = "Mercadona",
            storeBranch = "Av. Blasco Ibáñez, 81",
            storeAddress = "Av. Blasco Ibáñez, 81, 46021",
            city = "Valencia",
            receiptType = ReceiptType.SUPERMERCADO,
            dateIso = "2026-11-13",
            timeStr = "21:00",
            paymentMethod = "Tarjeta",
            total = 6.65,
            analysisEngine = "gemma-4-e4b-texto",
            drivePhotoFileId = "drive_2",
            items = listOf(
                ReceiptItem(12L, 2L, "PAPEL HIGIÉNICO 4 CA", "Papel higiénico 4 capas", ExpenseCategory.HIGIENE_PERSONAL, "Cuidado personal", 1.0, "ud", 3.70, 0.0, 3.70, 21.0),
                ReceiptItem(13L, 2L, "ROLLO COCINA GIGANTE", "Rollo cocina gigante", ExpenseCategory.LIMPIEZA_HOGAR, "Limpieza y consumibles", 1.0, "ud", 2.95, 0.0, 2.95, 21.0)
            )
        ),
        Receipt(
            id = 3L,
            merchantName = "Carnes Varea",
            storeBranch = "C/ Explorador Andrés, 39",
            storeAddress = "C/ Explorador Andrés, 39",
            city = "Valencia",
            receiptType = ReceiptType.CARNICERIA_MERCADO,
            dateIso = "2026-11-12",
            timeStr = "20:12",
            paymentMethod = "Bono Comercio",
            total = 28.80,
            analysisEngine = "gemma-4-e4b-vision",
            items = listOf(
                ReceiptItem(14L, 3L, "ENTRECOT VACA MADU", "Entrecot de vaca madurada", ExpenseCategory.CARNICERIA_PESCADERIA, "Carne y pescado", 0.30, "kg", 47.85, 0.0, 14.36, 10.0),
                ReceiptItem(15L, 3L, "CACHOPO", "Cachopo artesano", ExpenseCategory.CARNICERIA_PESCADERIA, "Carne y pescado", 0.45, "kg", 26.85, 0.0, 12.22, 10.0),
                ReceiptItem(16L, 3L, "BURGER M. LA PICAN", "Hamburguesa La Picante", ExpenseCategory.CARNICERIA_PESCADERIA, "Carne y pescado", 0.12, "kg", 18.35, 0.0, 2.22, 10.0)
            )
        ),
        Receipt(
            id = 4L,
            merchantName = "Lidl",
            storeBranch = "Avd. Puerto, 189",
            storeAddress = "Avd. Puerto, 189, 46022",
            city = "Valencia",
            receiptType = ReceiptType.SUPERMERCADO,
            dateIso = "2026-09-13",
            timeStr = "14:28",
            paymentMethod = "Tarjeta (Mastercard)",
            discountTotal = 1.17,
            total = 23.94,
            analysisEngine = "gemma-4-e4b-texto",
            needsReview = true,
            discrepancyAmount = 0.05,
            items = listOf(
                ReceiptItem(17L, 4L, "ALMENDRA NATURAL", "Almendra natural", ExpenseCategory.SNACKS_DULCES, "Frutos secos y dulces", 1.0, "ud", 2.25, 0.40, 2.25, 4.0),
                ReceiptItem(18L, 4L, "MIX DE FRUTOS SECOS", "Mix de frutos secos", ExpenseCategory.SNACKS_DULCES, "Frutos secos y dulces", 1.0, "ud", 4.99, 0.0, 4.99, 10.0),
                ReceiptItem(19L, 4L, "AGUA MINERAL NATURAL", "Agua mineral natural", ExpenseCategory.BEBIDAS, "Agua y bebidas", 2.0, "ud", 1.56, 0.0, 3.12, 10.0),
                ReceiptItem(20L, 4L, "PECHUGA ENTERA FAMI.", "Pechuga de pollo entera familiar", ExpenseCategory.CARNICERIA_PESCADERIA, "Carne y pescado", 0.906, "kg", 6.19, 0.0, 5.61, 10.0),
                ReceiptItem(21L, 4L, "FILETE LOMO MUY JUG.", "Filete de lomo de cerdo", ExpenseCategory.CARNICERIA_PESCADERIA, "Carne y pescado", 0.660, "kg", 7.46, 0.0, 4.92, 10.0),
                ReceiptItem(22L, 4L, "PROMO LIDL PLUS", "Descuento Lidl Plus", ExpenseCategory.DESCUENTOS_PROMOS, "Descuentos", 1.0, "ud", -1.17, 1.17, -1.17, null)
            )
        ),
        Receipt(
            id = 5L,
            merchantName = "Carrefour Express",
            storeBranch = "C/ Ramón Llull, 19",
            storeAddress = "C/ Ramón Llull, 19",
            city = "Valencia",
            receiptType = ReceiptType.SUPERMERCADO,
            dateIso = "2026-09-06",
            timeStr = "20:53",
            paymentMethod = "Tarjeta",
            total = 3.09,
            analysisEngine = "ocr-heuristico",
            items = listOf(
                ReceiptItem(23L, 5L, "AGUA 1,5L", "Agua mineral natural", ExpenseCategory.BEBIDAS, "Agua y bebidas", 2.0, "ud", 0.48, 0.0, 0.96, 10.0),
                ReceiptItem(24L, 5L, "BOREK QUESO", "Borek de queso", ExpenseCategory.PANADERIA_BOLLERIA, "Panadería y horno", 2.0, "ud", 0.99, 0.0, 1.98, 10.0),
                ReceiptItem(25L, 5L, "BOLSA 48X60CM", "Bolsa compra", ExpenseCategory.LIMPIEZA_HOGAR, "Limpieza y consumibles", 1.0, "ud", 0.15, 0.0, 0.15, 21.0)
            )
        )
    )

    val sampleNutritionByKey: Map<String, ProductNutrition> = mapOf(
        NutritionKeys.matchKey("Consum", "Pizza barbacoa Consum") to ProductNutrition(
            matchKey = NutritionKeys.matchKey("Consum", "Pizza barbacoa Consum"),
            barcode = "8414807525581",
            matchedProductName = "Pizza barbacoa Consum",
            matchedBrand = "Consum",
            nutriScoreGrade = "D",
            nutriScoreNumeric = 11,
            novaGroup = 4,
            healthScore = 24,
            additives = listOf(
                AdditiveFinding("E250", "Nitrito sódico", AdditiveRiskLevel.HIGH, "Conservante en cárnicos; precursor de nitrosaminas."),
                AdditiveFinding("E450", "Difosfatos", AdditiveRiskLevel.MODERATE, "Fosfatos añadidos muy frecuentes en ultraprocesados.")
            ),
            nutriments = NutrimentsPer100g(energyKcal = 247.0, proteinsG = 11.2, saturatedFatG = 3.8, sugarsG = 3.4, saltG = 1.65),
            positives = listOf("Alto nivel proteico (11,2 g / 100 g)"),
            negatives = listOf("Aditivo de riesgo alto: E250 (Nitrito sódico)", "Producto ultraprocesado (NOVA 4)", "Alto en sal (1,65 g / 100 g)"),
            leafCategoryTag = "en:pizzas",
            foodGroup = DietaryFoodGroup.ULTRAPROCESADOS_DULCES,
            alternatives = listOf(
                HealthierAlternative(
                    barcode = "8420878592445",
                    name = "Pizza de pollo masa fina",
                    brand = "Palacios",
                    store = "España",
                    score = 62,
                    nutriScoreGrade = "B",
                    novaGroup = 4,
                    reasonEs = "+38 pts · Nutri-Score B"
                )
            ),
            source = NutritionSource.OFF_SEARCH,
            confidence = MatchConfidence.HIGH
        )
    )

    val sampleBudgetSummary = MonthlyBudgetSummary(
        monthKey = "2026-10",
        dayOfMonth = 15,
        daysInMonth = 31,
        totalSpentEur = 184.50,
        projectedMonthEndEur = 381.30,
        globalBudget = BudgetProgressItem(
            budgetKey = BudgetKeys.GLOBAL,
            label = "Presupuesto total",
            spentEur = 184.50,
            limitEur = 450.0,
            projectedEur = 381.30,
            pace = BudgetPace.ON_TRACK
        ),
        breakdownBudgets = listOf(
            BudgetProgressItem(
                budgetKey = BudgetKeys.forType(ReceiptType.RESTAURANTE_BAR),
                label = "🍽️ Bar / Restaurante",
                spentEur = 48.0,
                limitEur = 90.0,
                projectedEur = 99.2,
                pace = BudgetPace.TIGHT
            )
        )
    )

    val sampleShoppingList = listOf(
        ShoppingListItem(
            id = 1L,
            name = "Uva blanca sin semillas",
            category = ExpenseCategory.FRUTAS_VERDURAS,
            reason = "Reposición: compras cada ~7 días (hace 6 d)",
            source = ShoppingItemSource.RESTOCK
        ),
        ShoppingListItem(
            id = 2L,
            name = "Sardinas en aceite de oliva",
            category = ExpenseCategory.CARNICERIA_PESCADERIA,
            reason = "Nutrición: aporta Omega-3 (EPA/DHA) y Vitamina D",
            source = ShoppingItemSource.NUTRITION_GAP
        ),
        ShoppingListItem(
            id = 3L,
            name = "Garbanzos cocidos",
            category = ExpenseCategory.DESPENSA_PASTA,
            reason = "Añadido manualmente",
            source = ShoppingItemSource.MANUAL,
            isChecked = true
        )
    )

    val sampleAiCoach = AiDietCoachingReport(
        headline = "Buena base de fruta, verdura y carne fresca, con margen fácil en legumbres y pescado azul.",
        strengths = listOf("Más de la mitad de tu cesta evaluada son frescos sin procesar (NOVA 1).", "Buen aporte de vitamina C y proteína magra."),
        watchouts = listOf("La pizza barbacoa y el salteado preparado elevan sodio y aditivos (E250, fosfatos)."),
        nutrientFocus = listOf("Omega-3 (EPA/DHA) y vitamina D", "Fibra prebiótica y folatos"),
        nextShoppingSuggestions = listOf("2 latas de sardinas o salmón fresco", "1 bote de garbanzos o lentejas pardinas", "Espinacas o brócoli fresco"),
        generatedByEngine = "Gemma 4 E4B (local)"
    )
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewDashboardLight() {
    CentimoTheme(darkTheme = false) {
        DashboardScreen(
            receipts = SamplePreviewData.sampleReceipts,
            settings = AppSettings(),
            downloadedModelIds = setOf("gemma-4-e4b"),
            budgetSummary = SamplePreviewData.sampleBudgetSummary,
            shoppingPendingCount = 2,
            onOpenScanSheet = {},
            onImportZip = {},
            onExportExcel = {},
            onSyncDrive = {},
            onOpenAiSettings = {},
            onOpenCategoryAnalytics = {},
            onOpenReceipt = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewReceiptsLight() {
    CentimoTheme(darkTheme = false) {
        ReceiptsScreen(
            receipts = SamplePreviewData.sampleReceipts,
            onOpenReceipt = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewDetailLight() {
    CentimoTheme(darkTheme = false) {
        ReceiptDetailScreen(
            receipt = SamplePreviewData.sampleReceipts.first(),
            onBack = {},
            onUpdateReceipt = {},
            onUpdateItemCategory = { _, _, _, _ -> },
            onReanalyze = { _, _ -> },
            onDeleteReceipt = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewAnalyticsLight() {
    CentimoTheme(darkTheme = false) {
        AnalyticsScreen(receipts = SamplePreviewData.sampleReceipts)
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewNutritionLight() {
    CentimoTheme(darkTheme = false) {
        val report = DietAnalyzer.analyze(
            receipts = SamplePreviewData.sampleReceipts,
            nutritionByKey = SamplePreviewData.sampleNutritionByKey,
            window = DietWindow.ALL
        )
        NutritionScreen(
            report = report,
            selectedWindow = DietWindow.ALL,
            excludeSharedHousehold = true,
            nutritionLookupEnabled = true,
            syncProgress = NutritionSyncProgress(),
            aiCoachingReport = SamplePreviewData.sampleAiCoach,
            isGeneratingAiCoach = false,
            onSelectWindow = {},
            onToggleExcludeShared = {},
            onEnrichAllPending = {},
            onScanStandaloneBarcode = {},
            onGenerateAiCoaching = {},
            onOpenStapleNutrition = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewSettingsLight() {
    CentimoTheme(darkTheme = false) {
        SettingsAiDriveScreen(
            receipts = SamplePreviewData.sampleReceipts,
            categoryRules = listOf(CategoryRule("PIZZA BARBACOA", ExpenseCategory.PLATOS_PREPARADOS)),
            settings = AppSettings(driveConnected = true),
            downloadedModelIds = setOf("gemma-4-e4b"),
            downloadState = DownloadState(),
            updateUiState = UpdateUiState(),
            installedSha1 = "39:F3:46:20:D0:2C:5A:3B:77:0E:F6:7F:DA:F4:96:31:28:85:68:DA",
            onDownloadModel = {},
            onCancelDownload = {},
            onDeleteModel = {},
            onActivateModel = {},
            onImportLocalModel = {},
            onSetAnalysisMode = {},
            onSetAccelerator = {},
            onReanalyzeAllWithAi = {},
            onSaveExcelDocument = {},
            onShareExcel = {},
            onShareBackupZip = {},
            onSetDriveSyncMode = {},
            onSyncViaBridge = { _, _ -> },
            onOpenAppsScriptPortal = {},
            onConnectAndSyncDrive = {},
            onChooseGoogleAccount = {},
            onDisconnectDrive = {},
            onShowMessage = {},
            onCheckUpdates = {},
            onOpenGitHubReleases = {},
            onOpenPrivacyPolicy = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewAnalyticsPricesLight() {
    CentimoTheme(darkTheme = false) {
        AnalyticsScreen(
            receipts = SamplePreviewData.sampleReceipts,
            initialTab = 1
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 890)
@Composable
fun PreviewShoppingListLight() {
    CentimoTheme(darkTheme = false) {
        ShoppingListScreen(
            items = SamplePreviewData.sampleShoppingList,
            onBack = {},
            onGenerateSuggestions = {},
            onAddManualItem = { _, _ -> },
            onToggleItem = { _, _ -> },
            onDeleteItem = {},
            onClearChecked = {},
            onShareList = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
fun PreviewDuplicateDialogLight() {
    val sample = SamplePreviewData.sampleReceipts.first()
    CentimoTheme(darkTheme = false) {
        DuplicateReceiptDialogContent(
            pending = PendingDuplicateConfirmation(
                candidate = sample.copy(id = 0L, imageSha256 = "new_angle"),
                match = DuplicateReceiptMatch(
                    existingReceipt = sample,
                    reason = "Ya existe un ticket de Consum del 2026-12-12 a las 15:16 por 30,17 €."
                )
            ),
            step = 1
        )
    }
}
