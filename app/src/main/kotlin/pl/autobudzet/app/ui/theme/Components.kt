package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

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
        Text(text, fontSize = if (minHeight >= 54.dp) 19.sp else 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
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
