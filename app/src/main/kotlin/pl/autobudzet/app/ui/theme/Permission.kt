package pl.autobudzet.app.ui.theme

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Zgoda na aparat albo mikrofon; [refused] po odmowie na stałe, gdy zostają już tylko ustawienia. */
class AskedPermission(val granted: Boolean, val refused: Boolean, val ask: () -> Unit)

/** Pyta od razu po otwarciu, a po pierwszej odmowie jeszcze raz przyciskiem. Po odmowie na stałe system już nie pyta, więc przycisk otwiera ustawienia. */
@Composable
fun rememberPermission(name: String): AskedPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun granted() = ContextCompat.checkSelfPermission(context, name) == PackageManager.PERMISSION_GRANTED
    var on by remember { mutableStateOf(granted()) }
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { on = it; refused = !it && activity?.let { a -> ActivityCompat.shouldShowRequestPermissionRationale(a, name) } != true }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { on = granted() }
    LaunchedEffect(Unit) { if (!on) launcher.launch(name) }
    return AskedPermission(on, refused) {
        if (refused) context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        else launcher.launch(name)
    }
}
