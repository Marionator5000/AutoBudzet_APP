package pl.autobudzet.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.lifecycleScope
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import pl.autobudzet.app.crash.safeScreen
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.app.ui.AppNav
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as AutoBudzetApp

    /** Zamiast aplikacji widać ekran awaryjny. */
    private var stopped = false

    /** Kalendarz, zegar i opisy dla czytnika biorą język z telefonu, a reszta aplikacji jest po polsku. */
    @SuppressLint("AppBundleLocaleChanges") // Aplikacja wychodzi jako jeden plik APK ze wszystkimi językami
    override fun attachBaseContext(base: Context) {
        applyOverrideConfiguration(Configuration().apply { setLocale(Locale.forLanguageTag("pl-PL")) })
        super.attachBaseContext(base)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ciemne ikony na paskach telefonu także wtedy, gdy telefon jest w trybie ciemnym
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        if (app.crashes.isLooping()) {
            stopped = true
            // Bez zapamiętanego ekranu, bo może to on zawodzi
            setContentView(safeScreen(this, app.crashes) { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) })
            return
        }
        if (savedInstanceState == null) openFrom(intent)
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalContentColor provides App.colors.ink) {
                    AppNav(app)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        if (stopped) return
        // Telefon mógł pominąć sprawdzenie w tle
        lifecycleScope.launch {
            try {
                app.dailyCheck.runIfDue()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Na przykład brak miejsca w telefonie. Sprawdzi przy następnym otwarciu, a historia ma się otworzyć i tak
                app.crashes.note(e)
            }
        }
    }

    private fun openFrom(intent: Intent) {
        // Powrót z listy ostatnich aplikacji podaje jeszcze raz to samo, już obsłużone powiadomienie
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(Notifications.OPEN)?.let { app.openFromNotification.value = it }
    }
}
