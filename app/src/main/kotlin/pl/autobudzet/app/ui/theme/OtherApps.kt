package pl.autobudzet.app.ui.theme

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher

/** Otwiera ustawienia albo inną aplikację; false, gdy telefon nie ma takiego ekranu. */
fun Context.open(intent: Intent): Boolean = opened { startActivity(intent) }

/** Otwiera na przykład wybór pliku; false, gdy telefon go nie ma. */
fun <I> ActivityResultLauncher<I>.open(input: I): Boolean = opened { launch(input) }

private fun opened(action: () -> Unit): Boolean = try {
    action()
    true
} catch (_: ActivityNotFoundException) {
    false
}
