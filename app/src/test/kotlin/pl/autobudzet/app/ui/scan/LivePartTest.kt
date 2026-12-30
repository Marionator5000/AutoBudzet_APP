package pl.autobudzet.app.ui.scan

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.core.ScannedLine

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LivePartTest {
    private val frame = Rect(0.1f, 0.4f, 0.9f, 0.5f)

    /** Klatka z aparatu z jasnym napisem w podanym miejscu, na tle szarym jak zegary. */
    private fun picture(left: Int, top: Int, width: Int, height: Int) = Bitmap.createBitmap(1000, 1500, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply {
            drawColor(Color.rgb(60, 60, 60))
            drawRect(left.toFloat(), top.toFloat(), (left + width).toFloat(), (top + height).toFloat(), Paint().apply { color = Color.rgb(170, 170, 170) })
        }
    }

    /** Udaje rozpoznawanie: zwraca miejsce jasnego napisu na obrazie, który dostało. */
    private fun read(image: Bitmap): ScannedLine {
        val bright = (0 until image.height).flatMap { y -> (0 until image.width).filter { x -> Color.red(image.getPixel(x, y)) > 128 }.map { x -> x to y } }
        val left = bright.minOf { it.first }
        val top = bright.minOf { it.second }
        return ScannedLine("40 200 km", left = left, top = top, height = bright.maxOf { it.second } - top + 1, width = bright.maxOf { it.first } - left + 1)
    }

    private fun assertPlace(left: Int, top: Int, width: Int, height: Int, line: ScannedLine) =
        assertTrue("$line", listOf(left - line.left, top - line.top, width - line.width, height - line.height).all { abs(it) <= 1 })

    @Test
    fun `liczba z ramki trafia w to samo miejsce podgladu`() {
        val part = LivePart.of(picture(left = 600, top = 660, width = 160, height = 40), frame)
        // Podgląd jest dwa razy mniejszy od klatki
        assertPlace(300, 330, 80, 20, part.lines(listOf(read(part.image)), 500, 750).single())
    }

    @Test
    fun `cyfry z ramki sa powiekszone i maja pelny kontrast`() {
        val image = LivePart.of(picture(left = 600, top = 660, width = 160, height = 40), frame).image
        val line = read(image)
        assertEquals(1600, image.width)
        assertTrue("$line", line.height >= 78)
        assertEquals(255, Color.red(image.getPixel(line.left + 20, line.top + 20)))
        assertEquals(0, Color.red(image.getPixel(2, 2)))
    }

    @Test
    fun `liczba na samym brzegu ramki jest widoczna w calosci`() {
        val part = LivePart.of(picture(left = 200, top = 575, width = 160, height = 40), frame)
        assertPlace(200, 575, 160, 40, part.lines(listOf(read(part.image)), 1000, 1500).single())
    }

    @Test
    fun `bez ramki czyta sie cala klatke`() {
        val part = LivePart.of(picture(left = 30, top = 1400, width = 300, height = 50), null)
        assertEquals(1000 to 1500, part.image.width to part.image.height)
        assertPlace(15, 700, 150, 25, part.lines(listOf(read(part.image)), 500, 750).single())
    }

    @Test
    fun `ramka wystajaca poza klatke nie psuje odczytu`() {
        val part = LivePart.of(picture(left = 100, top = 20, width = 200, height = 40), Rect(-0.1f, -0.05f, 1.2f, 0.06f))
        assertPlace(100, 20, 200, 40, part.lines(listOf(read(part.image)), 1000, 1500).single())
    }
}
