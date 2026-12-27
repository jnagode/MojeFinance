package si.mojefinance.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Prijava z Googlom. Aplikacija zahteva samo dostop do datotek, ki jih sama ustvari
 * (drive.file), zato do ostalih datotek na tvojem Drivu ne more.
 */
object GoogleAuth {
    private val SCOPES = listOf(Scope("https://www.googleapis.com/auth/drive.file"))

    sealed class Result {
        data class Token(val token: String) : Result()
        data class NeedsUi(val intent: PendingIntent) : Result()
        data class Failed(val message: String) : Result()
    }

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(SCOPES).build()

    suspend fun authorize(ctx: Context): Result = try {
        val r = Identity.getAuthorizationClient(ctx).authorize(request()).await()
        val pi = r.pendingIntent
        val token = r.accessToken
        when {
            r.hasResolution() && pi != null -> Result.NeedsUi(pi)
            token != null -> Result.Token(token)
            else -> Result.Failed("Google ni vrnil dostopa.")
        }
    } catch (e: Exception) {
        Result.Failed(e.message ?: e.javaClass.simpleName)
    }

    /** Rezultat po tem, ko uporabnik potrdi dostop v Googlovem oknu. */
    fun tokenFromIntent(ctx: Context, data: Intent?): String? = try {
        Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data).accessToken
    } catch (e: Exception) {
        null
    }

    /** Žeton brez prikaza okna; null, če je potrebna ponovna prijava. */
    suspend fun silentToken(ctx: Context): String? =
        (authorize(ctx) as? Result.Token)?.token

    /** Pozabi potekel žeton, da Google izda novega. */
    suspend fun invalidate(ctx: Context, token: String) = withContext(Dispatchers.IO) {
        try {
            GoogleAuthUtil.clearToken(ctx, token)
        } catch (_: Exception) {
        }
    }
}
