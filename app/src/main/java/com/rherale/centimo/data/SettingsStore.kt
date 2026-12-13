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

private val Context.dataStore by preferencesDataStore(name = "centimo_settings")

data class AppSettings(
    val activeModelId: String = AiModelCatalog.models.first().id,
    val analysisMode: AnalysisMode = AnalysisMode.HYBRID_SMART,
    val accelerator: AcceleratorPreference = AcceleratorPreference.AUTO,
    val driveConnected: Boolean = false,
    val driveAppFolderId: String? = null,
    val drivePhotosFolderId: String? = null,
    val driveExcelFileId: String? = null,
    val lastDriveSyncAt: Long = 0L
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
        val LAST_DRIVE_SYNC_AT = longPreferencesKey("last_drive_sync_at")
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
            lastDriveSyncAt = prefs[Keys.LAST_DRIVE_SYNC_AT] ?: 0L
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

    suspend fun setDriveSyncMetadata(
        connected: Boolean,
        appFolderId: String? = null,
        photosFolderId: String? = null,
        excelFileId: String? = null,
        syncedAt: Long? = null
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DRIVE_CONNECTED] = connected
            if (appFolderId != null) prefs[Keys.DRIVE_APP_FOLDER_ID] = appFolderId
            if (photosFolderId != null) prefs[Keys.DRIVE_PHOTOS_FOLDER_ID] = photosFolderId
            if (excelFileId != null) prefs[Keys.DRIVE_EXCEL_FILE_ID] = excelFileId
            if (syncedAt != null) prefs[Keys.LAST_DRIVE_SYNC_AT] = syncedAt
        }
    }

    suspend fun clearDriveConnection() {
        context.dataStore.edit { prefs ->
            prefs[Keys.DRIVE_CONNECTED] = false
            prefs.remove(Keys.DRIVE_APP_FOLDER_ID)
            prefs.remove(Keys.DRIVE_PHOTOS_FOLDER_ID)
            prefs.remove(Keys.DRIVE_EXCEL_FILE_ID)
        }
    }
}
