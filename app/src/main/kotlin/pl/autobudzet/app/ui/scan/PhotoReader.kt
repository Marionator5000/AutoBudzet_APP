package pl.autobudzet.app.ui.scan

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect as AndroidRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.roundToInt
import pl.autobudzet.core.ScannedLine

/** Zdjęcie, które widać na ekranie, i wiersze odczytane z niego kilka razy, zawsze w jego pikselach. */
class Photo(val image: Bitmap, val passes: List<List<ScannedLine>>)

/** Dłuższy bok zdjęcia na ekranie; tyle wystarcza też do odczytu całości. */
private const val SHOWN_SIDE = 2000

/** Ile razy powiększa się wycinek ze środka, zanim się go odczyta. */
private const val CLOSER = 2f

/**
 * Czyta zdjęcie w całości, a potem jeszcze raz sam środek wokół [aim], powiększony i z mocniejszym kontrastem: cyfry przebiegu są drobne,
 * a wyświetlacz świeci w ciemności. [photo] stoi już prosto. [recognize] zwraca wiersze z rogami w pikselach obrazu, który dostało.
 */
suspend fun readPhoto(photo: Bitmap, aim: Offset, recognize: suspend (Bitmap) -> List<Text.Line>): Photo {
    val scale = minOf(1f, SHOWN_SIDE.toFloat() / maxOf(photo.width, photo.height))
    val shown = photo.resized(AndroidRect(0, 0, photo.width, photo.height), scale)
    val part = around(photo, aim)
    val closer = photo.resized(part, CLOSER).also(::stretchContrast)
    val whole = recognize(shown).scanned()
    val middle = recognize(closer).scanned().moved(part.left * scale, part.top * scale, scale / CLOSER)
    return Photo(shown, listOf(whole, middle))
}

/** Połowa szerokości i ćwierć wysokości wokół miejsca, na które celowano. */
private fun around(photo: Bitmap, aim: Offset): AndroidRect {
    val width = photo.width / 2
    val height = photo.height / 4
    val left = (photo.width * aim.x - width / 2).roundToInt().coerceIn(0, photo.width - width)
    val top = (photo.height * aim.y - height / 2).roundToInt().coerceIn(0, photo.height - height)
    return AndroidRect(left, top, left + width, top + height)
}

/** Wycinek jednej klatki z podglądu: sama ramka, powiększona i z mocniejszym kontrastem, albo cały obraz. [x], [y], [width] i [height] mówią, jaką częścią podglądu jest. */
internal class LivePart private constructor(val image: Bitmap, private val x: Float, private val y: Float, private val width: Float, private val height: Float) {
    /** Wiersze w pikselach podglądu. */
    fun lines(read: List<ScannedLine>, viewWidth: Int, viewHeight: Int): List<ScannedLine> = read.moved(x * viewWidth, y * viewHeight, width * viewWidth / image.width)

    companion object {
        /** Cyfry na samym brzegu ramki też muszą być widoczne w całości. */
        private const val MARGIN = 0.35f

        fun of(picture: Bitmap, frame: Rect?): LivePart {
            if (frame == null) return LivePart(picture, 0f, 0f, 1f, 1f)
            val margin = frame.height * MARGIN
            val left = (frame.left * picture.width).toInt().coerceIn(0, picture.width - 1)
            val top = ((frame.top - margin) * picture.height).toInt().coerceIn(0, picture.height - 1)
            val right = (frame.right * picture.width).toInt().coerceIn(left + 1, picture.width)
            val bottom = ((frame.bottom + margin) * picture.height).toInt().coerceIn(top + 1, picture.height)
            val image = picture.resized(AndroidRect(left, top, right, bottom), CLOSER).also(::stretchContrast)
            return LivePart(image, left.toFloat() / picture.width, top.toFloat() / picture.height, (right - left).toFloat() / picture.width, (bottom - top).toFloat() / picture.height)
        }
    }
}

private fun Bitmap.resized(part: AndroidRect, scale: Float): Bitmap {
    val small = Bitmap.createBitmap(this, part.left, part.top, part.width(), part.height(), Matrix().apply { postScale(scale, scale) }, true)
    // Bez zmiany rozmiaru system oddaje ten sam obraz, a wycinek zaraz się przerabia
    return if (small === this || !small.isMutable) small.copy(Bitmap.Config.ARGB_8888, true) else small
}

/** Szary obraz, w którym najciemniejsze miejsca są czarne, a najjaśniejsze białe; po jednym procencie z obu stron się nie liczy. */
internal fun stretchContrast(image: Bitmap) {
    val pixels = IntArray(image.width * image.height)
    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    val counts = IntArray(256)
    for (i in pixels.indices) {
        val p = pixels[i]
        val grey = ((p shr 16 and 0xFF) * 77 + (p shr 8 and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
        counts[grey]++
        pixels[i] = grey
    }
    val margin = pixels.size / 100
    var sum = 0
    val low = counts.indices.first { sum += counts[it]; sum > margin }
    sum = 0
    val high = counts.indices.reversed().first { sum += counts[it]; sum > margin }
    val range = maxOf(high - low, 1)
    for (i in pixels.indices) {
        val grey = ((pixels[i] - low) * 255 / range).coerceIn(0, 255)
        pixels[i] = 0xFF shl 24 or (grey shl 16) or (grey shl 8) or grey
    }
    image.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
}

internal fun List<Text.Line>.scanned(): List<ScannedLine> = mapNotNull { line -> line.cornerPoints?.let { scannedLine(line.text, it) } }

/** Miejsca z wycinka przeliczone na obraz, z którego go wzięto. */
private fun List<ScannedLine>.moved(left: Float, top: Float, scale: Float): List<ScannedLine> = map {
    it.copy(left = (left + it.left * scale).roundToInt(), top = (top + it.top * scale).roundToInt(), height = (it.height * scale).roundToInt(), width = (it.width * scale).roundToInt())
}
