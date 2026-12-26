package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.R

/** Kolory stylu „Duże cyfry”. Aplikacja jest zawsze jasna. */
data class AppColors(
    val background: Color,
    val ink: Color,
    val secondary: Color,
    /** Paski, zakładki i przyciski wyboru. */
    val surface: Color,
    /** Karty i pola do wpisywania, jaśniejsze od [surface]. */
    val card: Color,
    val line: Color,
    /** Tło głównego przycisku; napis na nim jest zawsze biały. */
    val accent: Color,
    /** Akcent użyty jako tekst lub ikona na tle aplikacji. */
    val accentInk: Color,
    /** Słupki, które nie są wyróżnione. */
    val bar: Color,
)

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: FontWeight) =
    Font(R.font.inter, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val Inter = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map(::inter))

/** Zaokrąglenie rogów przycisków, pól, kart i okienek. */
val CORNER = 10.dp
val AppShape = RoundedCornerShape(CORNER)

/** Odstęp treści od boków ekranu. */
val MARGIN = 15.dp

/** Odstęp treści od brzegu karty. */
val CARD_PADDING = 14.dp

object App {
    val colors = AppColors(
        background = Color.White, ink = Color(0xFF1D1626), secondary = Color(0xFF625A6E), surface = Color(0xFFF0ECF4),
        card = Color(0xFFF5F3F8), line = Color(0xFFE2DBE9), accent = Color(0xFFD01F3C), accentInk = Color(0xFFD01F3C), bar = Color(0xFFCFC6DA),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = App.colors
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = colors.accent, onPrimary = Color.White, background = colors.background, onBackground = colors.ink,
            surface = colors.background, onSurface = colors.ink, onSurfaceVariant = colors.secondary,
            // Bez tego okno zegara byłoby różowe
            surfaceTint = colors.background, surfaceContainerHigh = colors.background, outline = colors.secondary, outlineVariant = colors.line,
        ),
        typography = Typography().run {
            fun TextStyle.inter() = copy(fontFamily = Inter, letterSpacing = 0.sp)
            Typography(
                displayLarge.inter(), displayMedium.inter(), displaySmall.inter(), headlineLarge.inter(), headlineMedium.inter(),
                headlineSmall.inter(), titleLarge.inter(), titleMedium.inter(), titleSmall.inter(), bodyLarge.inter(),
                bodyMedium.inter(), bodySmall.inter(), labelLarge.inter(), labelMedium.inter(), labelSmall.inter(),
            )
        },
        shapes = Shapes(medium = AppShape, large = AppShape, extraLarge = AppShape),
        content = content,
    )
}
