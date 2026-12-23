package pl.autobudzet.app

import android.content.Intent
import android.database.SQLException
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.app.ui.AppNav
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as AutoBudzetApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ciemne ikony na paskach telefonu także wtedy, gdy telefon jest w trybie ciemnym
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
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
