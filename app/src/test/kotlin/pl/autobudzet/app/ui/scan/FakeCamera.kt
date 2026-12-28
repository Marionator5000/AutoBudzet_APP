package pl.autobudzet.app.ui.scan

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

    var zoom = 0f
        private set

    /** Tyle klatek, ile trzeba, żeby odczyt się ustalił. */
    fun see(lines: List<ScannedLine>, frames: Int = 3) = repeat(frames) { report!!(lines) }

    @Composable
    override fun Preview(torch: Boolean, zoom: Float, onText: (List<ScannedLine>) -> Unit, modifier: Modifier) {
        SideEffect { report = onText; this.torch = torch; this.zoom = zoom }
        Box(modifier.background(Color.DarkGray).semantics { contentDescription = "Podgląd" })
    }
}
