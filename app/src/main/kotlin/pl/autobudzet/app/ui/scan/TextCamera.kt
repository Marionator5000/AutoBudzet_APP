package pl.autobudzet.app.ui.scan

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
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import pl.autobudzet.core.ScannedLine

/** Podgląd z aparatu, który z każdej klatki oddaje odczytane wiersze, w pikselach podglądu. W testach zastępują go gotowe wiersze. */
interface TextCamera {
    @Composable
    fun Preview(torch: Boolean, onText: (List<ScannedLine>) -> Unit, modifier: Modifier)
}

/** Obraz nie opuszcza telefonu i nigdzie się nie zapisuje; model do odczytu jest w aplikacji. */
object PhoneCamera : TextCamera {
    /** Domyślne 640 na 480 to za mało na drobny druk paragonu. */
    private val resolution = ResolutionSelector.Builder()
        .setResolutionStrategy(ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()

    @Composable
    override fun Preview(torch: Boolean, onText: (List<ScannedLine>) -> Unit, modifier: Modifier) {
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
                    report(lines.mapNotNull { line -> line.boundingBox?.let { ScannedLine(line.text, it.left, it.top, it.height()) } })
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
