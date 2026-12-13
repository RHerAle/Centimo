package com.rherale.centimo.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsResolution(val intentSender: IntentSender) : DriveAuthOutcome
    data class Failed(val message: String) : DriveAuthOutcome
}

class GoogleDriveAuthManager(private val context: Context) {

    private val driveFileScope = Scope("https://www.googleapis.com/auth/drive.file")

    suspend fun authorizeDrive(): DriveAuthOutcome {
        return try {
            val request = AuthorizationRequest.Builder()
                .setRequestedScopes(listOf(driveFileScope))
                .build()
            val result = Identity.getAuthorizationClient(context).authorize(request).await()
            parseAuthResult(result)
        } catch (t: Throwable) {
            DriveAuthOutcome.Failed(
                t.message ?: "No se pudo autorizar Google Drive. Revisa la configuración OAuth en GOOGLE_DRIVE_SETUP.md."
            )
        }
    }

    fun handleAuthorizationResultIntent(resultCode: Int, data: Intent?): DriveAuthOutcome {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return DriveAuthOutcome.Failed("Autorización de Google Drive cancelada")
        }
        return try {
            val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            parseAuthResult(authResult)
        } catch (t: Throwable) {
            DriveAuthOutcome.Failed(t.message ?: "Error al procesar permiso de Drive")
        }
    }

    suspend fun clearToken(token: String) {
        runCatching {
            val req = ClearTokenRequest.builder().setToken(token).build()
            Identity.getAuthorizationClient(context).clearToken(req).await()
        }
    }

    private fun parseAuthResult(result: AuthorizationResult): DriveAuthOutcome {
        if (result.hasResolution()) {
            val pending = result.pendingIntent
            if (pending != null) {
                return DriveAuthOutcome.NeedsResolution(pending.intentSender)
            }
        }
        val token = result.accessToken
        return if (!token.isNullOrBlank()) {
            DriveAuthOutcome.Authorized(token)
        } else {
            DriveAuthOutcome.Failed("Google Play Services no devolvió un token de acceso válido.")
        }
    }
}
