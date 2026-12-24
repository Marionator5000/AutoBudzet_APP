package pl.autobudzet.app.drive

import android.app.PendingIntent
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

sealed interface AuthResult {
    data class Token(val value: String) : AuthResult

    /** Google chce pokazać ekran wyboru konta lub zgody; da się to zrobić tylko przy otwartej aplikacji. */
    data class NeedsConsent(val intent: PendingIntent?) : AuthResult
    data class Failed(val reason: String) : AuthResult
}

/** Ile milisekund czekać na odpowiedź usług Google; zwykle przychodzi w sekundę. */
const val GOOGLE_WAIT = 30_000L

/** Dostęp do Dysku. Po pierwszej zgodzie działa bez pytania, także w tle. */
class DriveAuth(context: Context) {
    private val client = Identity.getAuthorizationClient(context.applicationContext)

    suspend fun token(): AuthResult = try {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()
        val result = client.authorize(request).await()
        val token = result.accessToken
        when {
            result.hasResolution() -> AuthResult.NeedsConsent(result.pendingIntent)
            token != null -> AuthResult.Token(token)
            else -> AuthResult.Failed("Google nie zwrócił dostępu")
        }
    } catch (e: ApiException) {
        AuthResult.Failed("Google odpowiedział kodem ${e.statusCode}")
    }

    /** Usługi Google pamiętają token; odrzucony przez Dysk trzeba usunąć, żeby dostać nowy. */
    suspend fun forget(token: String) {
        try {
            client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        } catch (_: ApiException) {
            // Następne wywołanie token() i tak pokaże, czy dostęp działa
        }
    }

    private companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
