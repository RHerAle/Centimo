package com.rherale.centimo

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.DownloadState
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.ui.SamplePreviewData
import com.rherale.centimo.ui.components.OtaUpdateDialog
import com.rherale.centimo.ui.screens.AnalyticsScreen
import com.rherale.centimo.ui.screens.DashboardScreen
import com.rherale.centimo.ui.screens.ReceiptDetailScreen
import com.rherale.centimo.ui.screens.ReceiptsScreen
import com.rherale.centimo.ui.screens.SettingsAiDriveScreen
import com.rherale.centimo.ui.theme.CentimoTheme
import com.rherale.centimo.update.ReleaseInfo
import com.rherale.centimo.update.UpdateUiState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.os.Looper
import android.view.View
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class UiScreenshotAuditTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/screenshots").apply { mkdirs() }

    @Before
    fun setupGraphics() {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
    }

    private fun captureScreen(fileName: String) {
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        val decor = composeRule.activity.window.decorView
        val w = decor.width.coerceAtLeast(1)
        val h = decor.height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        decor.draw(canvas)
        FileOutputStream(File(outDir, fileName)).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()
    }

    private fun captureDialogScreen(fileName: String) {
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        val wmGlobalClass = Class.forName("android.view.WindowManagerGlobal")
        val getInstance = wmGlobalClass.getMethod("getInstance")
        val wmInstance = getInstance.invoke(null)
        val viewsField = wmGlobalClass.getDeclaredField("mViews").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val views = viewsField.get(wmInstance) as List<View>
        val target = views.lastOrNull() ?: composeRule.activity.window.decorView
        val w = target.width.coerceAtLeast(1)
        val h = target.height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        target.draw(canvas)
        FileOutputStream(File(outDir, fileName)).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()
    }

    @Composable
    private fun ChromeScaffold(
        selectedTab: Int,
        darkTheme: Boolean = false,
        content: @Composable (Modifier) -> Unit
    ) {
        CentimoTheme(darkTheme = darkTheme) {
            Scaffold(
                floatingActionButton = {
                    if (selectedTab != 3) {
                        ExtendedFloatingActionButton(
                            onClick = {},
                            icon = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
                            text = { Text("Escanear") },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = {},
                            icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                            label = { Text("Resumen") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = {},
                            icon = { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null) },
                            label = { Text("Facturas") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = {},
                            icon = { Icon(Icons.Outlined.PieChart, contentDescription = null) },
                            label = { Text("Categorías") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = {},
                            icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                            label = { Text("IA y Drive") }
                        )
                    }
                }
            ) { innerPadding ->
                content(Modifier.padding(innerPadding))
            }
        }
    }

    @Test
    fun captureDashboardLightAndDarkAndEmpty() {
        composeRule.setContent {
            ChromeScaffold(selectedTab = 0, darkTheme = false) { mod ->
                DashboardScreen(
                    receipts = SamplePreviewData.sampleReceipts,
                    settings = AppSettings(),
                    downloadedModelIds = setOf("gemma-4-e4b"),
                    onOpenScanSheet = {},
                    onImportZip = {},
                    onExportExcel = {},
                    onSyncDrive = {},
                    onOpenAiSettings = {},
                    onOpenCategoryAnalytics = {},
                    onOpenReceipt = {},
                    modifier = mod
                )
            }
        }
        composeRule.onNodeWithText("Céntimo").assertIsDisplayed()
        composeRule.onNodeWithText("92,65 €").assertIsDisplayed()
        captureScreen("01_dashboard_light.png")
    }

    @Test
    fun captureDashboardDark() {
        composeRule.setContent {
            ChromeScaffold(selectedTab = 0, darkTheme = true) { mod ->
                DashboardScreen(
                    receipts = SamplePreviewData.sampleReceipts,
                    settings = AppSettings(),
                    downloadedModelIds = setOf("gemma-4-e4b"),
                    onOpenScanSheet = {},
                    onImportZip = {},
                    onExportExcel = {},
                    onSyncDrive = {},
                    onOpenAiSettings = {},
                    onOpenCategoryAnalytics = {},
                    onOpenReceipt = {},
                    modifier = mod
                )
            }
        }
        composeRule.onNodeWithText("Céntimo").assertIsDisplayed()
        captureScreen("02_dashboard_dark.png")
    }

    @Test
    fun captureDashboardEmpty() {
        composeRule.setContent {
            ChromeScaffold(selectedTab = 0, darkTheme = false) { mod ->
                DashboardScreen(
                    receipts = emptyList(),
                    settings = AppSettings(),
                    downloadedModelIds = emptySet(),
                    onOpenScanSheet = {},
                    onImportZip = {},
                    onExportExcel = {},
                    onSyncDrive = {},
                    onOpenAiSettings = {},
                    onOpenCategoryAnalytics = {},
                    onOpenReceipt = {},
                    modifier = mod
                )
            }
        }
        composeRule.onNodeWithText("Importar facturas desde .zip").assertIsDisplayed()
        captureScreen("03_dashboard_empty.png")
    }

    @Test
    fun captureReceiptsListAndDetail() {
        composeRule.setContent {
            ChromeScaffold(selectedTab = 1, darkTheme = false) { mod ->
                ReceiptsScreen(
                    receipts = SamplePreviewData.sampleReceipts,
                    onOpenReceipt = {},
                    modifier = mod
                )
            }
        }
        composeRule.onNodeWithText("Facturas (5)").assertIsDisplayed()
        composeRule.onAllNodesWithText("Carnes Varea").onFirst().assertIsDisplayed()
        captureScreen("04_receipts_light.png")
    }

    @Test
    fun captureReceiptDetail() {
        composeRule.setContent {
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
        composeRule.onNodeWithText("Cuadre aritmético perfecto").assertIsDisplayed()
        composeRule.onNodeWithText("Piña natural en rodajas").assertIsDisplayed()
        captureScreen("05_receipt_detail_light.png")
    }

    @Test
    fun captureAnalyticsCategoriesAndLocations() {
        composeRule.setContent {
            ChromeScaffold(selectedTab = 2, darkTheme = false) { mod ->
                AnalyticsScreen(
                    receipts = SamplePreviewData.sampleReceipts,
                    modifier = mod
                )
            }
        }
        composeRule.onNodeWithText("Carnicería y Pescadería").performClick()
        composeRule.onNodeWithText("Entrecot de vaca madurada").assertIsDisplayed()
        captureScreen("06_analytics_categories.png")

        composeRule.onNodeWithText("Por ubicación").performClick()
        composeRule.onNodeWithText("447 - V.Serpis · C/ Serpis (Tienda 447) · Valencia").assertIsDisplayed()
        captureScreen("07_analytics_locations.png")
    }

    @Test
    fun captureSettingsAndOtaDialog() {
        composeRule.setContent {
            ChromeScaffold(selectedTab = 3, darkTheme = false) { mod ->
                SettingsAiDriveScreen(
                    receipts = SamplePreviewData.sampleReceipts,
                    categoryRules = listOf(CategoryRule("PIZZA BARBACOA", ExpenseCategory.PLATOS_PREPARADOS)),
                    settings = AppSettings(
                        driveConnected = false,
                        driveBridgeToken = "centimo_demo1234"
                    ),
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
                    onOpenPrivacyPolicy = {},
                    modifier = mod
                )
            }
        }
        composeRule.onNodeWithText("Motor IA y Google Drive").assertIsDisplayed()
        composeRule.onNodeWithText("Conectar con Google Drive").assertIsDisplayed()
        captureScreen("08a_settings_drive_ai.png")

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Actualizaciones OTA (GitHub)"))
        composeRule.onNodeWithText("Buscar actualización").assertIsDisplayed()
        captureScreen("08b_settings_models_ota.png")
    }

    @Test
    fun captureOtaDialog() {
        val sampleRelease = ReleaseInfo(
            tagName = "v1.1.0",
            versionName = "1.1.0",
            title = "Céntimo v1.1.0",
            releaseNotes = "## Novedades\n- Mejoras en el análisis de tickets de bares y restaurantes\n- Exportación Excel optimizada",
            apkDownloadUrl = "https://github.com/RHerAle/Centimo/releases/download/v1.1.0/Centimo-v1.1.0.apk",
            apkFileName = "Centimo-v1.1.0.apk",
            apkSizeBytes = 64_500_000L,
            publishedAt = "2026-12-20T12:00:00Z"
        )
        composeRule.setContent {
            CentimoTheme(darkTheme = false) {
                OtaUpdateDialog(
                    state = UpdateUiState(availableRelease = sampleRelease),
                    currentVersion = "1.0.0",
                    onConfirmDownload = {},
                    onCancelDownload = {},
                    onDismiss = {},
                    onOpenInstallSettings = {},
                    onRetryInstall = {},
                    onDismissPermission = {}
                )
            }
        }
        composeRule.onNodeWithText("Nueva versión v1.1.0").assertIsDisplayed()
        captureDialogScreen("09_ota_update_dialog.png")
    }
}
