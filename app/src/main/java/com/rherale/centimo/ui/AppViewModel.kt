package com.rherale.centimo.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rherale.centimo.ai.BenchmarkUiState
import com.rherale.centimo.ai.DeviceAiBenchmark
import com.rherale.centimo.ai.LiteRtLmReceiptEngine
import com.rherale.centimo.ai.LlamaCppReceiptEngine
import com.rherale.centimo.ai.MlKitOcrEngine
import com.rherale.centimo.ai.ModelDownloadManager
import com.rherale.centimo.ai.NutritionInsightPrompts
import com.rherale.centimo.ai.PaddleOcrEngine
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.analytics.DuplicateReceiptDetector
import com.rherale.centimo.analytics.SmartShoppingListEngine
import com.rherale.centimo.analytics.StoreGeocoder
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.data.DriveSyncMode
import com.rherale.centimo.data.PdfTicketRenderer
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.data.SettingsStore
import com.rherale.centimo.data.ZipBatchImporter
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiEngineRuntime
import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.BatchProgress
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.DietWindowReport
import com.rherale.centimo.domain.DownloadState
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.NutritionSyncProgress
import com.rherale.centimo.domain.PendingDuplicateConfirmation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.domain.StapleImprovementItem
import com.rherale.centimo.widget.CentimoHomeWidgetProvider
import com.rherale.centimo.domain.SyncProgress
import com.rherale.centimo.drive.AppsScriptDriveSyncManager
import com.rherale.centimo.drive.DriveAuthOutcome
import com.rherale.centimo.drive.GoogleDriveAuthManager
import com.rherale.centimo.drive.GoogleDriveSyncManager
import com.rherale.centimo.export.LocalShareExporter
import com.rherale.centimo.nutrition.DietAnalyzer
import com.rherale.centimo.nutrition.NutritionCoordinator
import com.rherale.centimo.nutrition.OpenFoodFactsClient
import com.rherale.centimo.ui.components.NutritionSheetState
import com.rherale.centimo.update.AppUpdateManager
import com.rherale.centimo.update.ReleaseInfo
import com.rherale.centimo.update.UpdateCheckResult
import com.rherale.centimo.update.UpdateUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val db = ReceiptDatabase(application)
    private val repository = ReceiptRepository(db)
    private val settingsStore = SettingsStore(application)
    private val ocrEngine = MlKitOcrEngine()
    private val paddleOcrEngine = PaddleOcrEngine(application)
    private val aiEngine = LiteRtLmReceiptEngine(application)
    private val llamaEngine = LlamaCppReceiptEngine(application)
    val modelManager = ModelDownloadManager(application)
    private val coordinator = ReceiptAnalysisCoordinator(application, ocrEngine, aiEngine, modelManager, paddleOcrEngine, llamaEngine)
    val isPaddleOcrBundled: Boolean = paddleOcrEngine.isBundledAvailable
    private val zipImporter = ZipBatchImporter(application, coordinator, repository)
    private val shareExporter = LocalShareExporter(application)
    private val driveAuth = GoogleDriveAuthManager(application)
    private val driveSync = GoogleDriveSyncManager(repository, settingsStore, shareExporter)
    private val bridgeSync = AppsScriptDriveSyncManager(repository, settingsStore, shareExporter)
    private val updateManager = AppUpdateManager(application)
    private val offClient = OpenFoodFactsClient()
    private val nutritionCoordinator = NutritionCoordinator(repository, offClient)
    private val pdfRenderer = PdfTicketRenderer(application)
    private val storeGeocoder = StoreGeocoder(application, repository)

    val installedSha1: String = GoogleDriveAuthManager.getSigningCertSha1(application)

    val receipts: StateFlow<List<Receipt>> = repository.receipts
    val categoryRules: StateFlow<List<CategoryRule>> = repository.categoryRules
    val nutritionByKey: StateFlow<Map<String, ProductNutrition>> = repository.nutritionByKey
    val budgets: StateFlow<List<BudgetEntry>> = repository.budgets
    val shoppingList: StateFlow<List<ShoppingListItem>> = repository.shoppingList
    val storeLocations: StateFlow<Map<String, GeocodedStoreLocation>> = repository.storeLocations
    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )
    val downloadState: StateFlow<DownloadState> = modelManager.downloadState

    private val _downloadedModelIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedModelIds: StateFlow<Set<String>> = _downloadedModelIds.asStateFlow()

    private val _nutritionSyncProgress = MutableStateFlow(NutritionSyncProgress())
    val nutritionSyncProgress: StateFlow<NutritionSyncProgress> = _nutritionSyncProgress.asStateFlow()

    private val _isGeocodingStores = MutableStateFlow(false)
    val isGeocodingStores: StateFlow<Boolean> = _isGeocodingStores.asStateFlow()

    private val _pendingQuickScanEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val pendingQuickScanEvents: SharedFlow<Unit> = _pendingQuickScanEvents.asSharedFlow()

    private val _selectedDietWindow = MutableStateFlow(DietWindow.DAYS_30)
    val selectedDietWindow: StateFlow<DietWindow> = _selectedDietWindow.asStateFlow()

    private val _aiCoachingReport = MutableStateFlow<AiDietCoachingReport?>(null)
    val aiCoachingReport: StateFlow<AiDietCoachingReport?> = _aiCoachingReport.asStateFlow()

    private val _isGeneratingDietCoach = MutableStateFlow(false)
    val isGeneratingDietCoach: StateFlow<Boolean> = _isGeneratingDietCoach.asStateFlow()

    private val _activeNutritionSheet = MutableStateFlow<NutritionSheetState?>(null)
    val activeNutritionSheet: StateFlow<NutritionSheetState?> = _activeNutritionSheet.asStateFlow()

    private val _batchProgress = MutableStateFlow(BatchProgress())
    val batchProgress: StateFlow<BatchProgress> = _batchProgress.asStateFlow()

    private val _syncProgress = MutableStateFlow(SyncProgress())
    val syncProgress: StateFlow<SyncProgress> = _syncProgress.asStateFlow()

    private val _isAnalyzingSingle = MutableStateFlow(false)
    val isAnalyzingSingle: StateFlow<Boolean> = _isAnalyzingSingle.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _shareIntentEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val shareIntentEvents: SharedFlow<Intent> = _shareIntentEvents.asSharedFlow()

    private val _navigateToReceiptEvents = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val navigateToReceiptEvents: SharedFlow<Long> = _navigateToReceiptEvents.asSharedFlow()

    private val _driveResolutionEvents = MutableSharedFlow<IntentSender>(extraBufferCapacity = 2)
    val driveResolutionEvents: SharedFlow<IntentSender> = _driveResolutionEvents.asSharedFlow()

    private val _updateUiState = MutableStateFlow(UpdateUiState())
    val updateUiState: StateFlow<UpdateUiState> = _updateUiState.asStateFlow()

    private val _pendingDuplicateConfirmation = MutableStateFlow<PendingDuplicateConfirmation?>(null)
    val pendingDuplicateConfirmation: StateFlow<PendingDuplicateConfirmation?> = _pendingDuplicateConfirmation.asStateFlow()

    private val _cachedDrivePhotos = MutableStateFlow<Map<Long, String>>(emptyMap())
    val cachedDrivePhotos: StateFlow<Map<Long, String>> = _cachedDrivePhotos.asStateFlow()

    private val _loadingDrivePhotoReceiptId = MutableStateFlow<Long?>(null)
    val loadingDrivePhotoReceiptId: StateFlow<Long?> = _loadingDrivePhotoReceiptId.asStateFlow()

    private val _benchmarkState = MutableStateFlow(BenchmarkUiState())
    val benchmarkState: StateFlow<BenchmarkUiState> = _benchmarkState.asStateFlow()

    private var otaDownloadJob: Job? = null
    private var batchJob: Job? = null
    private var benchmarkJob: Job? = null
    private val batchSkipLlmFlag = AtomicBoolean(false)
    private var lastAccessToken: String? = null
    private var pendingOAuthSyncPhotos: Boolean = true
    private var pendingPhotoLoadReceipt: Receipt? = null

    init {
        val hw = runCatching { DeviceAiBenchmark.inspectHardware(application) }.getOrNull()
        if (hw != null) {
            _benchmarkState.value = BenchmarkUiState(
                hardware = hw,
                quickRecommendation = DeviceAiBenchmark.recommendModel(hw)
            )
        }
        viewModelScope.launch {
            repository.loadAll()
            refreshDownloadedModels()
            settingsStore.ensureBridgeToken()
        }
    }

    fun refreshDownloadedModels() {
        _downloadedModelIds.value = AiModelCatalog.models
            .filter { modelManager.isModelDownloaded(it) }
            .map { it.id }
            .toSet()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun dismissBatchProgress() {
        if (!_batchProgress.value.isRunning) {
            _batchProgress.value = BatchProgress()
        }
    }

    fun cancelBatchImport() {
        coordinator.cancelActiveAiInference()
        batchJob?.cancel()
        batchJob = null
        _batchProgress.value = BatchProgress()
        _statusMessage.value = "Importación cancelada."
    }

    fun switchBatchToFastOcrOnly() {
        batchSkipLlmFlag.set(true)
        val current = _batchProgress.value
        if (current.isRunning) {
            _batchProgress.value = current.copy(
                engineStatusLabel = "Cambiando a OCR rápido (próximo ticket)..."
            )
        }
    }

    fun dismissSyncProgress() {
        if (!_syncProgress.value.isSyncing) {
            _syncProgress.value = SyncProgress()
        }
    }

    fun scanSingleImageUri(uri: Uri) {
        viewModelScope.launch {
            _isAnalyzingSingle.value = true
            try {
                val (file, sha256) = coordinator.copyUriToManagedFile(uri)
                if (repository.hasSha256(sha256)) {
                    file.delete()
                    _statusMessage.value = "Esta factura ya había sido importada anteriormente."
                    return@launch
                }
                val s = settings.value
                val receipt = coordinator.analyzeImageFile(
                    imageFile = file,
                    imageSha256 = sha256,
                    activeModelId = s.activeModelId,
                    analysisMode = s.analysisMode,
                    accelerator = s.accelerator,
                    categoryRules = categoryRules.value,
                    enablePaddleOcrFallback = s.paddleOcrEnabled
                )
                val duplicateMatch = DuplicateReceiptDetector.findPotentialDuplicate(receipt, repository.receipts.value)
                if (duplicateMatch != null) {
                    _pendingDuplicateConfirmation.value = PendingDuplicateConfirmation(receipt, duplicateMatch)
                    return@launch
                }
                val newId = repository.insertReceipt(receipt)
                CentimoHomeWidgetProvider.requestUpdate(getApplication())
                _statusMessage.value = "Factura guardada: ${receipt.merchantName} (${Formatters.euro(receipt.total)})"
                _navigateToReceiptEvents.tryEmit(newId)
                if (s.nutritionLookupEnabled) {
                    viewModelScope.launch {
                        receipt.items.filter { it.category.isFoodCategory && it.totalPrice > 0.0 }.forEach { item ->
                            runCatching { nutritionCoordinator.enrichItem(receipt.merchantName, item, allowNetwork = true) }
                        }
                        CentimoHomeWidgetProvider.requestUpdate(getApplication())
                    }
                }
            } catch (t: Throwable) {
                _statusMessage.value = "Error analizando imagen: ${t.message}"
            } finally {
                _isAnalyzingSingle.value = false
            }
        }
    }

    fun importMultipleImageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            scanSingleImageUri(uris.first())
            return
        }
        batchJob?.cancel()
        batchSkipLlmFlag.set(false)
        batchJob = viewModelScope.launch {
            val total = uris.size
            var imported = 0
            var skipped = 0
            var review = 0
            var failed = 0
            val s = settings.value
            var lastEngineStatus = "Motor: ${coordinator.currentBackendLabel()}"

            uris.forEachIndexed { idx, uri ->
                _batchProgress.value = BatchProgress(
                    isRunning = true,
                    title = "Analizando fotos (${idx + 1}/$total)",
                    current = idx + 1,
                    total = total,
                    importedCount = imported,
                    skippedDuplicates = skipped,
                    reviewNeededCount = review,
                    failedCount = failed,
                    currentLabel = "Imagen ${idx + 1}",
                    engineStatusLabel = lastEngineStatus
                )
                try {
                    val t0 = System.currentTimeMillis()
                    val (file, sha256) = coordinator.copyUriToManagedFile(uri)
                    if (repository.hasSha256(sha256)) {
                        file.delete()
                        skipped++
                    } else {
                        val receipt = coordinator.analyzeImageFile(
                            imageFile = file,
                            imageSha256 = sha256,
                            activeModelId = s.activeModelId,
                            analysisMode = s.analysisMode,
                            accelerator = s.accelerator,
                            categoryRules = categoryRules.value,
                            allowVisionEscalation = false,
                            skipLlm = batchSkipLlmFlag.get(),
                            enablePaddleOcrFallback = s.paddleOcrEnabled
                        )
                        val sec = (System.currentTimeMillis() - t0) / 1000.0
                        val aiFailure = coordinator.lastAiFailureReason
                        val llmTooSlow = !batchSkipLlmFlag.get() && sec > ZipBatchImporter.BATCH_LLM_MAX_SECONDS &&
                            coordinator.lastRunEngineLabel != "OCR rápido verificado" &&
                            coordinator.lastRunEngineLabel != "OCR rápido"
                        lastEngineStatus = if (!batchSkipLlmFlag.get() && (aiFailure != null || llmTooSlow)) {
                            batchSkipLlmFlag.set(true)
                            val pauseReason = aiFailure?.take(32)
                                ?: String.format(Locale.forLanguageTag("es-ES"), "IA lenta (%.0fs)", sec)
                            "Motor: OCR rápido (IA pausada: $pauseReason)"
                        } else {
                            String.format(
                                Locale.forLanguageTag("es-ES"),
                                "Motor: %s (%.1f s/ticket)",
                                coordinator.lastRunEngineLabel,
                                sec
                            )
                        }
                        val logicalDup = DuplicateReceiptDetector.findPotentialDuplicate(receipt, repository.receipts.value)
                        if (logicalDup != null) {
                            file.delete()
                            skipped++
                        } else {
                            repository.insertReceipt(receipt)
                            imported++
                            if (receipt.needsReview) review++
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    failed++
                }
            }
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
            _batchProgress.value = BatchProgress(
                isRunning = false,
                title = "Importación completada",
                current = total,
                total = total,
                importedCount = imported,
                skippedDuplicates = skipped,
                reviewNeededCount = review,
                failedCount = failed,
                engineStatusLabel = lastEngineStatus,
                completedMessage = "$imported facturas añadidas, $skipped duplicadas, $review por revisar."
            )
        }
    }

    fun triggerQuickScanFromWidget() {
        _pendingQuickScanEvents.tryEmit(Unit)
    }

    fun importPdfUri(uri: Uri) {
        viewModelScope.launch {
            _isAnalyzingSingle.value = true
            try {
                val (jpegFile, pdfSha256) = pdfRenderer.renderPdfUriToManagedJpeg(uri)
                if (repository.hasSha256(pdfSha256)) {
                    jpegFile.delete()
                    _statusMessage.value = "Este ticket PDF ya había sido importado anteriormente."
                    return@launch
                }
                val s = settings.value
                val receipt = coordinator.analyzeImageFile(
                    imageFile = jpegFile,
                    imageSha256 = pdfSha256,
                    activeModelId = s.activeModelId,
                    analysisMode = s.analysisMode,
                    accelerator = s.accelerator,
                    categoryRules = categoryRules.value,
                    enablePaddleOcrFallback = s.paddleOcrEnabled
                )
                val duplicateMatch = DuplicateReceiptDetector.findPotentialDuplicate(receipt, repository.receipts.value)
                if (duplicateMatch != null) {
                    _pendingDuplicateConfirmation.value = PendingDuplicateConfirmation(receipt, duplicateMatch)
                    return@launch
                }
                val newId = repository.insertReceipt(receipt)
                CentimoHomeWidgetProvider.requestUpdate(getApplication())
                _statusMessage.value = "PDF importado: ${receipt.merchantName} (${Formatters.euro(receipt.total)})"
                _navigateToReceiptEvents.tryEmit(newId)
            } catch (t: Throwable) {
                _statusMessage.value = "Error leyendo ticket PDF: ${t.message}"
            } finally {
                _isAnalyzingSingle.value = false
            }
        }
    }

    fun importSharedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            val single = uris.first()
            if (pdfRenderer.isPdfUri(single)) importPdfUri(single) else scanSingleImageUri(single)
            return
        }
        batchJob?.cancel()
        batchSkipLlmFlag.set(false)
        batchJob = viewModelScope.launch {
            val total = uris.size
            var imported = 0
            var skipped = 0
            var review = 0
            var failed = 0
            val s = settings.value
            var lastEngineStatus = "Motor: ${coordinator.currentBackendLabel()}"

            uris.forEachIndexed { idx, uri ->
                _batchProgress.value = BatchProgress(
                    isRunning = true,
                    title = "Importando archivos compartidos (${idx + 1}/$total)",
                    current = idx + 1,
                    total = total,
                    importedCount = imported,
                    skippedDuplicates = skipped,
                    reviewNeededCount = review,
                    failedCount = failed,
                    currentLabel = "Archivo ${idx + 1}",
                    engineStatusLabel = lastEngineStatus
                )
                try {
                    val t0 = System.currentTimeMillis()
                    val (file, sha256) = if (pdfRenderer.isPdfUri(uri)) {
                        pdfRenderer.renderPdfUriToManagedJpeg(uri)
                    } else {
                        coordinator.copyUriToManagedFile(uri)
                    }
                    if (repository.hasSha256(sha256)) {
                        file.delete()
                        skipped++
                    } else {
                        val receipt = coordinator.analyzeImageFile(
                            imageFile = file,
                            imageSha256 = sha256,
                            activeModelId = s.activeModelId,
                            analysisMode = s.analysisMode,
                            accelerator = s.accelerator,
                            categoryRules = categoryRules.value,
                            allowVisionEscalation = false,
                            skipLlm = batchSkipLlmFlag.get(),
                            enablePaddleOcrFallback = s.paddleOcrEnabled
                        )
                        val sec = (System.currentTimeMillis() - t0) / 1000.0
                        val aiFailure = coordinator.lastAiFailureReason
                        val llmTooSlow = !batchSkipLlmFlag.get() && sec > ZipBatchImporter.BATCH_LLM_MAX_SECONDS &&
                            coordinator.lastRunEngineLabel != "OCR rápido verificado" &&
                            coordinator.lastRunEngineLabel != "OCR rápido"
                        lastEngineStatus = if (!batchSkipLlmFlag.get() && (aiFailure != null || llmTooSlow)) {
                            batchSkipLlmFlag.set(true)
                            val pauseReason = aiFailure?.take(32)
                                ?: String.format(Locale.forLanguageTag("es-ES"), "IA lenta (%.0fs)", sec)
                            "Motor: OCR rápido (IA pausada: $pauseReason)"
                        } else {
                            String.format(
                                Locale.forLanguageTag("es-ES"),
                                "Motor: %s (%.1f s/ticket)",
                                coordinator.lastRunEngineLabel,
                                sec
                            )
                        }
                        val logicalDup = DuplicateReceiptDetector.findPotentialDuplicate(receipt, repository.receipts.value)
                        if (logicalDup != null) {
                            file.delete()
                            skipped++
                        } else {
                            repository.insertReceipt(receipt)
                            imported++
                            if (receipt.needsReview) review++
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    failed++
                }
            }
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
            _batchProgress.value = BatchProgress(
                isRunning = false,
                title = "Importación completada",
                current = total,
                total = total,
                importedCount = imported,
                skippedDuplicates = skipped,
                reviewNeededCount = review,
                failedCount = failed,
                engineStatusLabel = lastEngineStatus,
                completedMessage = "$imported facturas añadidas, $skipped duplicadas, $review por revisar."
            )
        }
    }

    fun importZipUri(uri: Uri) {
        batchJob?.cancel()
        batchSkipLlmFlag.set(false)
        batchJob = viewModelScope.launch {
            val s = settings.value
            try {
                zipImporter.importZip(
                    zipUri = uri,
                    activeModelId = s.activeModelId,
                    analysisMode = s.analysisMode,
                    accelerator = s.accelerator,
                    skipLlmFlag = batchSkipLlmFlag,
                    enablePaddleOcrFallback = s.paddleOcrEnabled
                ).collect { progress ->
                    _batchProgress.value = progress
                }
                CentimoHomeWidgetProvider.requestUpdate(getApplication())
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _batchProgress.value = BatchProgress(
                    isRunning = false,
                    title = "Error al abrir .zip",
                    completedMessage = t.message ?: "No se pudo leer el archivo .zip"
                )
            }
        }
    }

    fun createManualReceipt() {
        viewModelScope.launch {
            val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val manual = Receipt(
                merchantName = "Nuevo comercio",
                storeBranch = "",
                storeAddress = "",
                city = "Valencia",
                receiptType = ReceiptType.SUPERMERCADO,
                dateIso = today,
                timeStr = "",
                paymentMethod = "Tarjeta",
                total = 0.0,
                analysisEngine = "manual",
                needsReview = true,
                items = listOf(
                    ReceiptItem(
                        rawName = "Producto 1",
                        normalizedName = "Producto 1",
                        category = ExpenseCategory.DESPENSA_PASTA,
                        quantity = 1.0,
                        unit = "ud",
                        unitPrice = 0.0,
                        totalPrice = 0.0
                    )
                )
            )
            val id = repository.insertReceipt(manual)
            _navigateToReceiptEvents.tryEmit(id)
        }
    }

    fun updateReceipt(receipt: Receipt) {
        viewModelScope.launch {
            repository.updateReceipt(receipt)
            _statusMessage.value = "Cambios guardados"
        }
    }

    fun deleteReceipt(receipt: Receipt) {
        viewModelScope.launch {
            repository.deleteReceipt(receipt)
            _statusMessage.value = "Factura eliminada"
        }
    }

    fun updateItemCategory(
        receipt: Receipt,
        itemIndex: Int,
        newCategory: ExpenseCategory,
        rememberRule: Boolean
    ) {
        viewModelScope.launch {
            val updatedItems = receipt.items.toMutableList()
            val item = updatedItems.getOrNull(itemIndex) ?: return@launch
            updatedItems[itemIndex] = item.copy(
                category = newCategory,
                subcategory = newCategory.defaultSubcategory
            )
            repository.updateReceipt(receipt.copy(items = updatedItems))
            if (rememberRule) {
                repository.saveCategoryOverride(
                    pattern = item.normalizedName.ifBlank { item.rawName },
                    category = newCategory,
                    subcategory = newCategory.defaultSubcategory,
                    displayName = item.normalizedName,
                    applyToExisting = true
                )
                _statusMessage.value = "Regla aprendida: «${item.normalizedName}» → ${newCategory.displayName}"
            }
        }
    }

    fun savePersonalDictionaryRule(
        pattern: String,
        displayName: String,
        category: ExpenseCategory,
        applyToExisting: Boolean = true
    ) {
        val cleanPattern = pattern.trim()
        if (cleanPattern.isEmpty()) return
        viewModelScope.launch {
            val affected = repository.saveCategoryOverride(
                pattern = cleanPattern,
                category = category,
                subcategory = category.defaultSubcategory,
                displayName = displayName.trim(),
                applyToExisting = applyToExisting
            )
            _statusMessage.value = buildString {
                append("Regla guardada: «$cleanPattern» → ")
                if (displayName.isNotBlank()) append("${displayName.trim()} · ")
                append(category.displayName)
                if (affected > 0) append(" ($affected productos actualizados)")
            }
        }
    }

    fun deletePersonalDictionaryRule(pattern: String) {
        viewModelScope.launch {
            repository.deleteCategoryRule(pattern)
            _statusMessage.value = "Regla eliminada de tu diccionario."
        }
    }

    fun applyAllPersonalRulesToExisting() {
        viewModelScope.launch {
            val affected = repository.applyAllPersonalRulesToExisting()
            _statusMessage.value = if (affected > 0) {
                "Diccionario aplicado: $affected artículos actualizados en tus facturas."
            } else {
                "Todas tus facturas ya están alineadas con tu diccionario personal."
            }
        }
    }

    /**
     * Limpia y re-clasifica todas las facturas en segundos (sin LLM):
     * - Si una factura vino de PaddleOCR y conserva la foto local, la re-lee con ML Kit limpio.
     * - Elimina líneas de pago coladas ("Tarjeta bancaria", etc.), expande abreviaturas,
     *   sanea unitPrice y re-aplica el diccionario español + Mi diccionario personal.
     */
    fun cleanAndRecategorizeAllReceipts() {
        val list = receipts.value
        if (list.isEmpty()) {
            _statusMessage.value = "No hay facturas guardadas todavía."
            return
        }
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            val total = list.size
            val rules = categoryRules.value
            var updated = 0
            var removedPaymentLines = 0
            list.forEachIndexed { idx, r ->
                _batchProgress.value = BatchProgress(
                    isRunning = true,
                    title = "Limpiando facturas (${idx + 1}/$total)",
                    current = idx + 1,
                    total = total,
                    importedCount = updated,
                    currentLabel = "${r.merchantName} · ${r.dateIso}",
                    engineStatusLabel = "Motor: OCR limpio + diccionario español"
                )
                try {
                    val beforeCount = r.items.size
                    val imgFile = r.imagePath.takeIf { it.isNotBlank() }?.let { File(it) }
                    val cleaned = if (r.analysisEngine.startsWith("paddleocr") && imgFile != null && imgFile.exists()) {
                        val mlText = runCatching { ocrEngine.recognizeFile(imgFile) }.getOrDefault("")
                        if (mlText.isNotBlank()) {
                            val reparsed = SpanishDeterministicParser.parse(
                                rawOcrText = mlText,
                                imagePath = r.imagePath,
                                imageSha256 = r.imageSha256,
                                categoryRules = rules
                            )
                            if (reparsed.items.isNotEmpty()) {
                                reparsed.copy(
                                    id = r.id,
                                    syncUid = r.resolvedSyncUid,
                                    drivePhotoFileId = r.drivePhotoFileId,
                                    drivePhotoLink = r.drivePhotoLink,
                                    isSharedHousehold = r.isSharedHousehold,
                                    createdAt = r.createdAt,
                                    analysisEngine = if (!reparsed.needsReview) "ocr-verificado" else "ocr-heuristico"
                                )
                            } else {
                                SpanishDeterministicParser.cleanupAndRecategorizeReceipt(r, rules)
                            }
                        } else {
                            SpanishDeterministicParser.cleanupAndRecategorizeReceipt(r, rules)
                        }
                    } else {
                        SpanishDeterministicParser.cleanupAndRecategorizeReceipt(r, rules)
                    }
                    if (cleaned.items != r.items || cleaned.analysisEngine != r.analysisEngine) {
                        if (cleaned.items.size < beforeCount) {
                            removedPaymentLines += (beforeCount - cleaned.items.size)
                        }
                        repository.updateReceipt(cleaned)
                        updated++
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Continuar con el resto de facturas
                }
            }
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
            _batchProgress.value = BatchProgress(
                isRunning = false,
                title = "Limpieza completada",
                current = total,
                total = total,
                importedCount = updated,
                completedMessage = buildString {
                    append("$updated de $total facturas actualizadas con el diccionario mejorado")
                    if (removedPaymentLines > 0) append(" ($removedPaymentLines líneas de pago/pie eliminadas)")
                    append(".")
                }
            )
        }
    }

    fun setPaddleOcrEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setPaddleOcrEnabled(enabled)
            _statusMessage.value = if (enabled) {
                "Doble capa OCR activada (ML Kit + PaddleOCR v5 integrado)."
            } else {
                "Capa 2 PaddleOCR pausada (solo ML Kit + IA)."
            }
        }
    }

    fun runAiBenchmark() {
        if (_benchmarkState.value.isRunning) return
        benchmarkJob?.cancel()
        benchmarkJob = viewModelScope.launch {
            val cur = _benchmarkState.value
            _benchmarkState.value = cur.copy(
                isRunning = true,
                stepLabel = "Iniciando benchmark del dispositivo..."
            )
            try {
                val s = settings.value
                val report = DeviceAiBenchmark.runFullBenchmark(
                    context = getApplication(),
                    mlKitOcr = ocrEngine,
                    paddleOcr = paddleOcrEngine,
                    aiEngine = aiEngine,
                    llamaEngine = llamaEngine,
                    modelManager = modelManager,
                    activeModelId = s.activeModelId,
                    accelerator = s.accelerator,
                    onStep = { step ->
                        _benchmarkState.value = _benchmarkState.value.copy(stepLabel = step)
                    }
                )
                _benchmarkState.value = BenchmarkUiState(
                    isRunning = false,
                    stepLabel = "",
                    hardware = report.hardware,
                    quickRecommendation = report.recommendation,
                    report = report
                )
                _statusMessage.value = "Benchmark completado · Recomendado: ${report.recommendation.recommendedLabel}"
            } catch (ce: CancellationException) {
                _benchmarkState.value = _benchmarkState.value.copy(isRunning = false, stepLabel = "")
                throw ce
            } catch (t: Throwable) {
                _benchmarkState.value = _benchmarkState.value.copy(isRunning = false, stepLabel = "")
                _statusMessage.value = "Error en benchmark: ${t.message}"
            }
        }
    }

    fun applyRecommendedSettings() {
        val rec = _benchmarkState.value.report?.recommendation
            ?: _benchmarkState.value.quickRecommendation
            ?: return
        viewModelScope.launch {
            settingsStore.setAnalysisMode(rec.suggestedMode)
            settingsStore.setAccelerator(rec.suggestedAccelerator)
            settingsStore.setPaddleOcrEnabled(true)
            rec.recommendedModelId?.let { id ->
                if (id in _downloadedModelIds.value) {
                    settingsStore.setActiveModelId(id)
                }
            }
            _statusMessage.value = "Ajustes recomendados aplicados (${rec.suggestedMode.displayName}, ${rec.suggestedAccelerator.displayName})."
        }
    }

    fun discardPendingDuplicate() {
        val cur = _pendingDuplicateConfirmation.value ?: return
        _pendingDuplicateConfirmation.value = null
        val path = cur.candidate.imagePath
        if (path.isNotBlank() && repository.receipts.value.none { it.imagePath == path }) {
            runCatching { File(path).delete() }
        }
        _statusMessage.value = "Ticket duplicado descartado (no se ha contado dos veces)."
    }

    fun openExistingFromPendingDuplicate() {
        val cur = _pendingDuplicateConfirmation.value ?: return
        val existingId = cur.match.existingReceipt.id
        _pendingDuplicateConfirmation.value = null
        val path = cur.candidate.imagePath
        if (path.isNotBlank() && repository.receipts.value.none { it.imagePath == path }) {
            runCatching { File(path).delete() }
        }
        _navigateToReceiptEvents.tryEmit(existingId)
    }

    fun confirmSavePendingDuplicate() {
        val cur = _pendingDuplicateConfirmation.value ?: return
        _pendingDuplicateConfirmation.value = null
        viewModelScope.launch {
            val forcedUnique = cur.candidate.copy(
                syncUid = "dup:${UUID.randomUUID()}",
                updatedAt = System.currentTimeMillis()
            )
            val newId = repository.insertReceipt(forcedUnique)
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
            _statusMessage.value = "Guardadas ambas copias del ticket (${Formatters.euro(forcedUnique.total)})."
            _navigateToReceiptEvents.tryEmit(newId)
            if (settings.value.nutritionLookupEnabled) {
                viewModelScope.launch {
                    forcedUnique.items.filter { it.category.isFoodCategory && it.totalPrice > 0.0 }.forEach { item ->
                        runCatching { nutritionCoordinator.enrichItem(forcedUnique.merchantName, item, allowNetwork = true) }
                    }
                    CentimoHomeWidgetProvider.requestUpdate(getApplication())
                }
            }
        }
    }

    fun reanalyzeReceipt(receipt: Receipt, forceMode: AnalysisMode) {
        viewModelScope.launch {
            val resolvedImgPath = receipt.imagePath.takeIf { it.isNotBlank() && File(it).exists() }
                ?: _cachedDrivePhotos.value[receipt.id]
            val imgFile = resolvedImgPath?.let { File(it) }
            val hasFile = imgFile != null && imgFile.exists()
            if (!hasFile && (forceMode == AnalysisMode.VISION_PLUS_OCR || receipt.rawOcrText.isBlank())) {
                _statusMessage.value = if (!receipt.drivePhotoFileId.isNullOrBlank()) {
                    "Abre primero «En Drive · Ver foto» o cambia a modo IA Texto para re-analizar."
                } else {
                    "No se encontró la imagen original para re-analizar."
                }
                return@launch
            }
            _isAnalyzingSingle.value = true
            try {
                val s = settings.value
                val effectiveForceMode = if (!hasFile) AnalysisMode.OCR_PLUS_LLM_TEXT else forceMode
                val analyzed = coordinator.analyzeImageFile(
                    imageFile = imgFile ?: File(getApplication<Application>().cacheDir, "cloud_only_placeholder.jpg"),
                    imageSha256 = receipt.imageSha256,
                    activeModelId = s.activeModelId,
                    analysisMode = s.analysisMode,
                    accelerator = s.accelerator,
                    categoryRules = categoryRules.value,
                    forceMode = effectiveForceMode,
                    cachedOcrText = receipt.rawOcrText
                )
                val merged = analyzed.copy(
                    id = receipt.id,
                    imagePath = receipt.imagePath,
                    syncUid = receipt.resolvedSyncUid,
                    drivePhotoFileId = receipt.drivePhotoFileId,
                    drivePhotoLink = receipt.drivePhotoLink,
                    createdAt = receipt.createdAt
                )
                repository.updateReceipt(merged)
                val failReason = coordinator.lastAiFailureReason
                val failSuffix = if (!merged.isAnalyzedByAi && !failReason.isNullOrBlank()) {
                    " · IA: $failReason"
                } else {
                    ""
                }
                _statusMessage.value = "Re-analizada con ${merged.analysisEngine} (${merged.items.size} artículos)$failSuffix"
            } catch (t: Throwable) {
                _statusMessage.value = "Error en re-análisis: ${t.message}"
            } finally {
                _isAnalyzingSingle.value = false
            }
        }
    }

    fun reanalyzePendingWithActiveAi() {
        reanalyzeWithActiveAi(onlyPendingAi = true)
    }

    fun reanalyzeAllWithActiveAi() {
        reanalyzeWithActiveAi(onlyPendingAi = false)
    }

    private fun reanalyzeWithActiveAi(onlyPendingAi: Boolean) {
        val s = settings.value
        val spec = AiModelCatalog.byId(s.activeModelId)
        if (modelManager.downloadedFileFor(spec.id) == null) {
            _statusMessage.value = "Descarga primero ${spec.displayName} en Hugging Face para re-analizar con IA."
            return
        }
        val all = receipts.value
        if (all.isEmpty()) {
            _statusMessage.value = "No hay facturas guardadas todavía."
            return
        }
        val list = if (onlyPendingAi) all.filter { it.isPendingAiAnalysis } else all
        if (list.isEmpty()) {
            _statusMessage.value = "Todas tus facturas ya han sido analizadas con IA."
            return
        }

        batchJob?.cancel()
        batchSkipLlmFlag.set(false)
        batchJob = viewModelScope.launch {
            val total = list.size
            var updated = 0
            var review = 0
            var failed = 0
            var lastEngineStatus = "Motor: ${coordinator.currentBackendLabel()}"
            val titlePrefix = if (onlyPendingAi) "Analizando pendientes con" else "Re-analizando con"
            val rules = categoryRules.value

            var cursor = 0
            while (cursor < total) {
                // Intentar agrupar hasta 4 tickets consecutivos elegibles en UNA sola llamada (Multi-Ticket 4×)
                val multiGroup = mutableListOf<Receipt>()
                if (!batchSkipLlmFlag.get()) {
                    var totalAmb = 0
                    var probe = cursor
                    while (probe < total && multiGroup.size < 4) {
                        val cand = list[probe]
                        val canBatch = ReceiptAnalysisCoordinator.canUseTurboEnricher(cand, s.analysisMode) &&
                            !cand.analysisEngine.startsWith("paddleocr")
                        if (!canBatch) break
                        val ambCount = SpanishDeterministicParser.selectAmbiguousItemIndices(cand.items, rules).size
                        if (multiGroup.isNotEmpty() && totalAmb + ambCount > 20) break
                        multiGroup.add(cand)
                        totalAmb += ambCount
                        probe++
                    }
                }

                if (multiGroup.size >= 2) {
                    val rangeEnd = cursor + multiGroup.size
                    _batchProgress.value = BatchProgress(
                        isRunning = true,
                        title = "$titlePrefix ${spec.displayName}",
                        current = cursor + 1,
                        total = total,
                        importedCount = updated,
                        reviewNeededCount = review,
                        failedCount = failed,
                        currentLabel = "Lote ${multiGroup.size}× (${cursor + 1}–$rangeEnd de $total)",
                        engineStatusLabel = lastEngineStatus
                    )
                    val t0 = System.currentTimeMillis()
                    val enrichedBatch = try {
                        coordinator.enrichReceiptBatchWithAi(
                            receipts = multiGroup,
                            activeModelId = s.activeModelId,
                            accelerator = s.accelerator,
                            categoryRules = rules
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                    if (enrichedBatch != null && enrichedBatch.size == multiGroup.size) {
                        val secPerTicket = ((System.currentTimeMillis() - t0) / 1000.0) / multiGroup.size
                        lastEngineStatus = String.format(
                            Locale.forLanguageTag("es-ES"),
                            "Motor: %s (%.1f s/ticket)",
                            coordinator.lastRunEngineLabel,
                            secPerTicket
                        )
                        enrichedBatch.forEachIndexed { idxInGroup, analyzed ->
                            val orig = multiGroup[idxInGroup]
                            val merged = analyzed.copy(
                                id = orig.id,
                                imagePath = orig.imagePath,
                                syncUid = orig.resolvedSyncUid,
                                drivePhotoFileId = orig.drivePhotoFileId,
                                drivePhotoLink = orig.drivePhotoLink,
                                isSharedHousehold = orig.isSharedHousehold,
                                createdAt = orig.createdAt
                            )
                            repository.updateReceipt(merged)
                            updated++
                            if (merged.needsReview) review++
                        }
                        cursor += multiGroup.size
                        continue
                    }
                }

                val r = list[cursor]
                _batchProgress.value = BatchProgress(
                    isRunning = true,
                    title = "$titlePrefix ${spec.displayName}",
                    current = cursor + 1,
                    total = total,
                    importedCount = updated,
                    reviewNeededCount = review,
                    failedCount = failed,
                    currentLabel = "${r.merchantName} · ${r.dateIso}",
                    engineStatusLabel = lastEngineStatus
                )
                try {
                    val t0 = System.currentTimeMillis()
                    val imgFile = File(r.imagePath)
                    if (imgFile.exists() || r.rawOcrText.isNotBlank()) {
                        val useCachedOcr = r.rawOcrText.takeIf {
                            it.isNotBlank() && (!imgFile.exists() || !r.analysisEngine.startsWith("paddleocr"))
                        }
                        val analyzed = coordinator.analyzeImageFile(
                            imageFile = if (imgFile.exists()) imgFile else File(getApplication<Application>().cacheDir, "cloud_only_placeholder.jpg"),
                            imageSha256 = r.imageSha256,
                            activeModelId = s.activeModelId,
                            analysisMode = s.analysisMode,
                            accelerator = s.accelerator,
                            categoryRules = rules,
                            forceMode = if (!imgFile.exists()) AnalysisMode.OCR_PLUS_LLM_TEXT else null,
                            cachedOcrText = useCachedOcr,
                            bypassFastPath = !batchSkipLlmFlag.get(),
                            allowVisionEscalation = false,
                            skipLlm = batchSkipLlmFlag.get(),
                            enablePaddleOcrFallback = s.paddleOcrEnabled
                        )
                        val sec = (System.currentTimeMillis() - t0) / 1000.0
                        lastEngineStatus = String.format(
                            Locale.forLanguageTag("es-ES"),
                            "Motor: %s (%.1f s/ticket)",
                            coordinator.lastRunEngineLabel,
                            sec
                        )
                        val merged = analyzed.copy(
                            id = r.id,
                            imagePath = r.imagePath,
                            syncUid = r.resolvedSyncUid,
                            drivePhotoFileId = r.drivePhotoFileId,
                            drivePhotoLink = r.drivePhotoLink,
                            isSharedHousehold = r.isSharedHousehold,
                            createdAt = r.createdAt
                        )
                        repository.updateReceipt(merged)
                        updated++
                        if (merged.needsReview) review++
                    } else {
                        failed++
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    failed++
                }
                cursor++
            }
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
            _batchProgress.value = BatchProgress(
                isRunning = false,
                title = "Re-análisis completado",
                current = total,
                total = total,
                importedCount = updated,
                reviewNeededCount = review,
                failedCount = failed,
                engineStatusLabel = lastEngineStatus,
                completedMessage = "$updated facturas actualizadas ($review para revisar)."
            )
        }
    }

    fun downloadModel(spec: AiModelSpec) {
        viewModelScope.launch {
            val result = modelManager.downloadModel(spec)
            refreshDownloadedModels()
            result.onSuccess {
                settingsStore.setActiveModelId(spec.id)
                _statusMessage.value = "${spec.displayName} descargado y activado."
            }.onFailure { err ->
                if (err.message?.contains("cancelada", ignoreCase = true) != true) {
                    _statusMessage.value = "Error descargando modelo: ${err.message}"
                }
            }
        }
    }

    fun cancelModelDownload() {
        modelManager.cancelDownload()
    }

    fun deleteModel(spec: AiModelSpec) {
        viewModelScope.launch {
            if (settings.value.activeModelId == spec.id) {
                aiEngine.release()
                llamaEngine.release()
            }
            modelManager.deleteModel(spec)
            refreshDownloadedModels()
            _statusMessage.value = "Modelo ${spec.displayName} eliminado del almacenamiento."
        }
    }

    fun importLocalModel(uri: Uri, targetSpec: AiModelSpec) {
        viewModelScope.launch {
            _statusMessage.value = "Importando ${targetSpec.fileName}..."
            val res = modelManager.importLocalModel(uri, targetSpec)
            refreshDownloadedModels()
            res.onSuccess {
                settingsStore.setActiveModelId(targetSpec.id)
                _statusMessage.value = "${targetSpec.displayName} importado y activado."
            }.onFailure {
                _statusMessage.value = "Error importando modelo: ${it.message}"
            }
        }
    }

    fun setActiveModel(modelId: String) {
        viewModelScope.launch {
            aiEngine.release()
            llamaEngine.release()
            settingsStore.setActiveModelId(modelId)
        }
    }

    fun setAnalysisMode(mode: AnalysisMode) {
        viewModelScope.launch { settingsStore.setAnalysisMode(mode) }
    }

    fun setAccelerator(pref: AcceleratorPreference) {
        viewModelScope.launch {
            aiEngine.release()
            llamaEngine.release()
            settingsStore.setAccelerator(pref)
        }
    }

    fun exportAndShareExcel() {
        viewModelScope.launch {
            try {
                val file = shareExporter.generateExcelFile(receipts.value, repository.nutritionByKey.value)
                val intent = shareExporter.buildShareFileIntent(
                    file = file,
                    mimeType = LocalShareExporter.MIME_XLSX,
                    chooserTitle = "Guardar o compartir Excel de gastos"
                )
                _shareIntentEvents.tryEmit(intent)
            } catch (t: Throwable) {
                _statusMessage.value = "Error generando Excel: ${t.message}"
            }
        }
    }

    fun exportExcelToUri(destinationUri: Uri) {
        viewModelScope.launch {
            try {
                shareExporter.writeExcelToUri(receipts.value, destinationUri, repository.nutritionByKey.value)
                _statusMessage.value = "Excel guardado correctamente."
            } catch (t: Throwable) {
                _statusMessage.value = "Error guardando Excel: ${t.message}"
            }
        }
    }

    fun exportAndShareBackupZip() {
        viewModelScope.launch {
            try {
                val photoNames = shareExporter.buildBackupPhotoNameMap(receipts.value)
                val snapshot = repository.exportSnapshot(photoNameByUid = photoNames)
                val zipFile = shareExporter.generateBackupZip(
                    receipts = receipts.value,
                    nutritionByKey = repository.nutritionByKey.value,
                    snapshot = snapshot
                )
                val intent = shareExporter.buildShareFileIntent(
                    file = zipFile,
                    mimeType = LocalShareExporter.MIME_ZIP,
                    chooserTitle = "Guardar copia completa en Drive"
                )
                _shareIntentEvents.tryEmit(intent)
            } catch (t: Throwable) {
                _statusMessage.value = "Error creando copia .zip: ${t.message}"
            }
        }
    }

    fun setNutritionLookupEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setNutritionLookupEnabled(enabled) }
    }

    fun setExcludeSharedReceiptsInDiet(exclude: Boolean) {
        viewModelScope.launch { settingsStore.setExcludeSharedReceiptsInDiet(exclude) }
    }

    fun setDietWindow(window: DietWindow) {
        _selectedDietWindow.value = window
    }

    fun clearNutritionCache() {
        viewModelScope.launch {
            repository.clearNutritionCache()
            _aiCoachingReport.value = null
            _nutritionSyncProgress.value = NutritionSyncProgress()
            _statusMessage.value = "Caché nutricional eliminada."
        }
    }

    fun enrichAllPendingNutrition() {
        if (_nutritionSyncProgress.value.isRunning) return
        viewModelScope.launch {
            val allowNet = settings.value.nutritionLookupEnabled
            nutritionCoordinator.enrichAllPending(receipts.value, allowNetwork = allowNet).collect { p ->
                _nutritionSyncProgress.value = p
            }
        }
    }

    fun openItemNutrition(merchantName: String, item: ReceiptItem) {
        openNutritionSheet(
            merchantName = merchantName,
            productTitle = item.normalizedName,
            rawName = item.rawName,
            category = item.category
        )
    }

    fun openStapleNutrition(staple: StapleImprovementItem) {
        openNutritionSheet(
            merchantName = staple.merchantName,
            productTitle = staple.normalizedName,
            rawName = staple.normalizedName,
            category = ExpenseCategory.DESPENSA_PASTA,
            preloaded = staple.nutrition
        )
    }

    private fun openNutritionSheet(
        merchantName: String,
        productTitle: String,
        rawName: String,
        category: ExpenseCategory,
        preloaded: ProductNutrition? = null,
        forceRefresh: Boolean = false
    ) {
        val key = NutritionKeys.matchKey(merchantName, productTitle)
        val tempItem = ReceiptItem(
            rawName = rawName,
            normalizedName = productTitle,
            category = category,
            totalPrice = 1.0
        )
        val initial = if (forceRefresh) null else (preloaded ?: nutritionCoordinator.resolveInstantOffline(merchantName, tempItem))
        val allowNet = settings.value.nutritionLookupEnabled

        _activeNutritionSheet.value = NutritionSheetState(
            merchantName = merchantName,
            productTitle = productTitle,
            category = category,
            matchKey = key,
            nutrition = initial,
            isLoading = (initial == null && allowNet),
            error = if (initial == null && !allowNet) {
                "Open Food Facts está desactivado en IA y Drive. Actívalo o escanea el código de barras."
            } else null
        )

        viewModelScope.launch {
            var resolved = initial
            if (resolved == null && allowNet) {
                resolved = runCatching {
                    nutritionCoordinator.enrichItem(merchantName, tempItem, allowNetwork = true, forceRefresh = forceRefresh)
                }.getOrNull()
                _activeNutritionSheet.value = _activeNutritionSheet.value?.copy(
                    nutrition = resolved,
                    isLoading = false,
                    error = if (resolved == null) "Sin coincidencia automática en Open Food Facts. Escanea el código EAN." else null
                )
            }
            if (resolved != null && resolved.healthScore < 65 && resolved.alternatives.isEmpty() && allowNet && !resolved.leafCategoryTag.isNullOrBlank()) {
                _activeNutritionSheet.value = _activeNutritionSheet.value?.copy(isLoadingAlternatives = true)
                val updated = runCatching {
                    nutritionCoordinator.loadAlternativesInto(resolved, merchantName)
                }.getOrDefault(resolved)
                _activeNutritionSheet.value = _activeNutritionSheet.value?.copy(
                    nutrition = updated,
                    isLoadingAlternatives = false
                )
            }
        }
    }

    fun retryActiveNutritionLookup() {
        val cur = _activeNutritionSheet.value ?: return
        openNutritionSheet(
            merchantName = cur.merchantName,
            productTitle = cur.productTitle,
            rawName = cur.productTitle,
            category = cur.category,
            preloaded = null,
            forceRefresh = true
        )
    }

    fun loadAlternativesForActiveSheet() {
        val cur = _activeNutritionSheet.value ?: return
        val nut = cur.nutrition ?: return
        if (cur.isLoadingAlternatives) return
        viewModelScope.launch {
            _activeNutritionSheet.value = cur.copy(isLoadingAlternatives = true)
            val updated = runCatching {
                nutritionCoordinator.loadAlternativesInto(nut, cur.merchantName.takeIf { it.isNotBlank() })
            }.getOrDefault(nut)
            _activeNutritionSheet.value = _activeNutritionSheet.value?.copy(
                nutrition = updated,
                isLoadingAlternatives = false
            )
            if (updated.alternatives.isEmpty()) {
                _statusMessage.value = "No se encontraron alternativas con mejor Nutri-Score en esa categoría."
            }
        }
    }

    fun dismissNutritionSheet() {
        _activeNutritionSheet.value = null
    }

    fun onBarcodeScanned(barcode: String, bindTarget: NutritionSheetState?) {
        viewModelScope.launch {
            if (bindTarget != null && !bindTarget.matchKey.startsWith("BARCODE|")) {
                _activeNutritionSheet.value = bindTarget.copy(isLoading = true, error = null)
                val res = nutritionCoordinator.bindBarcodeToProduct(
                    merchantName = bindTarget.merchantName,
                    normalizedName = bindTarget.productTitle,
                    category = bindTarget.category,
                    barcode = barcode
                )
                res.onSuccess { nut ->
                    _activeNutritionSheet.value = bindTarget.copy(
                        nutrition = nut,
                        isLoading = false,
                        error = null
                    )
                    _statusMessage.value = "Código $barcode vinculado (${nut.healthScore}/100)."
                }.onFailure { err ->
                    _activeNutritionSheet.value = bindTarget.copy(
                        isLoading = false,
                        error = err.message
                    )
                }
            } else {
                _activeNutritionSheet.value = NutritionSheetState(
                    merchantName = "",
                    productTitle = "Código $barcode",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    matchKey = NutritionKeys.barcodeKey(barcode),
                    isLoading = true
                )
                val res = nutritionCoordinator.scanStandaloneBarcode(barcode)
                res.onSuccess { nut ->
                    _activeNutritionSheet.value = NutritionSheetState(
                        merchantName = nut.matchedBrand,
                        productTitle = nut.matchedProductName,
                        category = ExpenseCategory.DESPENSA_PASTA,
                        matchKey = nut.matchKey,
                        nutrition = nut,
                        isLoading = false
                    )
                }.onFailure { err ->
                    _activeNutritionSheet.value = NutritionSheetState(
                        merchantName = "",
                        productTitle = "Código $barcode",
                        category = ExpenseCategory.DESPENSA_PASTA,
                        matchKey = NutritionKeys.barcodeKey(barcode),
                        isLoading = false,
                        error = err.message
                    )
                }
            }
        }
    }

    fun loadCachedDietInsight(report: DietWindowReport) {
        viewModelScope.launch {
            val key = "${report.window.key}|${settings.value.excludeSharedReceiptsInDiet}"
            _aiCoachingReport.value = repository.getCachedDietInsight(key, report.basketHash)
        }
    }

    fun generateAiDietCoaching(report: DietWindowReport) {
        if (_isGeneratingDietCoach.value) return
        val s = settings.value
        val spec = AiModelCatalog.byId(s.activeModelId)
        val modelFile = modelManager.downloadedFileFor(spec.id)
        if (modelFile == null) {
            _statusMessage.value = "Descarga primero ${spec.displayName} en IA y Drive para el análisis IA local."
            return
        }
        viewModelScope.launch {
            _isGeneratingDietCoach.value = true
            try {
                val topMerchants = receipts.value.map { it.merchantName }.groupingBy { it }.eachCount()
                    .entries.sortedByDescending { it.value }.take(4).map { it.key }
                val prompt = NutritionInsightPrompts.buildBasketPrompt(report, topMerchants)
                val raw = if (spec.runtime == AiEngineRuntime.LLAMA_CPP) {
                    llamaEngine.generateStructuredText(
                        modelFile = modelFile,
                        spec = spec,
                        systemInstruction = NutritionInsightPrompts.SYSTEM_PROMPT,
                        userPrompt = prompt,
                        accelerator = s.accelerator
                    )
                } else {
                    aiEngine.generateStructuredText(
                        modelFile = modelFile,
                        spec = spec,
                        accelerator = s.accelerator,
                        systemPrompt = NutritionInsightPrompts.SYSTEM_PROMPT,
                        userPrompt = prompt,
                        jsonSchema = NutritionInsightPrompts.AI_DIET_JSON_SCHEMA
                    )
                }
                val parsed = NutritionInsightPrompts.parseCoachingJson(raw, "${spec.displayName} (local)")
                if (parsed != null) {
                    val periodKey = "${report.window.key}|${s.excludeSharedReceiptsInDiet}"
                    repository.saveDietInsight(periodKey, report.basketHash, parsed)
                    _aiCoachingReport.value = parsed
                } else {
                    _statusMessage.value = "El modelo local no devolvió un informe legible; prueba de nuevo."
                }
            } catch (t: Throwable) {
                _statusMessage.value = "Error generando informe nutricional: ${t.message}"
            } finally {
                _isGeneratingDietCoach.value = false
            }
        }
    }

    fun setDriveSyncMode(mode: DriveSyncMode) {
        viewModelScope.launch { settingsStore.setDriveSyncMode(mode) }
    }

    fun setAutoFreeSyncedPhotos(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoFreeSyncedPhotos(enabled) }
    }

    fun freeSyncedLocalPhotos() {
        viewModelScope.launch {
            val (count, bytes) = repository.freeSyncedLocalPhotos()
            if (count == 0) {
                _statusMessage.value = "No hay fotos locales pendientes de liberar que estén en Drive."
            } else {
                val mb = bytes / (1024.0 * 1024.0)
                _statusMessage.value = String.format(
                    Locale.forLanguageTag("es-ES"),
                    "Liberadas %d fotos (%.1f MB). Siguen guardadas en tu Drive.",
                    count,
                    mb
                )
            }
        }
    }

    fun loadDrivePhotoForReceipt(activity: Activity?, receipt: Receipt) {
        val fileId = receipt.drivePhotoFileId?.takeIf { it.isNotBlank() }
        if (fileId == null) {
            receipt.drivePhotoLink?.takeIf { it.isNotBlank() }?.let { openExternalUrl(it) }
            return
        }
        val cacheDir = File(getApplication<Application>().cacheDir, "drive_photos").apply { mkdirs() }
        val destFile = File(cacheDir, "$fileId.jpg")
        if (destFile.exists() && destFile.length() > 0L) {
            _cachedDrivePhotos.value = _cachedDrivePhotos.value + (receipt.id to destFile.absolutePath)
            return
        }

        val s = settings.value
        viewModelScope.launch {
            _loadingDrivePhotoReceiptId.value = receipt.id
            try {
                val result = if (s.driveSyncMode == DriveSyncMode.BRIDGE && s.driveBridgeUrl.isNotBlank()) {
                    bridgeSync.downloadPhotoToFile(s.driveBridgeUrl, s.driveBridgeToken, fileId, destFile)
                } else if (activity != null) {
                    val existingToken = lastAccessToken
                    if (!existingToken.isNullOrBlank()) {
                        driveSync.downloadPhotoToFile(existingToken, fileId, destFile)
                    } else {
                        val targetEmail = s.driveAccountEmail.takeIf { it.isNotBlank() }
                        when (val outcome = driveAuth.authorizeDrive(activity, targetEmail)) {
                            is DriveAuthOutcome.Authorized -> {
                                lastAccessToken = outcome.accessToken
                                driveSync.downloadPhotoToFile(outcome.accessToken, fileId, destFile)
                            }
                            is DriveAuthOutcome.NeedsResolution -> {
                                pendingPhotoLoadReceipt = receipt
                                _driveResolutionEvents.tryEmit(outcome.intentSender)
                                return@launch
                            }
                            is DriveAuthOutcome.Failed -> Result.failure(IllegalStateException(outcome.message))
                        }
                    }
                } else {
                    Result.failure(IllegalStateException("Sin sesión activa de Drive"))
                }

                result.onSuccess { downloaded ->
                    _cachedDrivePhotos.value = _cachedDrivePhotos.value + (receipt.id to downloaded.absolutePath)
                }.onFailure {
                    val link = receipt.drivePhotoLink
                    if (!link.isNullOrBlank()) {
                        openExternalUrl(link)
                    } else {
                        _statusMessage.value = "No se pudo descargar la foto desde Drive: ${it.message}"
                    }
                }
            } finally {
                if (_loadingDrivePhotoReceiptId.value == receipt.id) {
                    _loadingDrivePhotoReceiptId.value = null
                }
            }
        }
    }

    private fun openExternalUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareIntentEvents.tryEmit(intent)
    }

    fun syncViaAppsScriptBridge(url: String, token: String, syncPhotos: Boolean = true) {
        viewModelScope.launch {
            val resolvedToken = token.trim().ifBlank { settingsStore.ensureBridgeToken() }
            settingsStore.setDriveBridgeConfig(url, resolvedToken)
            bridgeSync.syncAll(url, resolvedToken, syncPhotos).collect { progress ->
                _syncProgress.value = progress
                if (!progress.isSyncing && progress.error == null) {
                    CentimoHomeWidgetProvider.requestUpdate(getApplication())
                }
            }
        }
    }

    fun openAppsScriptPortal() {
        val intent = Intent(Intent.ACTION_VIEW, AppsScriptDriveSyncManager.APPS_SCRIPT_HOME_URL.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareIntentEvents.tryEmit(intent)
    }

    fun syncDriveSmart(activity: Activity?, syncPhotos: Boolean = true, onNeedSetup: () -> Unit) {
        val s = settings.value
        if (s.driveSyncMode == DriveSyncMode.BRIDGE && s.driveBridgeUrl.isNotBlank()) {
            syncViaAppsScriptBridge(s.driveBridgeUrl, s.driveBridgeToken, syncPhotos)
        } else if (s.driveSyncMode == DriveSyncMode.OAUTH && activity != null) {
            connectAndSyncDrive(activity, syncPhotos = syncPhotos)
        } else {
            _statusMessage.value = "Configura el Puente rápido o OAuth en la pestaña IA y Drive."
            onNeedSetup()
        }
    }

    fun connectAndSyncDrive(activity: Activity, overrideEmail: String? = null, syncPhotos: Boolean = true) {
        viewModelScope.launch {
            pendingPhotoLoadReceipt = null
            pendingOAuthSyncPhotos = syncPhotos
            _syncProgress.value = SyncProgress(isSyncing = true, stepLabel = "Conectando con Google Drive...")
            val targetEmail = overrideEmail?.trim()?.takeIf { it.isNotBlank() }
                ?: settings.value.driveAccountEmail.takeIf { it.isNotBlank() }
            when (val outcome = driveAuth.authorizeDrive(activity, targetEmail)) {
                is DriveAuthOutcome.Authorized -> {
                    (outcome.accountEmail ?: targetEmail)?.let { settingsStore.setDriveAccountEmail(it) }
                    runDriveSync(activity, outcome.accessToken, syncPhotos = syncPhotos, allowAuthRetry = true)
                }
                is DriveAuthOutcome.NeedsResolution -> {
                    _syncProgress.value = SyncProgress()
                    _driveResolutionEvents.tryEmit(outcome.intentSender)
                }
                is DriveAuthOutcome.Failed -> {
                    _syncProgress.value = SyncProgress(isSyncing = false, error = outcome.message)
                }
            }
        }
    }

    fun handleDriveResolutionResult(activity: Activity, resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            when (val outcome = driveAuth.handleAuthorizationResultIntent(activity, resultCode, data)) {
                is DriveAuthOutcome.Authorized -> {
                    outcome.accountEmail?.let { settingsStore.setDriveAccountEmail(it) }
                    val photoTarget = pendingPhotoLoadReceipt
                    pendingPhotoLoadReceipt = null
                    if (photoTarget != null) {
                        lastAccessToken = outcome.accessToken
                        loadDrivePhotoForReceipt(activity, photoTarget)
                    } else {
                        runDriveSync(
                            activity,
                            outcome.accessToken,
                            syncPhotos = pendingOAuthSyncPhotos,
                            allowAuthRetry = true
                        )
                    }
                }
                is DriveAuthOutcome.NeedsResolution -> _driveResolutionEvents.tryEmit(outcome.intentSender)
                is DriveAuthOutcome.Failed -> {
                    pendingPhotoLoadReceipt = null
                    _syncProgress.value = SyncProgress(isSyncing = false, error = outcome.message)
                }
            }
        }
    }

    fun buildChooseGoogleAccountIntent(): Intent =
        driveAuth.buildChooseGoogleAccountIntent(settings.value.driveAccountEmail.takeIf { it.isNotBlank() })

    fun onGoogleAccountSelected(activity: Activity, data: Intent?) {
        val chosenEmail = driveAuth.parseChosenAccountEmail(data) ?: return
        viewModelScope.launch {
            if (!chosenEmail.equals(settings.value.driveAccountEmail, ignoreCase = true)) {
                lastAccessToken?.let { driveAuth.clearToken(it) }
                lastAccessToken = null
                settingsStore.clearDriveConnection(clearAccount = false)
                repository.clearAllDrivePhotoLinks()
                settingsStore.setDriveAccountEmail(chosenEmail)
                settingsStore.setDriveSyncMode(DriveSyncMode.OAUTH)
            }
            connectAndSyncDrive(activity, chosenEmail)
        }
    }

    fun showToastMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun disconnectDrive() {
        viewModelScope.launch {
            lastAccessToken?.let { driveAuth.clearToken(it) }
            lastAccessToken = null
            settingsStore.clearDriveConnection(clearAccount = true)
            _statusMessage.value = "Sesión de Drive desconectada en la app."
        }
    }

    private suspend fun runDriveSync(
        activity: Activity,
        accessToken: String,
        syncPhotos: Boolean = true,
        allowAuthRetry: Boolean
    ) {
        lastAccessToken = accessToken
        var needsReauth = false
        driveSync.syncAll(accessToken, syncPhotos).collect { progress ->
            if (progress.authExpired && allowAuthRetry) {
                needsReauth = true
            } else {
                _syncProgress.value = progress
                if (!progress.isSyncing && progress.error == null) {
                    CentimoHomeWidgetProvider.requestUpdate(getApplication())
                }
            }
        }
        if (needsReauth) {
            _syncProgress.value = SyncProgress(
                isSyncing = true,
                stepLabel = "Renovando sesión de Google Drive..."
            )
            driveAuth.clearToken(accessToken)
            lastAccessToken = null
            val targetEmail = settings.value.driveAccountEmail.takeIf { it.isNotBlank() }
            when (val outcome = driveAuth.authorizeDrive(activity, targetEmail)) {
                is DriveAuthOutcome.Authorized -> {
                    (outcome.accountEmail ?: targetEmail)?.let { settingsStore.setDriveAccountEmail(it) }
                    runDriveSync(activity, outcome.accessToken, syncPhotos = syncPhotos, allowAuthRetry = false)
                }
                is DriveAuthOutcome.NeedsResolution -> {
                    _syncProgress.value = SyncProgress()
                    _driveResolutionEvents.tryEmit(outcome.intentSender)
                }
                is DriveAuthOutcome.Failed -> {
                    _syncProgress.value = SyncProgress(isSyncing = false, error = outcome.message)
                }
            }
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_updateUiState.value.isChecking || _updateUiState.value.isDownloading) return
        viewModelScope.launch {
            _updateUiState.value = _updateUiState.value.copy(isChecking = true)
            when (val res = updateManager.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateUiState.value = _updateUiState.value.copy(
                        isChecking = false,
                        availableRelease = res.release
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateUiState.value = _updateUiState.value.copy(isChecking = false)
                    if (manual) {
                        _statusMessage.value = "Céntimo ya está actualizado (v${updateManager.getCurrentVersionName()})."
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updateUiState.value = _updateUiState.value.copy(isChecking = false)
                    if (manual) {
                        _statusMessage.value = "No se pudo comprobar actualizaciones: ${res.message}"
                    }
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        if (_updateUiState.value.isDownloading) return
        _updateUiState.value = _updateUiState.value.copy(
            availableRelease = null,
            needsInstallPermission = false
        )
    }

    fun dismissInstallPermissionPrompt() {
        _updateUiState.value = _updateUiState.value.copy(needsInstallPermission = false)
    }

    fun startOtaDownload(release: ReleaseInfo) {
        if (_updateUiState.value.isDownloading) return
        otaDownloadJob = viewModelScope.launch {
            _updateUiState.value = _updateUiState.value.copy(
                isDownloading = true,
                downloadPercent = 0
            )
            try {
                val apkFile = updateManager.downloadApk(release) { pct ->
                    _updateUiState.value = _updateUiState.value.copy(downloadPercent = pct)
                }
                val ctx = getApplication<Application>()
                if (updateManager.canInstallPackages(ctx)) {
                    _updateUiState.value = UpdateUiState(downloadedApkFile = apkFile)
                    _shareIntentEvents.tryEmit(updateManager.buildInstallApkIntent(ctx, apkFile))
                } else {
                    _updateUiState.value = UpdateUiState(
                        needsInstallPermission = true,
                        downloadedApkFile = apkFile
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _updateUiState.value = UpdateUiState()
                _statusMessage.value = "Descarga de actualización cancelada."
            } catch (t: Throwable) {
                _updateUiState.value = UpdateUiState()
                _statusMessage.value = "Error descargando actualización: ${t.message}"
            }
        }
    }

    fun cancelOtaDownload() {
        otaDownloadJob?.cancel()
        otaDownloadJob = null
    }

    fun openInstallPermissionSettings() {
        val ctx = getApplication<Application>()
        _shareIntentEvents.tryEmit(updateManager.buildInstallPermissionIntent(ctx))
    }

    fun retryInstallDownloadedApk() {
        val ctx = getApplication<Application>()
        val apk = _updateUiState.value.downloadedApkFile ?: return
        if (updateManager.canInstallPackages(ctx) && apk.exists()) {
            _updateUiState.value = _updateUiState.value.copy(needsInstallPermission = false)
            _shareIntentEvents.tryEmit(updateManager.buildInstallApkIntent(ctx, apk))
        }
    }

    fun openGitHubReleases() {
        val intent = Intent(Intent.ACTION_VIEW, AppUpdateManager.RELEASES_WEB_URL.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareIntentEvents.tryEmit(intent)
    }

    fun openPrivacyPolicy() {
        val intent = Intent(Intent.ACTION_VIEW, PRIVACY_POLICY_URL.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareIntentEvents.tryEmit(intent)
    }

    // --- Presupuestos, Lista inteligente, Bizum Share y Geocodificación Mapa ---

    fun saveBudget(key: String, monthlyLimitEur: Double) {
        viewModelScope.launch {
            if (monthlyLimitEur <= 0.0) {
                repository.deleteBudget(key)
            } else {
                repository.upsertBudget(key, monthlyLimitEur)
            }
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
            _statusMessage.value = "Presupuesto actualizado."
        }
    }

    fun deleteBudget(key: String) {
        viewModelScope.launch {
            repository.deleteBudget(key)
            CentimoHomeWidgetProvider.requestUpdate(getApplication())
        }
    }

    fun generateSmartShoppingSuggestions() {
        viewModelScope.launch {
            val suggestions = SmartShoppingListEngine.generateSuggestions(
                receipts = receipts.value,
                nutritionByKey = nutritionByKey.value,
                existingList = shoppingList.value,
                excludeSharedHousehold = settings.value.excludeSharedReceiptsInDiet
            )
            if (suggestions.isEmpty()) {
                _statusMessage.value = "Tu lista ya cubre todas las reposiciones y sugerencias actuales."
            } else {
                repository.insertShoppingItems(suggestions)
                _statusMessage.value = "Añadidas ${suggestions.size} sugerencias inteligentes a tu lista."
            }
        }
    }

    fun addManualShoppingItem(name: String, category: ExpenseCategory) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val inferred = SpanishDeterministicParser.categorizeProduct(clean, clean, 1.0, categoryRules.value).first
        viewModelScope.launch {
            repository.insertShoppingItems(
                listOf(
                    ShoppingListItem(
                        name = clean,
                        category = if (inferred != ExpenseCategory.DESPENSA_PASTA) inferred else category,
                        source = ShoppingItemSource.MANUAL
                    )
                )
            )
        }
    }

    fun toggleShoppingItem(id: Long, checked: Boolean) {
        viewModelScope.launch { repository.toggleShoppingItem(id, checked) }
    }

    fun deleteShoppingItem(id: Long) {
        viewModelScope.launch { repository.deleteShoppingItem(id) }
    }

    fun clearCheckedShoppingItems() {
        viewModelScope.launch { repository.clearCheckedShoppingItems() }
    }

    fun shareShoppingList() {
        val pending = shoppingList.value.filter { !it.isChecked }
        if (pending.isEmpty()) {
            _statusMessage.value = "No hay productos pendientes en tu lista de la compra."
            return
        }
        val text = buildString {
            appendLine("🛒 Lista de la compra (Céntimo)")
            pending.groupBy { it.category }.forEach { (cat, list) ->
                appendLine("\n${cat.emoji} ${cat.displayName}:")
                list.forEach { appendLine("☐ ${it.name}") }
            }
        }
        shareText(text, "Compartir lista de la compra")
    }

    fun shareText(text: String, chooserTitle: String = "Compartir resumen") {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareIntentEvents.tryEmit(chooser)
    }

    fun geocodeAllStores() {
        if (_isGeocodingStores.value) return
        viewModelScope.launch {
            _isGeocodingStores.value = true
            try {
                val count = storeGeocoder.geocodeMissingStores(receipts.value)
                _statusMessage.value = if (count > 0) {
                    "Ubicadas $count tiendas nuevas en el mapa."
                } else {
                    "Todas las direcciones disponibles ya están ubicadas."
                }
            } catch (t: Throwable) {
                _statusMessage.value = "No se pudieron geocodificar algunas tiendas: ${t.message}"
            } finally {
                _isGeocodingStores.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        viewModelScope.launch {
            aiEngine.release()
            llamaEngine.release()
            paddleOcrEngine.release()
        }
    }

    companion object {
        const val PRIVACY_POLICY_URL = "https://rherale.github.io/Centimo/privacy.html"
    }
}
