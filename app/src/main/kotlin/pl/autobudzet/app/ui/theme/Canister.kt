package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val body = PathParser().parsePathString("M14 28h52l32 28v52a10 10 0 0 1-10 10H16A10 10 0 0 1 6 108V36a8 8 0 0 1 8-8z").toPath()
private const val TOP = 28f
private const val BOTTOM = 118f

/** Kanister z makiety, napełniony w części [part]. Obok zawsze stoi liczba, więc czytnik ekranu go pomija. */
@Composable
fun Canister(part: Float) = Canvas(Modifier.size(104.dp, 124.dp)) {
    scale(density, Offset.Zero) {
        drawRoundRect(App.colors.secondary, Offset(16f, 4f), Size(34f, 18f), CornerRadius(5f))
        drawPath(body, App.colors.bar)
        clipPath(body) {
            val height = (BOTTOM - TOP) * part.coerceIn(0f, 1f)
            drawRect(App.colors.accent, Offset(0f, BOTTOM - height), Size(104f, height))
        }
        drawLine(Color.White, Offset(66f, 48f), Offset(80f, 60f), strokeWidth = 13f, cap = StrokeCap.Round)
    }
}
