package com.comicreader.app.data.sync

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Permiso de Google para la carpeta oculta de Drive, con la API de
 * autorización de Google Play Services. No hace falta ningún id de cliente en
 * el código: Google reconoce la app por su paquete y la huella SHA-1 de la
 * firma, que se registran una vez como cliente OAuth «Android» en Google Cloud.
 */
@Singleton
class GoogleDriveAuth @Inject constructor(
    @ApplicationContext private val context: Context
) {
    sealed interface Outcome {
        data class Granted(val token: String) : Outcome
        /** Hay que enseñar la pantalla de Google para elegir cuenta o dar permiso. */
        data class NeedsUser(val intent: PendingIntent) : Outcome
        data class Failed(val message: String) : Outcome
    }

    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_APPDATA)))
        .build()

    /** Pide el token. Si el permiso ya se dio, vuelve sin enseñar nada. */
    suspend fun authorize(): Outcome = try {
        Identity.getAuthorizationClient(context).authorize(request).await().toOutcome()
    } catch (e: ApiException) {
        Outcome.Failed(describe(e))
    } catch (e: Exception) {
        Outcome.Failed(e.message ?: "No se pudo conectar con Google")
    }

    /** Resultado de la pantalla de Google lanzada con [Outcome.NeedsUser]. */
    fun fromIntent(data: Intent?): Outcome = try {
        if (data == null) Outcome.Failed("Cancelado")
        else Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data).toOutcome()
    } catch (e: ApiException) {
        Outcome.Failed(describe(e))
    } catch (e: Exception) {
        Outcome.Failed(e.message ?: "No se pudo conectar con Google")
    }

    private fun AuthorizationResult.toOutcome(): Outcome {
        val token = accessToken
        val pending = pendingIntent
        return when {
            hasResolution() && pending != null -> Outcome.NeedsUser(pending)
            token != null -> Outcome.Granted(token)
            else -> Outcome.Failed("Google no devolvió permiso para Drive")
        }
    }

    private fun describe(e: ApiException): String = when (e.statusCode) {
        CommonStatusCodes.CANCELED -> "Cancelado"
        CommonStatusCodes.NETWORK_ERROR -> "Sin conexión"
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Falta el cliente OAuth de Android en Google Cloud (paquete y huella SHA-1)"
        else -> "Google respondió con el error ${e.statusCode}"
    }

    companion object {
        const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    }
}
