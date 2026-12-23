package pl.autobudzet.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import pl.autobudzet.app.ui.AppNav
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as AutoBudzetApp
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalContentColor provides App.colors.ink) {
                    AppNav(app)
                }
            }
        }
    }
}
