package com.rherale.centimo.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AnalysisMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "centimo_settings")

enum class DriveSyncMode {
    BRIDGE,
    OAUTH
}

data class AppSettings(
    val activeModelId: String = AiModelCatalog.models.first().id,
    val analysisMode: AnalysisMode = AnalysisMode.HYBRID_SMART,
    val accelerator: AcceleratorPreference = AcceleratorPreference.AUTO,
    val driveConnected: Boolean = false,
    val driveAppFolderId: String? = null,
    val drivePhotosFolderId: String? = null,
    val driveExcelFileId: String? = null,
    val driveBackupFileId: String? = null,
    val lastDriveSyncAt: Long = 0L,
    val driveBridgeUrl: String = "",
    val driveBridgeToken: String = "",
    val driveSyncMode: DriveSyncMode = DriveSyncMode.OAUTH,
    val driveAccountEmail: String = "",
    val nutritionLookupEnabled: Boolean = true,
    val excludeSharedReceiptsInDiet: Boolean = true,
    val autoFreeSyncedPhotos: Boolean = false,
    val paddleOcrEnabled: Boolean = true
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        val ANALYSIS_MODE = stringPreferencesKey("analysis_mode")
        val ACCELERATOR = stringPreferencesKey("accelerator")
        val DRIVE_CONNECTED = booleanPreferencesKey("drive_connected")
        val DRIVE_APP_FOLDER_ID = stringPreferencesKey("drive_app_folder_id")
        val DRIVE_PHOTOS_FOLDER_ID = stringPreferencesKey("drive_photos_folder_id")
        val DRIVE_EXCEL_FILE_ID = stringPreferencesKey("drive_excel_file_id")
        val DRIVE_BACKUP_FILE_ID = stringPreferencesKey("drive_backup_file_id")
        val LAST_DRIVE_SYNC_AT = longPreferencesKey("last_drive_sync_at")
        val DRIVE_BRIDGE_URL = stringPreferencesKey("drive_bridge_url")
        val DRIVE_BRIDGE_TOKEN = stringPreferencesKey("drive_bridge_token")
        val DRIVE_SYNC_MODE = stringPreferencesKey("drive_sync_mode")
        val DRIVE_ACCOUNT_EMAIL = stringPreferencesKey("drive_account_email")
        val NUTRITION_LOOKUP_ENABLED = booleanPreferencesKey("nutrition_lookup_enabled")
        val EXCLUDE_SHARED_DIET = booleanPreferencesKey("exclude_shared_diet")
        val AUTO_FREE_SYNCED_PHOTOS = booleanPreferencesKey("auto_free_synced_photos")
        val PADDLE_OCR_ENABLED = booleanPreferencesKey("paddle_ocr_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            activeModelId = prefs[Keys.ACTIVE_MODEL_ID] ?: AiModelCatalog.models.first().id,
            analysisMode = AnalysisMode.entries.firstOrNull { it.name == prefs[Keys.ANALYSIS_MODE] }
                ?: AnalysisMode.HYBRID_SMART,
            accelerator = AcceleratorPreference.entries.firstOrNull { it.name == prefs[Keys.ACCELERATOR] }
                ?: AcceleratorPreference.AUTO,
            driveConnected = prefs[Keys.DRIVE_CONNECTED] ?: false,
            driveAppFolderId = prefs[Keys.DRIVE_APP_FOLDER_ID],
            drivePhotosFolderId = prefs[Keys.DRIVE_PHOTOS_FOLDER_ID],
            driveExcelFileId = prefs[Keys.DRIVE_EXCEL_FILE_ID],
            driveBackupFileId = prefs[Keys.DRIVE_BACKUP_FILE_ID],
            lastDriveSyncAt = prefs[Keys.LAST_DRIVE_SYNC_AT] ?: 0L,
            driveBridgeUrl = prefs[Keys.DRIVE_BRIDGE_URL] ?: "",
            driveBridgeToken = prefs[Keys.DRIVE_BRIDGE_TOKEN] ?: "",
            driveSyncMode = DriveSyncMode.entries.firstOrNull { it.name == prefs[Keys.DRIVE_SYNC_MODE] }
                ?: DriveSyncMode.OAUTH,
            driveAccountEmail = prefs[Keys.DRIVE_ACCOUNT_EMAIL] ?: "",
            nutritionLookupEnabled = prefs[Keys.NUTRITION_LOOKUP_ENABLED] ?: true,
            excludeSharedReceiptsInDiet = prefs[Keys.EXCLUDE_SHARED_DIET] ?: true,
            autoFreeSyncedPhotos = prefs[Keys.AUTO_FREE_SYNCED_PHOTOS] ?: false,
            paddleOcrEnabled = prefs[Keys.PADDLE_OCR_ENABLED] ?: true
        )
    }

    suspend fun setActiveModelId(modelId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_MODEL_ID] = modelId }
    }

    suspend fun setAnalysisMode(mode: AnalysisMode) {
        context.dataStore.edit { it[Keys.ANALYSIS_MODE] = mode.name }
    }

    suspend fun setAccelerator(pref: AcceleratorPreference) {
        context.dataStore.edit { it[Keys.ACCELERATOR] = pref.name }
    }

    suspend fun setDriveSyncMode(mode: DriveSyncMode) {
        context.dataStore.edit { it[Keys.DRIVE_SYNC_MODE] = mode.name }
    }

    suspend fun setDriveAccountEmail(email: String) {
        context.dataStore.edit { it[Keys.DRIVE_ACCOUNT_EMAIL] = email.trim() }
    }

    suspend fun setNutritionLookupEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NUTRITION_LOOKUP_ENABLED] = enabled }
    }

    suspend fun setExcludeSharedReceiptsInDiet(exclude: Boolean) {
        context.dataStore.edit { it[Keys.EXCLUDE_SHARED_DIET] = exclude }
    }

    suspend fun setAutoFreeSyncedPhotos(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_FREE_SYNCED_PHOTOS] = enabled }
    }

    suspend fun setPaddleOcrEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PADDLE_OCR_ENABLED] = enabled }
    }

    suspend fun setDriveBridgeConfig(url: String, token: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DRIVE_BRIDGE_URL] = url.trim()
            prefs[Keys.DRIVE_BRIDGE_TOKEN] = token.trim()
        }
    }

    suspend fun ensureBridgeToken(): String {
        var result = ""
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.DRIVE_BRIDGE_TOKEN]?.trim().orEmpty()
            result = if (current.isNotBlank()) {
                current
            } else {
                "centimo_${UUID.randomUUID().toString().replace("-", "").take(12)}".also {
                    prefs[Keys.DRIVE_BRIDGE_TOKEN] = it
                }
            }
        }
        return result
    }

    suspend fun setDriveSyncMetadata(
        connected: Boolean,
        appFolderId: String? = null,
        photosFolderId: String? = null,
        excelFileId: String? = null,
        backupFileId: String? = null,
        syncedAt: Long? = null
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DRIVE_CONNECTED] = connected
            if (appFolderId != null) prefs[Keys.DRIVE_APP_FOLDER_ID] = appFolderId
            if (photosFolderId != null) prefs[Keys.DRIVE_PHOTOS_FOLDER_ID] = photosFolderId
            if (excelFileId != null) prefs[Keys.DRIVE_EXCEL_FILE_ID] = excelFileId
            if (backupFileId != null) prefs[Keys.DRIVE_BACKUP_FILE_ID] = backupFileId
            if (syncedAt != null) prefs[Keys.LAST_DRIVE_SYNC_AT] = syncedAt
        }
    }

    suspend fun clearDriveConnection(clearAccount: Boolean = true) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DRIVE_CONNECTED] = false
            prefs.remove(Keys.DRIVE_APP_FOLDER_ID)
            prefs.remove(Keys.DRIVE_PHOTOS_FOLDER_ID)
            prefs.remove(Keys.DRIVE_EXCEL_FILE_ID)
            prefs.remove(Keys.DRIVE_BACKUP_FILE_ID)
            if (clearAccount) {
                prefs.remove(Keys.DRIVE_ACCOUNT_EMAIL)
            }
        }
    }
}
