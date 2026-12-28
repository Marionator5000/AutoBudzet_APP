package pl.autobudzet.app.ui.scan

import android.graphics.Point
import android.util.Size
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import pl.autobudzet.core.ScannedLine

/** Podgląd z aparatu, który z każdej klatki oddaje odczytane wiersze, w pikselach podglądu. W testach zastępują go gotowe wiersze. */
interface TextCamera {
    /** [zoom] to przybliżenie na początek; palcami można je zmienić. */
    @Composable
    fun Preview(torch: Boolean, zoom: Float, onText: (List<ScannedLine>) -> Unit, modifier: Modifier)
}

/** Obraz nie opuszcza telefonu i nigdzie się nie zapisuje; model do odczytu jest w aplikacji. */
object PhoneCamera : TextCamera {
    /** Domyślne 640 na 480 to za mało na drobny druk paragonu. */
    private val resolution = ResolutionSelector.Builder()
        .setResolutionStrategy(ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()

    @Composable
    override fun Preview(torch: Boolean, zoom: Float, onText: (List<ScannedLine>) -> Unit, modifier: Modifier) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val report by rememberUpdatedState(onText)
        val controller = remember {
            LifecycleCameraController(context).apply {
                cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                imageAnalysisResolutionSelector = resolution
            }
        }
        DisposableEffect(controller, owner) {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val main = ContextCompat.getMainExecutor(context)
            controller.setImageAnalysisAnalyzer(
                main,
                MlKitAnalyzer(listOf(recognizer), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, main) { result ->
                    val lines = result.getValue(recognizer)?.textBlocks.orEmpty().flatMap { it.lines }
                    report(lines.mapNotNull { line -> line.cornerPoints?.let { scannedLine(line.text, it) } })
                },
            )
            controller.bindToLifecycle(owner)
            onDispose {
                controller.unbind()
                controller.clearImageAnalysisAnalyzer()
                recognizer.close()
            }
        }
        LaunchedEffect(torch) { controller.enableTorch(torch) }
        fun zoomIn() {
            controller.setZoomRatio(minOf(zoom, controller.zoomState.value?.maxZoomRatio ?: zoom))
        }
        LaunchedEffect(zoom) { zoomIn() }
        // Aparat wyłączony w tle wraca bez przybliżenia
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { zoomIn() }
        AndroidView(
            factory = {
                PreviewView(it).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    // Zwykły widok zamiast osobnej powierzchni, żeby zaokrąglone rogi przycinały też obraz
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    this.controller = controller
                }
            },
            modifier,
        )
    }
}

/** Rogi idą od lewego górnego zgodnie z zegarem, także w przekrzywionym wierszu; zwykła ramka byłaby wtedy za wysoka. */
fun scannedLine(text: String, corners: Array<Point>): ScannedLine {
    val (first, second, _, last) = corners
    val dx = (second.x - first.x).toDouble()
    val dy = (second.y - first.y).toDouble()
    val width = hypot(dx, dy).roundToInt()
    val height = hypot((last.x - first.x).toDouble(), (last.y - first.y).toDouble()).roundToInt()
    return ScannedLine(
        text, left = corners.sumOf { it.x } / 4 - width / 2, top = corners.sumOf { it.y } / 4 - height / 2, height = height, width = width,
        slope = if (abs(dx) < 1) 0.0 else dy / dx,
    )
}
