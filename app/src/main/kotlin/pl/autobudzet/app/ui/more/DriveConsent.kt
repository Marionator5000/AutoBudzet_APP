package pl.autobudzet.app.ui.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.GOOGLE_WAIT

/** Zwraca akcję, która pokazuje wybór konta Google, a potem woła [onDone], także gdy użytkownik zrezygnował. */
@Composable
fun rememberDriveConsent(token: suspend () -> AuthResult, onDone: () -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { onDone() }
    return {
        scope.launch {
            val intent = (withTimeoutOrNull(GOOGLE_WAIT) { token() } as? AuthResult.NeedsConsent)?.intent
            if (intent != null) launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build()) else onDone()
        }
    }
}
