package pl.autobudzet.app.ui.scan

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import androidx.compose.ui.geometry.Offset
import com.google.mlkit.vision.text.Text
import kotlin.math.abs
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
 * a wyświetlacz świeci w ciemności. [photo] stoi już prosto. [recognize] zwraca wiersze w pikselach obrazu, który dostało.
 */
suspend fun readPhoto(photo: Bitmap, aim: Offset, recognize: suspend (Bitmap) -> List<ScannedLine>): Photo {
    val scale = minOf(1f, SHOWN_SIDE.toFloat() / maxOf(photo.width, photo.height))
    val shown = photo.resized(Rect(0, 0, photo.width, photo.height), scale)
    val part = around(photo, aim)
    // W dużym zdjęciu cyfry są duże i bez powiększania
    val zoom = minOf(CLOSER, SHOWN_SIDE.toFloat() / maxOf(part.width(), part.height()))
    val closer = photo.resized(part, zoom).also(::stretchContrast)
    val whole = recognize(shown)
    val middle = recognize(closer).moved(part.left * scale, part.top * scale, scale / zoom)
    return Photo(shown, listOf(whole, middle))
}

/** Połowa szerokości i ćwierć wysokości wokół miejsca, na które celowano. */
private fun around(photo: Bitmap, aim: Offset): Rect {
    val width = photo.width / 2
    val height = photo.height / 4
    val left = (photo.width * aim.x - width / 2).roundToInt().coerceIn(0, photo.width - width)
    val top = (photo.height * aim.y - height / 2).roundToInt().coerceIn(0, photo.height - height)
    return Rect(left, top, left + width, top + height)
}

/** Obraz z aparatu postawiony prosto i przycięty do tego, co widać w podglądzie; [turn] mówi, o ile stopni w prawo go obrócić. */
internal fun Bitmap.upright(seen: Rect, turn: Int): Bitmap {
    val whole = Rect(0, 0, width, height)
    val part = Rect(seen).takeIf { it.intersect(whole) } ?: whole
    return Bitmap.createBitmap(this, part.left, part.top, part.width(), part.height(), Matrix().apply { postRotate(turn.toFloat()) }, true)
}

private fun Bitmap.resized(part: Rect, scale: Float): Bitmap {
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
    val stretched = IntArray(256) {
        val grey = ((it - low) * 255 / range).coerceIn(0, 255)
        0xFF shl 24 or (grey shl 16) or (grey shl 8) or grey
    }
    for (i in pixels.indices) pixels[i] = stretched[pixels[i]]
    image.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
}

internal fun List<Text.Line>.scanned(): List<ScannedLine> = mapNotNull { line -> line.cornerPoints?.let { scannedLine(line.text, it) } }

/** Wiersz ze zdjęcia podzielony tam, gdzie między słowami jest duża przerwa, więc ikona obok przebiegu nie przesuwa jego miejsca. */
internal fun Text.Line.pieces(): List<ScannedLine> {
    val line = cornerPoints?.let { scannedLine(text, it) } ?: return emptyList()
    return line.pieces(elements.mapNotNull { word -> word.cornerPoints?.let { scannedLine(word.text, it) } })
}

internal fun ScannedLine.pieces(words: List<ScannedLine>): List<ScannedLine> {
    // Wiersz stojący pionowo ma słowa jedno nad drugim
    if (words.isEmpty() || abs(slope) > 1) return listOf(this)
    val pieces = mutableListOf(mutableListOf(words.first()))
    words.zipWithNext { word, next -> if (next.left - (word.left + word.width) > height * WIDE_GAP) pieces += mutableListOf(next) else pieces.last() += next }
    return pieces.map { piece ->
        val left = piece.first().left
        ScannedLine(piece.joinToString(" ") { it.text }, left, piece.sumOf { it.top } / piece.size, height, piece.last().run { this.left + width } - left, slope)
    }
}

/** Zwykły odstęp między słowami to około jednej trzeciej wysokości liter. */
private const val WIDE_GAP = 0.8f

/** Miejsca z wycinka przeliczone na obraz, z którego go wzięto. */
internal fun List<ScannedLine>.moved(left: Float, top: Float, scale: Float): List<ScannedLine> = map {
    it.copy(left = (left + it.left * scale).roundToInt(), top = (top + it.top * scale).roundToInt(), height = (it.height * scale).roundToInt(), width = (it.width * scale).roundToInt())
}
