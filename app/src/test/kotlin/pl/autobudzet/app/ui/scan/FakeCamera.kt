package pl.autobudzet.app.ui.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as Colors
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import pl.autobudzet.core.ScannedLine

/** Aparat, który widzi to, co poda test. */
class FakeCamera : TextCamera {
    private var report: ((List<ScannedLine>) -> Unit)? = null
    var torch = false
        private set
    var lens = Lens(0f)
        private set
    var searching = false
        private set

    /** Co będzie na następnym zdjęciu; null, gdy ma się nie udać. */
    var shot: Photo? = null

    /** Tyle klatek, ile trzeba, żeby odczyt się ustalił. */
    fun see(lines: List<ScannedLine>, frames: Int = 3) = repeat(frames) { report!!(lines) }

    @Composable
    override fun Preview(torch: Boolean, lens: Lens, searching: Boolean, onText: (List<ScannedLine>) -> Unit, modifier: Modifier) {
        SideEffect {
            report = onText
            this.torch = torch
            this.searching = searching
            if (this.lens !== lens) lens.most = 8f
            this.lens = lens
            lens.zoom = { lens.ratio = it }
            lens.shutter = { shot }
        }
        Box(modifier.background(Color.DarkGray).semantics { contentDescription = "Podgląd" })
    }
}

/** Zmyślone zdjęcie licznika 1500 na 2000 pikseli z podanymi napisami; każdy jest też odczytanym wierszem. */
fun dashboard(vararg texts: Triple<String, Int, Int>): Photo {
    val image = Bitmap.createBitmap(1500, 2000, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply { color = Colors.WHITE; textSize = 40f; isAntiAlias = true }
    val lines = Canvas(image).run {
        drawColor(Colors.rgb(28, 22, 40))
        drawLine(0f, 1080f, 1500f, 1080f, paint)
        texts.map { (text, x, y) -> drawText(text, x.toFloat(), y + 34f, paint); ScannedLine(text, x, y, 40, paint.measureText(text).toInt()) }
    }
    return Photo(image, listOf(lines))
}
