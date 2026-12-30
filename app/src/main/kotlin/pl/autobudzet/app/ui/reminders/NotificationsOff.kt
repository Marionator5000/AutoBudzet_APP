package pl.autobudzet.app.ui.reminders

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import pl.autobudzet.app.ui.more.Banner
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.open

/** Pasek widoczny tylko wtedy, gdy telefon nie pokaże przypomnień. */
@Composable
fun NotificationsOff(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun enabled() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    var on by remember { mutableStateOf(enabled()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { on = enabled() }
    fun openSettings() = context.open(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
    // Po odmowie system już nie pyta, więc zostają ustawienia
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (enabled()) on = true else openSettings() }
    if (on) return
    Banner("Powiadomienia są wyłączone", "Bez nich telefon nie przypomni o terminach i ratach.", modifier) {
        PillButton(
            "Włącz powiadomienia",
            { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings() },
            Modifier.fillMaxWidth(), minHeight = 52.dp,
        )
    }
}
