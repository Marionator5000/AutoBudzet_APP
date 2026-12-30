package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Odstęp między tysiącami; w dużych liczbach tylko by je rozrywał. */
private val thousands = Regex("(?<=\\d)[ \u00A0](?=\\d{3})")

fun tight(text: String): String = text.replace(thousands, "")

/** Największa liczba na ekranie, pisana bez odstępu w tysiącach; gdy się nie mieści w wierszu, jest pisana mniejszą czcionką. */
@Composable
fun BigNumber(text: String, modifier: Modifier = Modifier, size: Int = 58, color: Color = App.colors.ink) {
    Text(
        tight(text), modifier, color = color, autoSize = TextAutoSize.StepBased((size / 2).sp, size.sp, 1.sp), lineHeight = 1.05.em,
        letterSpacing = (-0.03).em, fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false,
    )
}

/** Główny przycisk ekranu ([primary]) albo przycisk z obwódką. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    minHeight: Dp = 62.dp,
    color: Color = App.colors.accent,
    icon: ImageVector? = null,
) {
    val size = modifier.heightIn(min = minHeight)
    val padding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
    val label = @Composable {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
        }
        val font = if (minHeight >= 54.dp) 19.sp else 16.sp
        // Jedno słowo zmniejsza się, zamiast złamać się w połowie
        val word = ' ' !in text
        Text(
            text, fontSize = font, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, softWrap = !word, maxLines = if (word) 1 else Int.MAX_VALUE,
            autoSize = if (word) TextAutoSize.StepBased(9.sp, font, 0.5.sp) else null,
        )
    }
    if (primary) {
        val colors = ButtonDefaults.buttonColors(
            containerColor = color, contentColor = Color.White,
            disabledContainerColor = App.colors.surface, disabledContentColor = App.colors.secondary,
        )
        Button(onClick, size, enabled, AppShape, colors, contentPadding = padding) { label() }
    } else {
        val colors = ButtonDefaults.outlinedButtonColors(contentColor = App.colors.ink, disabledContentColor = App.colors.secondary)
        OutlinedButton(
            onClick, size, enabled, AppShape, colors, border = BorderStroke(1.dp, if (enabled) App.colors.ink else App.colors.line),
            contentPadding = padding,
        ) { label() }
    }
}

/** Objaśnienie pod polami albo liczbami. */
@Composable
fun Note(text: String, color: Color = App.colors.secondary) = Text(text, color = color, fontSize = 15.sp, lineHeight = 21.sp)

/** Miejsce na dane, które się jeszcze czytają. Zwykle to ułamek sekundy, więc napis pojawia się dopiero wtedy, gdy trwa to dłużej. */
@Composable
fun Waiting(modifier: Modifier = Modifier) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(600)
        late = true
    }
    if (late) Text("Wczytuję…", modifier.padding(MARGIN), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp)
}

/** Napisy w miejscu, które nie może się powiększyć: rosną razem z czcionką telefonu, ale najwyżej [most] razy, bo dalej byłyby ucięte. */
@Composable
fun FontUpTo(most: Float, content: @Composable () -> Unit) {
    val system = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(system.density, system.fontScale.coerceAtMost(most)), content = content)
}
