package com.rherale.centimo.ui

import android.Manifest
import android.app.Activity
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.rherale.centimo.BuildConfig
import com.rherale.centimo.analytics.BudgetAndHabitAnalyzer
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.nutrition.DietAnalyzer
import com.rherale.centimo.ui.components.BatchProgressDialog
import com.rherale.centimo.ui.components.DuplicateReceiptDialog
import com.rherale.centimo.ui.components.NutritionSheetState
import com.rherale.centimo.ui.components.OtaUpdateDialog
import com.rherale.centimo.ui.components.ProductNutritionBottomSheet
import com.rherale.centimo.ui.components.ScanSourceBottomSheet
import com.rherale.centimo.ui.components.SyncProgressDialog
import com.rherale.centimo.ui.screens.AnalyticsScreen
import com.rherale.centimo.ui.screens.DashboardScreen
import com.rherale.centimo.ui.screens.NutritionScreen
import com.rherale.centimo.ui.screens.ReceiptDetailScreen
import com.rherale.centimo.ui.screens.ReceiptsScreen
import com.rherale.centimo.ui.screens.SettingsAiDriveScreen
import com.rherale.centimo.ui.screens.ShoppingListScreen
import java.io.File

private object Routes {
    const val DASHBOARD = "dashboard"
    const val RECEIPTS = "receipts"
    const val ANALYTICS = "analytics"
    const val NUTRITION = "nutrition"
    const val SETTINGS = "settings"
    const val DETAIL = "receipt/{id}"
    const val SHOPPING_LIST = "shopping_list"
}

@Composable
fun AppNavHost(viewModel: AppViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val receipts by viewModel.receipts.collectAsState()
    val categoryRules by viewModel.categoryRules.collectAsState()
    val nutritionByKey by viewModel.nutritionByKey.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val shoppingList by viewModel.shoppingList.collectAsState()
    val storeLocations by viewModel.storeLocations.collectAsState()
    val isGeocodingStores by viewModel.isGeocodingStores.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val downloadedModelIds by viewModel.downloadedModelIds.collectAsState()
    val downloadState by viewModel.downloadState.collectAsState()
    val batchProgress by viewModel.batchProgress.collectAsState()
    val syncProgress by viewModel.syncProgress.collectAsState()
    val nutritionSyncProgress by viewModel.nutritionSyncProgress.collectAsState()
    val selectedDietWindow by viewModel.selectedDietWindow.collectAsState()
    val aiCoachingReport by viewModel.aiCoachingReport.collectAsState()
    val isGeneratingDietCoach by viewModel.isGeneratingDietCoach.collectAsState()
    val activeNutritionSheet by viewModel.activeNutritionSheet.collectAsState()
    val updateUiState by viewModel.updateUiState.collectAsState()
    val pendingDuplicateConfirmation by viewModel.pendingDuplicateConfirmation.collectAsState()
    val cachedDrivePhotos by viewModel.cachedDrivePhotos.collectAsState()
    val loadingDrivePhotoReceiptId by viewModel.loadingDrivePhotoReceiptId.collectAsState()
    val benchmarkState by viewModel.benchmarkState.collectAsState()
    val isAnalyzingSingle by viewModel.isAnalyzingSingle.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    val shoppingPendingCount = remember(shoppingList) { shoppingList.count { !it.isChecked } }

    val monthlyBudgetSummary = remember(receipts, budgets) {
        BudgetAndHabitAnalyzer.analyzeMonth(receipts, budgets)
    }

    val dashboardNutritionReport = remember(receipts, nutritionByKey, settings.excludeSharedReceiptsInDiet) {
        DietAnalyzer.analyze(
            receipts = receipts,
            nutritionByKey = nutritionByKey,
            window = DietWindow.DAYS_30,
            excludeSharedHousehold = settings.excludeSharedReceiptsInDiet
        )
    }

    val activeDietReport = remember(receipts, nutritionByKey, selectedDietWindow, settings.excludeSharedReceiptsInDiet) {
        DietAnalyzer.analyze(
            receipts = receipts,
            nutritionByKey = nutritionByKey,
            window = selectedDietWindow,
            excludeSharedHousehold = settings.excludeSharedReceiptsInDiet
        )
    }

    LaunchedEffect(activeDietReport.basketHash, activeDietReport.window, settings.excludeSharedReceiptsInDiet) {
        viewModel.loadCachedDietInsight(activeDietReport)
    }

    fun launchBarcodeScanner(bindTarget: NutritionSheetState?) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue?.trim()
                if (!raw.isNullOrBlank()) {
                    viewModel.onBarcodeScanned(raw, bindTarget)
                }
            }
            .addOnFailureListener { err ->
                viewModel.showToastMessage("No se pudo abrir el escáner EAN: ${err.message ?: "Google Play Services"}")
            }
    }

    var showScanSheet by remember { mutableStateOf(false) }
    var pendingModelImportSpec by remember { mutableStateOf<AiModelSpec?>(null) }
    var cameraCaptureUri by remember { mutableStateOf<Uri?>(null) }

    // Launchers
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importMultipleImageUris(uris)
    }

    val zipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importZipUri(uri)
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importPdfUri(uri)
    }

    val localModelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingModelImportSpec
        pendingModelImportSpec = null
        if (uri != null && target != null) {
            viewModel.importLocalModel(uri, target)
        }
    }

    val createExcelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) viewModel.exportExcelToUri(uri)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = cameraCaptureUri
        if (success && uri != null) {
            viewModel.scanSingleImageUri(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempCameraUri(context)
            cameraCaptureUri = uri
            takePictureLauncher.launch(uri)
        }
    }

    val mlKitScannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pages = scanResult?.pages
            if (!pages.isNullOrEmpty()) {
                val uris = pages.map { it.imageUri }
                if (uris.size == 1) viewModel.scanSingleImageUri(uris.first())
                else viewModel.importMultipleImageUris(uris)
            }
        }
    }

    val driveResolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val act = context as? Activity
        if (act != null) {
            viewModel.handleDriveResolutionResult(act, result.resultCode, result.data)
        }
    }

    val accountPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val act = context as? Activity
        if (result.resultCode == Activity.RESULT_OK && act != null) {
            viewModel.onGoogleAccountSelected(act, result.data)
        }
    }

    fun launchCameraScan() {
        val activity = context as? Activity
        if (activity != null) {
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(5)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            GmsDocumentScanning.getClient(options)
                .getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    mlKitScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                }
                .addOnFailureListener {
                    // Fallback directo a cámara del sistema si el escáner Play Services no está disponible
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        val uri = createTempCameraUri(context)
                        cameraCaptureUri = uri
                        takePictureLauncher.launch(uri)
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareIntentEvents.collect { intent ->
            context.startActivity(intent)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigateToReceiptEvents.collect { id ->
            navController.navigate("receipt/$id")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.checkForUpdates(manual = false)
    }

    LaunchedEffect(Unit) {
        viewModel.driveResolutionEvents.collect { sender: IntentSender ->
            driveResolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    LaunchedEffect(Unit) {
        viewModel.pendingQuickScanEvents.collect {
            launchCameraScan()
        }
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomChrome = currentRoute in setOf(
        Routes.DASHBOARD,
        Routes.RECEIPTS,
        Routes.ANALYTICS,
        Routes.NUTRITION,
        Routes.SETTINGS
    )

    val showScanFab = currentRoute in setOf(
        Routes.DASHBOARD,
        Routes.RECEIPTS,
        Routes.ANALYTICS
    )

    fun navigateTopLevel(route: String) {
        if (currentRoute == route) return
        if (route == Routes.DASHBOARD) {
            val popped = navController.popBackStack(Routes.DASHBOARD, inclusive = false)
            if (!popped) {
                navController.navigate(Routes.DASHBOARD) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo(Routes.DASHBOARD) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (showScanFab) {
                ExtendedFloatingActionButton(
                    onClick = { showScanSheet = true },
                    icon = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
                    text = { Text("Escanear") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        bottomBar = {
            if (showBottomChrome) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.DASHBOARD,
                        onClick = { navigateTopLevel(Routes.DASHBOARD) },
                        icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                        label = { Text("Resumen", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.RECEIPTS,
                        onClick = { navigateTopLevel(Routes.RECEIPTS) },
                        icon = { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null) },
                        label = { Text("Facturas", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.ANALYTICS,
                        onClick = { navigateTopLevel(Routes.ANALYTICS) },
                        icon = { Icon(Icons.Outlined.PieChart, contentDescription = null) },
                        label = { Text("Categ.", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.NUTRITION,
                        onClick = { navigateTopLevel(Routes.NUTRITION) },
                        icon = { Icon(Icons.Outlined.Eco, contentDescription = null) },
                        label = { Text("Nutrición", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SETTINGS,
                        onClick = { navigateTopLevel(Routes.SETTINGS) },
                        icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                        label = { Text("IA/Drive", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    receipts = receipts,
                    settings = settings,
                    downloadedModelIds = downloadedModelIds,
                    nutritionSummary = dashboardNutritionReport,
                    budgetSummary = monthlyBudgetSummary,
                    shoppingPendingCount = shoppingPendingCount,
                    onOpenScanSheet = { showScanSheet = true },
                    onImportZip = { zipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                    onExportExcel = { viewModel.exportAndShareExcel() },
                    onSyncDrive = {
                        viewModel.syncDriveSmart(context as? Activity) {
                            navigateTopLevel(Routes.SETTINGS)
                        }
                    },
                    onOpenAiSettings = { navigateTopLevel(Routes.SETTINGS) },
                    onOpenCategoryAnalytics = { navigateTopLevel(Routes.ANALYTICS) },
                    onOpenNutrition = { navigateTopLevel(Routes.NUTRITION) },
                    onOpenShoppingList = { navController.navigate(Routes.SHOPPING_LIST) },
                    onSaveBudget = { k, limit -> viewModel.saveBudget(k, limit) },
                    onDeleteBudget = { k -> viewModel.deleteBudget(k) },
                    onOpenReceipt = { id -> navController.navigate("receipt/$id") }
                )
            }

            composable(Routes.RECEIPTS) {
                ReceiptsScreen(
                    receipts = receipts,
                    onOpenReceipt = { id -> navController.navigate("receipt/$id") }
                )
            }

            composable(Routes.ANALYTICS) {
                AnalyticsScreen(
                    receipts = receipts,
                    storeLocations = storeLocations,
                    isGeocodingStores = isGeocodingStores,
                    onGeocodeStores = { viewModel.geocodeAllStores() },
                    onOpenReceipt = { id -> navController.navigate("receipt/$id") }
                )
            }

            composable(Routes.NUTRITION) {
                NutritionScreen(
                    report = activeDietReport,
                    selectedWindow = selectedDietWindow,
                    excludeSharedHousehold = settings.excludeSharedReceiptsInDiet,
                    nutritionLookupEnabled = settings.nutritionLookupEnabled,
                    syncProgress = nutritionSyncProgress,
                    aiCoachingReport = aiCoachingReport,
                    isGeneratingAiCoach = isGeneratingDietCoach,
                    shoppingPendingCount = shoppingPendingCount,
                    onSelectWindow = { viewModel.setDietWindow(it) },
                    onToggleExcludeShared = { viewModel.setExcludeSharedReceiptsInDiet(it) },
                    onEnrichAllPending = { viewModel.enrichAllPendingNutrition() },
                    onScanStandaloneBarcode = { launchBarcodeScanner(null) },
                    onGenerateAiCoaching = { viewModel.generateAiDietCoaching(activeDietReport) },
                    onOpenShoppingList = { navController.navigate(Routes.SHOPPING_LIST) },
                    onOpenStapleNutrition = { viewModel.openStapleNutrition(it) }
                )
            }

            composable(Routes.SHOPPING_LIST) {
                ShoppingListScreen(
                    items = shoppingList,
                    onBack = { navController.popBackStack() },
                    onGenerateSuggestions = { viewModel.generateSmartShoppingSuggestions() },
                    onAddManualItem = { name, cat -> viewModel.addManualShoppingItem(name, cat) },
                    onToggleItem = { id, checked -> viewModel.toggleShoppingItem(id, checked) },
                    onDeleteItem = { id -> viewModel.deleteShoppingItem(id) },
                    onClearChecked = { viewModel.clearCheckedShoppingItems() },
                    onShareList = { viewModel.shareShoppingList() }
                )
            }

            composable(Routes.SETTINGS) {
                SettingsAiDriveScreen(
                    receipts = receipts,
                    categoryRules = categoryRules,
                    settings = settings,
                    downloadedModelIds = downloadedModelIds,
                    downloadState = downloadState,
                    updateUiState = updateUiState,
                    installedSha1 = viewModel.installedSha1,
                    isPaddleOcrBundled = viewModel.isPaddleOcrBundled,
                    benchmarkState = benchmarkState,
                    nutritionCacheCount = nutritionByKey.size,
                    nutritionSyncProgress = nutritionSyncProgress,
                    onSetPaddleOcrEnabled = { viewModel.setPaddleOcrEnabled(it) },
                    onRunBenchmark = { viewModel.runAiBenchmark() },
                    onApplyRecommendedSettings = { viewModel.applyRecommendedSettings() },
                    onSavePersonalRule = { pattern, displayName, cat ->
                        viewModel.savePersonalDictionaryRule(pattern, displayName, cat, applyToExisting = true)
                    },
                    onDeletePersonalRule = { viewModel.deletePersonalDictionaryRule(it) },
                    onApplyAllPersonalRules = { viewModel.applyAllPersonalRulesToExisting() },
                    onDownloadModel = { viewModel.downloadModel(it) },
                    onCancelDownload = { viewModel.cancelModelDownload() },
                    onDeleteModel = { viewModel.deleteModel(it) },
                    onActivateModel = { viewModel.setActiveModel(it) },
                    onImportLocalModel = { spec ->
                        pendingModelImportSpec = spec
                        localModelLauncher.launch(arrayOf("*/*"))
                    },
                    onSetAnalysisMode = { viewModel.setAnalysisMode(it) },
                    onSetAccelerator = { viewModel.setAccelerator(it) },
                    onCleanAndRecategorizeAll = { viewModel.cleanAndRecategorizeAllReceipts() },
                    onReanalyzePendingWithAi = { viewModel.reanalyzePendingWithActiveAi() },
                    onReanalyzeAllWithAi = { viewModel.reanalyzeAllWithActiveAi() },
                    onSetNutritionLookupEnabled = { viewModel.setNutritionLookupEnabled(it) },
                    onEnrichAllNutrition = { viewModel.enrichAllPendingNutrition() },
                    onClearNutritionCache = { viewModel.clearNutritionCache() },
                    onSaveExcelDocument = { createExcelLauncher.launch("Centimo_Gastos.xlsx") },
                    onShareExcel = { viewModel.exportAndShareExcel() },
                    onShareBackupZip = { viewModel.exportAndShareBackupZip() },
                    onRestoreBackupZip = {
                        zipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    },
                    onSetDriveSyncMode = { viewModel.setDriveSyncMode(it) },
                    onSyncViaBridge = { url, token -> viewModel.syncViaAppsScriptBridge(url, token, syncPhotos = true) },
                    onSyncViaBridgeDataOnly = { url, token -> viewModel.syncViaAppsScriptBridge(url, token, syncPhotos = false) },
                    onOpenAppsScriptPortal = { viewModel.openAppsScriptPortal() },
                    onConnectAndSyncDrive = {
                        val act = context as? Activity
                        if (act != null) viewModel.connectAndSyncDrive(act, syncPhotos = true)
                    },
                    onConnectAndSyncDriveDataOnly = {
                        val act = context as? Activity
                        if (act != null) viewModel.connectAndSyncDrive(act, syncPhotos = false)
                    },
                    onSetAutoFreeSyncedPhotos = { viewModel.setAutoFreeSyncedPhotos(it) },
                    onFreeSyncedLocalPhotos = { viewModel.freeSyncedLocalPhotos() },
                    onChooseGoogleAccount = {
                        accountPickerLauncher.launch(viewModel.buildChooseGoogleAccountIntent())
                    },
                    onDisconnectDrive = { viewModel.disconnectDrive() },
                    onShowMessage = { viewModel.showToastMessage(it) },
                    onCheckUpdates = { viewModel.checkForUpdates(manual = true) },
                    onOpenGitHubReleases = { viewModel.openGitHubReleases() },
                    onOpenPrivacyPolicy = { viewModel.openPrivacyPolicy() }
                )
            }

            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                val receipt = receipts.firstOrNull { it.id == id }
                ReceiptDetailScreen(
                    receipt = receipt,
                    nutritionByKey = nutritionByKey,
                    cachedDrivePhotoPath = receipt?.let { cachedDrivePhotos[it.id] },
                    isLoadingDrivePhoto = receipt != null && loadingDrivePhotoReceiptId == receipt.id,
                    onLoadDrivePhoto = { target -> viewModel.loadDrivePhotoForReceipt(context as? Activity, target) },
                    onOpenItemNutrition = { merchant, item ->
                        viewModel.openItemNutrition(merchant, item)
                    },
                    onShareText = { txt -> viewModel.shareText(txt, "Dividir cuenta Céntimo") },
                    onShowMessage = { msg -> viewModel.showToastMessage(msg) },
                    onBack = { navController.popBackStack() },
                    onUpdateReceipt = { viewModel.updateReceipt(it) },
                    onUpdateItemCategory = { r, idx, cat, rememberRule ->
                        viewModel.updateItemCategory(r, idx, cat, rememberRule)
                    },
                    onSavePersonalRule = { pattern, displayName, cat ->
                        viewModel.savePersonalDictionaryRule(pattern, displayName, cat, applyToExisting = true)
                    },
                    onReanalyze = { r, mode -> viewModel.reanalyzeReceipt(r, mode) },
                    onDeleteReceipt = { viewModel.deleteReceipt(it) }
                )
            }
        }
    }

    activeNutritionSheet?.let { sheetState ->
        ProductNutritionBottomSheet(
            state = sheetState,
            onDismiss = { viewModel.dismissNutritionSheet() },
            onScanBarcode = { launchBarcodeScanner(sheetState) },
            onLoadAlternatives = { viewModel.loadAlternativesForActiveSheet() },
            onRetryLookup = { viewModel.retryActiveNutritionLookup() }
        )
    }

    if (showScanSheet) {
        ScanSourceBottomSheet(
            onDismiss = { showScanSheet = false },
            onScanCamera = { launchCameraScan() },
            onPickGallery = {
                galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onImportPdf = {
                pdfLauncher.launch(arrayOf("application/pdf"))
            },
            onImportZip = {
                zipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            },
            onCreateManual = { viewModel.createManualReceipt() }
        )
    }

    BatchProgressDialog(
        progress = batchProgress,
        onDismiss = { viewModel.dismissBatchProgress() },
        onCancel = { viewModel.cancelBatchImport() },
        onSwitchToFastOcr = { viewModel.switchBatchToFastOcrOnly() }
    )

    SyncProgressDialog(
        progress = syncProgress,
        onDismiss = { viewModel.dismissSyncProgress() }
    )

    DuplicateReceiptDialog(
        pending = pendingDuplicateConfirmation,
        onDiscard = { viewModel.discardPendingDuplicate() },
        onOpenExisting = { _ -> viewModel.openExistingFromPendingDuplicate() },
        onConfirmSaveBoth = { viewModel.confirmSavePendingDuplicate() }
    )

    OtaUpdateDialog(
        state = updateUiState,
        currentVersion = BuildConfig.VERSION_NAME,
        onConfirmDownload = { viewModel.startOtaDownload(it) },
        onCancelDownload = { viewModel.cancelOtaDownload() },
        onDismiss = { viewModel.dismissUpdateDialog() },
        onOpenInstallSettings = { viewModel.openInstallPermissionSettings() },
        onRetryInstall = { viewModel.retryInstallDownloadedApk() },
        onDismissPermission = { viewModel.dismissInstallPermissionPrompt() }
    )

    if (isAnalyzingSingle) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Analizando factura") },
            text = {
                Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                        Text(
                            "Leyendo ticket con OCR espacial e IA local...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {}
        )
    }
}

private fun createTempCameraUri(context: android.content.Context): Uri {
    val camDir = File(context.cacheDir, "camera").apply { mkdirs() }
    val outFile = File(camDir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
}
