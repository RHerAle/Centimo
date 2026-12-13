package com.rherale.centimo.drive

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String, val accountEmail: String? = null) : DriveAuthOutcome
    data class NeedsResolution(val intentSender: IntentSender) : DriveAuthOutcome
    data class Failed(val message: String) : DriveAuthOutcome
}

class GoogleDriveAuthManager(private val context: Context) {

    private val driveFileScope = Scope("https://www.googleapis.com/auth/drive.file")

    suspend fun authorizeDrive(activity: Activity, accountEmail: String? = null): DriveAuthOutcome {
        return try {
            val builder = AuthorizationRequest.Builder()
                .setRequestedScopes(listOf(driveFileScope))
            accountEmail?.trim()?.takeIf { it.isNotBlank() }?.let { email ->
                builder.setAccount(Account(email, "com.google"))
            }
            val result = Identity.getAuthorizationClient(activity).authorize(builder.build()).await()
            parseAuthResult(result)
        } catch (apiEx: ApiException) {
            DriveAuthOutcome.Failed(describeApiFailure(activity, apiEx.statusCode, apiEx.message))
        } catch (t: Throwable) {
            DriveAuthOutcome.Failed(
                t.message ?: "No se pudo autorizar Google Drive. Usa el Puente rápido o revisa GOOGLE_DRIVE_SETUP.md."
            )
        }
    }

    fun handleAuthorizationResultIntent(activity: Activity, resultCode: Int, data: Intent?): DriveAuthOutcome {
        if (resultCode != Activity.RESULT_OK) {
            if (data != null) {
                try {
                    val authResult = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
                    return parseAuthResult(authResult)
                } catch (apiEx: ApiException) {
                    return DriveAuthOutcome.Failed(describeApiFailure(activity, apiEx.statusCode, apiEx.message))
                } catch (_: Throwable) {
                    // Cae al diagnóstico detallado
                }
            }
            val sha1 = getSigningCertSha1(activity)
            return DriveAuthOutcome.Failed(
                "Google Play Services rechazó o canceló el flujo OAuth nativo.\n\n" +
                    "Esto ocurre si aún no has dado de alta un cliente Android en Google Cloud Console para:\n" +
                    "• Paquete: ${activity.packageName}\n" +
                    "• SHA-1: $sha1\n" +
                    "• Y tu correo Gmail en «Usuarios de prueba».\n\n" +
                    "Consejo: Puedes usar la pestaña «Puente rápido» justo arriba para conectar tu Drive en 60 segundos sin configurar Google Cloud Console."
            )
        }
        if (data == null) {
            return DriveAuthOutcome.Failed("Google Play Services devolvió OK pero sin datos de autorización.")
        }
        return try {
            val authResult = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            parseAuthResult(authResult)
        } catch (apiEx: ApiException) {
            DriveAuthOutcome.Failed(describeApiFailure(activity, apiEx.statusCode, apiEx.message))
        } catch (t: Throwable) {
            DriveAuthOutcome.Failed(t.message ?: "Error al procesar permiso de Drive")
        }
    }

    fun buildChooseGoogleAccountIntent(currentEmail: String?): Intent {
        val selected = currentEmail?.trim()?.takeIf { it.isNotBlank() }?.let { Account(it, "com.google") }
        return AccountManager.newChooseAccountIntent(
            selected,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null
        )
    }

    fun parseChosenAccountEmail(data: Intent?): String? =
        data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim()?.takeIf { it.isNotBlank() }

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
            val email = result.toGoogleSignInAccount()?.email?.takeIf { it.isNotBlank() }
            DriveAuthOutcome.Authorized(token, email)
        } else {
            DriveAuthOutcome.Failed("Google Play Services no devolvió un token de acceso válido.")
        }
    }

    private fun describeApiFailure(ctx: Context, statusCode: Int, rawMessage: String?): String {
        val sha1 = getSigningCertSha1(ctx)
        return when (statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR ->
                "Error de configuración OAuth (DEVELOPER_ERROR 10): Google Cloud Console no tiene registrado el cliente Android (${ctx.packageName}, SHA-1: $sha1) o falta tu Gmail en «Usuarios de prueba».\n\nPuedes usar el «Puente rápido (Apps Script)» para conectar Drive en 1 minuto sin Google Cloud."
            CommonStatusCodes.SIGN_IN_REQUIRED ->
                "No hay sesión de Google activa en el teléfono o falta iniciar sesión."
            CommonStatusCodes.NETWORK_ERROR ->
                "Error de red al contactar con Google Play Services."
            else ->
                "Error de autorización Google (código $statusCode): ${rawMessage ?: "sin detalles"}"
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        fun getSigningCertSha1(context: Context): String {
            return try {
                val pm = context.packageManager
                val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    val signingInfo = pkgInfo.signingInfo
                    if (signingInfo?.hasMultipleSigners() == true) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo?.signingCertificateHistory
                    }
                } else {
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
                }
                val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "Desconocido"
                val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
                digest.joinToString(":") { "%02X".format(it) }
            } catch (_: Throwable) {
                "Desconocido"
            }
        }
    }
}
