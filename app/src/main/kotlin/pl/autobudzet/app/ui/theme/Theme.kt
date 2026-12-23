package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import pl.autobudzet.app.R

/** Kolory stylu „Duże cyfry”, po jednym zestawie na tryb jasny i ciemny. */
data class AppColors(
    val background: Color,
    val ink: Color,
    val secondary: Color,
    val surface: Color,
    val line: Color,
    /** Tło głównego przycisku; napis na nim jest zawsze biały. */
    val accent: Color,
    /** Akcent użyty jako tekst lub ikona na tle aplikacji. */
    val accentInk: Color,
    /** Słupki, które nie są wyróżnione. */
    val bar: Color,
    /** Dymek nad przyciemnionym ekranem. */
    val bubble: Color,
)

private val light = AppColors(
    background = Color.White, ink = Color(0xFF1D1626), secondary = Color(0xFF625A6E), surface = Color(0xFFF0ECF4),
    line = Color(0xFFE2DBE9), accent = Color(0xFFD01F3C), accentInk = Color(0xFFD01F3C), bar = Color(0xFFCFC6DA), bubble = Color.White,
)
private val dark = AppColors(
    background = Color(0xFF15101C), ink = Color(0xFFF7F3FB), secondary = Color(0xFFB8ADC6), surface = Color(0xFF2C2338),
    line = Color(0xFF3B3049), accent = Color(0xFFD01F3C), accentInk = Color(0xFFFF8A9B), bar = Color(0xFF5B4E6C), bubble = Color(0xFF2C2338),
)

private val LocalColors = staticCompositionLocalOf { light }

@OptIn(ExperimentalTextApi::class)
private fun lexend(weight: FontWeight) =
    Font(R.font.lexend, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val Lexend = FontFamily(listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map(::lexend))

object App {
    val colors: AppColors @Composable get() = LocalColors.current
}

@Composable
fun AppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) dark else light
    val scheme = if (darkTheme) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(
            colorScheme = scheme.copy(
                primary = colors.accent, onPrimary = Color.White, background = colors.background, onBackground = colors.ink,
                surface = colors.background, onSurface = colors.ink, onSurfaceVariant = colors.secondary,
                surfaceContainerHigh = colors.surface, outline = colors.secondary, outlineVariant = colors.line,
            ),
            typography = Typography().run {
                fun TextStyle.lexend() = copy(fontFamily = Lexend)
                Typography(
                    displayLarge.lexend(), displayMedium.lexend(), displaySmall.lexend(), headlineLarge.lexend(), headlineMedium.lexend(),
                    headlineSmall.lexend(), titleLarge.lexend(), titleMedium.lexend(), titleSmall.lexend(), bodyLarge.lexend(),
                    bodyMedium.lexend(), bodySmall.lexend(), labelLarge.lexend(), labelMedium.lexend(), labelSmall.lexend(),
                )
            },
            content = content,
        )
    }
}
