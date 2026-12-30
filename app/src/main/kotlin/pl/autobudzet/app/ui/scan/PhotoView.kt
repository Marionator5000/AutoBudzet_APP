package pl.autobudzet.app.ui.scan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.roundToInt
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.SeenNumber

/** Tyle razy można powiększyć zdjęcie względem tego, przy którym widać je całe. */
private const val CLOSEST = 12f

/** Android przyjmuje najwyżej 31 czynności dla czytnika ekranu. */
private const val MOST_ACTIONS = 24

/** Zdjęcie [scale] razy większe niż jego piksele, przesunięte o [shift]. */
private data class Place(val scale: Float, val shift: Offset) {
    fun rect(number: SeenNumber): Rect = Rect(Offset(number.left * scale, number.top * scale) + shift, Size(number.width * scale, number.height * scale))
}

/** Zdjęcie do powiększania palcami. Liczby są w ramkach; dotknięcie wybiera najbliższą, a [chosen] ma ramkę czerwoną. */
@Composable
internal fun PhotoView(photo: Photo, numbers: List<SeenNumber>, chosen: SeenNumber?, aim: Offset, onPick: (SeenNumber) -> Unit, modifier: Modifier) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Ustawienie po obrocie palcami; puste, dopóki nikt zdjęcia nie ruszył
    var moved by remember(photo) { mutableStateOf<Place?>(null) }
    val image = remember(photo) { photo.image.asImageBitmap() }
    val start = remember(photo, size) { start(photo, numbers, chosen, aim, size) }
    val place by rememberUpdatedState(moved ?: start)
    val whole by rememberUpdatedState(whole(photo, size))
    val pick by rememberUpdatedState(onPick)
    val description = "Zdjęcie licznika. " + if (numbers.isEmpty()) "Nie widać na nim liczb." else "Liczby: ${numbers.joinToString { Numbers.km(it.km) }}."
    Canvas(
        modifier.onSizeChanged { size = it }.semantics {
            contentDescription = description
            customActions = numbers.take(MOST_ACTIONS).map { CustomAccessibilityAction("Wybierz ${Numbers.km(it.km)} km") { pick(it); true } }
        }.pointerInput(photo) {
            detectTransformGestures { at, pan, zoom, _ ->
                val scale = (place.scale * zoom).coerceIn(whole, whole * CLOSEST)
                moved = Place(scale, kept(at - (at - place.shift) * (scale / place.scale) + pan, scale, photo, size))
            }
        }.pointerInput(photo, numbers) {
            detectTapGestures { at ->
                // Ramki bywają małe, więc liczy się też dotknięcie tuż obok
                numbers.minByOrNull { place.rect(it).distance(at) }?.takeIf { place.rect(it).distance(at) <= 28.dp.toPx() }?.let(pick)
            }
        },
    ) {
        val shown = place
        drawImage(
            image, dstOffset = IntOffset(shown.shift.x.roundToInt(), shown.shift.y.roundToInt()),
            dstSize = IntSize((image.width * shown.scale).roundToInt(), (image.height * shown.scale).roundToInt()), filterQuality = FilterQuality.Medium,
        )
        numbers.forEach { number ->
            val on = number == chosen
            val box = shown.rect(number).inflate(8.dp.toPx())
            drawRoundRect(if (on) App.colors.accent else Color.White, box.topLeft, box.size, CornerRadius(10.dp.toPx()), Stroke((if (on) 4.dp else 2.dp).toPx()))
        }
    }
}

private fun Rect.distance(to: Offset) = hypot(maxOf(left - to.x, to.x - right, 0f), maxOf(top - to.y, to.y - bottom, 0f))

/** Skala, przy której zdjęcie wypełnia cały widok. */
private fun whole(photo: Photo, size: IntSize) = maxOf(size.width.toFloat() / photo.image.width, size.height.toFloat() / photo.image.height)

/** Na początek z bliska: przebieg, a gdy go nie ma, wszystkie liczby albo miejsce, na które celowano. */
private fun start(photo: Photo, numbers: List<SeenNumber>, chosen: SeenNumber?, aim: Offset, size: IntSize): Place {
    val whole = whole(photo, size)
    val shown = chosen?.let(::listOf) ?: numbers
    val middle: Offset
    val scale: Float
    if (shown.isEmpty()) {
        middle = Offset(photo.image.width * aim.x, photo.image.height * aim.y)
        scale = whole * 2
    } else {
        val left = shown.minOf { it.left }
        val right = shown.maxOf { it.left + it.width }
        middle = Offset((left + right) / 2f, (shown.minOf { it.top } + shown.maxOf { it.top + it.height }) / 2f)
        // Jedna liczba zajmuje jedną trzecią szerokości, a kilka prawie całą
        scale = size.width * (if (chosen != null) 0.34f else 0.8f) / maxOf(right - left, 1)
    }
    val fitting = scale.coerceIn(whole, whole * CLOSEST)
    return Place(fitting, kept(Offset(size.width / 2f, size.height / 2f) - middle * fitting, fitting, photo, size))
}

/** Zdjęcie nie odsuwa się od brzegów widoku. */
private fun kept(shift: Offset, scale: Float, photo: Photo, size: IntSize) = Offset(
    shift.x.coerceIn(minOf(size.width - photo.image.width * scale, 0f), 0f), shift.y.coerceIn(minOf(size.height - photo.image.height * scale, 0f), 0f),
)
