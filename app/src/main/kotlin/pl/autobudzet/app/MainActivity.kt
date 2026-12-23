package pl.autobudzet.app

import android.app.UiModeManager
import android.content.Intent
import android.database.SQLException
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.app.data.Look
import pl.autobudzet.app.ui.AppNav
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as AutoBudzetApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openFrom(intent)
        setContent {
            val changes by app.settings.changes.collectAsStateWithLifecycle()
            val look = remember(changes) { app.settings.look }
            val dark = if (look == Look.SYSTEM) isSystemInDarkTheme() else look == Look.DARK
            LaunchedEffect(dark) {
                // Ikony na pasku telefonu muszą być widoczne także wtedy, gdy telefon ma inny tryb niż aplikacja
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            LaunchedEffect(look) { keepLook(look) }
            AppTheme(dark) {
                CompositionLocalProvider(LocalContentColor provides App.colors.ink) {
                    AppNav(app)
                }
            }
        }
    }

    /** Od Androida 12 system pamięta wybór sam, więc ekran startowy ma od razu właściwy kolor. */
    private fun keepLook(look: Look) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val mode = when (look) {
            Look.LIGHT -> UiModeManager.MODE_NIGHT_NO
            Look.DARK -> UiModeManager.MODE_NIGHT_YES
            Look.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        }
        getSystemService(UiModeManager::class.java).setApplicationNightMode(mode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        // Telefon mógł pominąć sprawdzenie w tle
        lifecycleScope.launch {
            try {
                app.dailyCheck.runIfDue()
            } catch (_: SQLException) {
                // Na przykład brak miejsca w telefonie; sprawdzi przy następnym otwarciu
            }
        }
    }

    private fun openFrom(intent: Intent) {
        // Powrót z listy ostatnich aplikacji podaje jeszcze raz to samo, już obsłużone powiadomienie
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(Notifications.OPEN)?.let { app.openFromNotification.value = it }
    }
}
