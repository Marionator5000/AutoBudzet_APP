package pl.autobudzet.app.ui.scan

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.core.ScannedLine

/** Aparat w telefonie leży na boku i widzi więcej niż podgląd, a miejsce liczby musi się zgadzać z ramką na ekranie. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureTest {
    /** To, co osoba widzi na ekranie: podgląd 300 na 400 z jasnym napisem 80 na 20 w punkcie 200, 330. */
    private fun assertSeen(sensor: Bitmap, seen: Rect, turn: Int) {
        val image = sensor.upright(seen, turn)
        assertEquals("$turn°", 600 to 800, image.width to image.height)
        val line = listOf(bright(image)).moved(0f, 0f, 300f / image.width).single()
        assertTrue("$turn°: $line", listOf(200 - line.left, 330 - line.top, 80 - line.width, 20 - line.height).all { abs(it) <= 1 })
    }

    private fun sensor(width: Int, height: Int, text: Rect) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply {
            drawColor(Color.BLACK)
            drawRect(text, Paint().apply { color = Color.WHITE })
        }
    }

    /** Udaje rozpoznawanie: miejsce jasnego napisu na obrazie, który dostało. */
    private fun bright(image: Bitmap): ScannedLine {
        val points = (0 until image.height).flatMap { y -> (0 until image.width).filter { x -> Color.red(image.getPixel(x, y)) > 128 }.map { x -> x to y } }
        val left = points.minOf { it.first }
        val top = points.minOf { it.second }
        return ScannedLine("40 200 km", left = left, top = top, height = points.maxOf { it.second } - top + 1, width = points.maxOf { it.first } - left + 1)
    }

    @Test
    fun `telefon pionowo - obraz lezy na boku i jest szerszy niz podglad`() {
        // Prosty obraz ma 600 na 800, napis w 400, 660 o rozmiarze 160 na 40; na boku x to dawne y, a y to 600 - x
        assertSeen(sensor(800, 720, Rect(660, 60 + 40, 700, 60 + 200)), Rect(0, 60, 800, 660), 90)
    }

    @Test
    fun `telefon obrocony - obraz bez obrotu, do gory nogami i na drugim boku`() {
        assertSeen(sensor(600, 800, Rect(400, 660, 560, 700)), Rect(0, 0, 600, 800), 0)
        assertSeen(sensor(600, 800, Rect(40, 100, 200, 140)), Rect(0, 0, 600, 800), 180)
        assertSeen(sensor(800, 600, Rect(100, 400, 140, 560)), Rect(0, 0, 800, 600), 270)
    }

    /** Czyta zdjęcie o podanych wymiarach z napisem w tym samym miejscu, trochę powyżej środka. */
    private fun assertPhoto(width: Int, height: Int, longest: Int) = runBlocking {
        val photo = sensor(width, height, Rect(width * 60 / 100, height * 32 / 100, width * 70 / 100, height * 34 / 100))
        val sizes = mutableListOf<Int>()
        val read = readPhoto(photo, Offset(0.5f, 0.34f)) { image -> sizes += maxOf(image.width, image.height); listOf(bright(image)) }
        assertEquals("$width×$height", listOf(minOf(2000, height), longest), sizes)
        val (whole, middle) = read.passes.map { it.single() }
        assertEquals(read.image.height * 32f / 100, whole.top.toFloat(), 2f)
        assertTrue("$width×$height: $whole i $middle", listOf(whole.left - middle.left, whole.top - middle.top, whole.width - middle.width, whole.height - middle.height).all { abs(it) <= 2 })
    }

    @Test
    fun `oba odczyty zdjecia wskazuja to samo miejsce, a wycinek nie jest wiekszy niz trzeba`() {
        assertPhoto(900, 1200, longest = 900)
        assertPhoto(1500, 2000, longest = 1500)
        assertPhoto(3000, 4000, longest = 2000)
    }

    @Test
    fun `ikona obok przebiegu nie przesuwa jego miejsca`() {
        fun word(text: String, left: Int, width: Int) = ScannedLine(text, left, 541, 34, width)
        val line = word("feh 8 135 km", 366, 240)
        assertEquals("ikona, szeroka przerwa i przebieg", listOf(word("feh", 366, 66), word("8 135 km", 476, 130)), line.pieces(listOf(word("feh", 366, 66), word("8", 476, 14), word("135", 500, 50), word("km", 564, 42))))
        assertEquals("podpis licznika dziennego zostaje przy liczbie", listOf("trip 941.2 km"), word("trip 941.2 km", 0, 300).pieces(listOf(word("trip", 0, 60), word("941.2", 72, 110), word("km", 192, 40))).map { it.text })
        assertEquals("bez słów", listOf(line), line.pieces(emptyList()))
        val upright = line.copy(slope = 5.0)
        assertEquals("wiersz pionowy", listOf(upright), upright.pieces(listOf(word("feh", 0, 66), word("km", 400, 42))))
    }

    @Test
    fun `bez wspolnej czesci z podgladem zostaje caly obraz`() {
        val image = sensor(800, 600, Rect(0, 0, 10, 10)).upright(Rect(900, 900, 950, 950), 90)
        assertEquals(600 to 800, image.width to image.height)
    }
}
