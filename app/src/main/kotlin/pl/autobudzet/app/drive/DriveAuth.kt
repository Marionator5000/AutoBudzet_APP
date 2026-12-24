package pl.autobudzet.app.drive

import android.app.PendingIntent
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
class DriveAuth(private val client: AuthorizationClient, private val note: (Throwable) -> Unit = {}) {
    constructor(context: Context, note: (Throwable) -> Unit = {}) : this(Identity.getAuthorizationClient(context.applicationContext), note)

    suspend fun token(): AuthResult {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()
        val result = ask { client.authorize(request) }.getOrElse { return AuthResult.Failed(reason(it)) }
        val token = result.accessToken
        return when {
            result.hasResolution() -> AuthResult.NeedsConsent(result.pendingIntent)
            token != null -> AuthResult.Token(token)
            else -> AuthResult.Failed("Google nie zwrócił dostępu")
        }
    }

    /** Usługi Google pamiętają token; odrzucony przez Dysk trzeba usunąć, żeby dostać nowy. Gdy się nie uda, pokaże to następne wywołanie [token]. */
    suspend fun forget(token: String) {
        val _ = ask { client.clearToken(ClearTokenRequest.builder().setToken(token).build()) }
    }

    /** Usługi Google oddają też błędy spoza swojej dokumentacji, na przykład SecurityException. Żaden nie może wyłączyć aplikacji. */
    private suspend fun <T> ask(question: () -> Task<T>): Result<T> = try {
        Result.success(question().await())
    } catch (e: CancellationException) {
        // Przerwane tutaj idzie dalej, a porzucone przez usługi Google jest zwykłym niepowodzeniem
        currentCoroutineContext().ensureActive()
        Result.failure(e)
    } catch (e: Exception) {
        if (e !is ApiException) note(e)
        Result.failure(e)
    }

    private fun reason(e: Throwable) = when (e) {
        is ApiException -> "Google odpowiedział kodem ${e.statusCode}"
        is CancellationException -> "Google przerwał połączenie"
        else -> "Google odpowiedział błędem ${e.javaClass.simpleName}"
    }

    private companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
