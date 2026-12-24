package pl.autobudzet.app.crash

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import pl.autobudzet.app.ui.more.copyReport

private const val NEWEST = "https://github.com/Marionator5000/AutoBudzet_APP/releases/latest"

/**
 * Ekran, gdy aplikacja wyłącza się zaraz po otwarciu. Celowo z najprostszych części Androida,
 * bez bazy i bez wyglądu reszty aplikacji: nie wiadomo, co z nich zawodzi.
 */
fun safeScreen(activity: Activity, crashes: CrashLog, onTryAgain: () -> Unit): View {
    val pad = (20 * activity.resources.displayMetrics.density).toInt()
    val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
    fun text(value: String, size: Float) = TextView(activity).apply { text = value; textSize = size; setTextColor(Color.BLACK); setPadding(0, 0, 0, pad / 2) }.also { column.addView(it) }
    fun button(label: String, action: (Button) -> Unit) = Button(activity).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action(this) }
    }.also { column.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

    val report = try {
        crashes.reportNow()
    } catch (e: Exception) {
        // Przyciski są ważniejsze niż opis
        "Nie udało się przygotować opisu: $e"
    }
    text("AutoBudżet wyłączył się dwa razy z rzędu", 24f)
    text("Twoje wpisy są dalej w telefonie. Nie czyść danych aplikacji i nie odinstalowuj jej, bo wtedy znikną.", 17f)
    button("Skopiuj opis błędu") { activity.copyReport(report); it.text = "Skopiowano. Wklej opis w rozmowie." }
    button("Pobierz najnowszą wersję") {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(NEWEST)))
        } catch (_: ActivityNotFoundException) {
            it.text = "Brak przeglądarki"
        }
    }
    button("Otwórz aplikację mimo to") { crashes.tryAgain(); onTryAgain() }
    text("Nic nie wysyła się samo. Przejrzyj opis przed wklejeniem, bo może zawierać fragment tego, co wpisano:", 15f)
    text(report, 12f).typeface = Typeface.MONOSPACE
    return ScrollView(activity).apply {
        setBackgroundColor(Color.WHITE)
        addView(column)
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }
}
