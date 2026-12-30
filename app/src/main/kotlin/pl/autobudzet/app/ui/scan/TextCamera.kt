package pl.autobudzet.app.ui.scan

import android.graphics.Bitmap
import android.graphics.Point
import android.util.Size
import android.view.View
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.FocusMeteringResult
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.autobudzet.core.ScannedLine

/** Podgląd z aparatu, który z każdej klatki oddaje odczytane wiersze, w pikselach podglądu. W testach zastępują go gotowe wiersze. */
interface TextCamera {
    /** [searching]: na liczniku jeszcze nic nie widać, więc aparat szuka ostrości i jasności, przy których widać świecące cyfry. */
    @Composable
    fun Preview(torch: Boolean, lens: Lens, searching: Boolean, onText: (List<ScannedLine>) -> Unit, modifier: Modifier)
}

/** Przybliżenie i spust. Ekran mówi, czego chce, a aparat, co da się zrobić. [first] to przybliżenie na początek; palcami można je zmienić. */
class Lens(val first: Float) {
    var ratio by mutableFloatStateOf(first)
        internal set

    /** Największe, na jakie pozwala telefon. */
    var most by mutableFloatStateOf(first)
        internal set

    /** Miejsce, na które się celuje, jako część szerokości i wysokości obrazu. */
    var aim by mutableStateOf(Offset(0.5f, 0.5f))
    internal var wanted = first
        private set
    internal var zoom: ((Float) -> Unit)? = null
    internal var shutter: (suspend () -> Photo?)? = null

    fun zoomTo(ratio: Float) {
        wanted = ratio
        zoom?.invoke(ratio)
    }

    /** Null, gdy zdjęcie się nie udało. */
    suspend fun shoot(): Photo? = shutter?.invoke()
}

/** Obraz nie opuszcza telefonu i nigdzie się nie zapisuje; model do odczytu jest w aplikacji. */
object PhoneCamera : TextCamera {
    /** Domyślne 640 na 480 to za mało na drobny druk paragonu. */
    private val resolution = ResolutionSelector.Builder()
        .setResolutionStrategy(ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()

    /** O ile ciemniej niż zwykle: wokół świecących cyfr jest czarno, więc aparat sam rozjaśnia obraz, aż cyfry się rozlewają. */
    private val DARKER = listOf(-0.7f, -1.7f, 0f)
    private const val TRY_MS = 2_500L
    private const val FOCUS_MS = 1_500L
    private const val START_MS = 5_000L

    /** Gdy aparat zawiesi się w trakcie, zdjęcie się nie udało i można spróbować jeszcze raz. */
    private const val PHOTO_MS = 10_000L

    /** Dwanaście milionów punktów wystarcza na najmniejsze cyfry; pełne 48 nie zmieściłoby się w pamięci. */
    private val photoSize = ResolutionSelector.Builder()
        .setResolutionStrategy(ResolutionStrategy(Size(4000, 3000), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()

    @Composable
    override fun Preview(torch: Boolean, lens: Lens, searching: Boolean, onText: (List<ScannedLine>) -> Unit, modifier: Modifier) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val report by rememberUpdatedState(onText)
        val controller = remember {
            LifecycleCameraController(context).apply {
                cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS or CameraController.IMAGE_CAPTURE)
                imageAnalysisResolutionSelector = resolution
                imageCaptureResolutionSelector = photoSize
                imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                // Ekran jest przy skanowaniu zablokowany, więc obraz ma leżeć tak jak podgląd, także w telefonie obróconym na bok
                isAutoRotationEnabled = false
            }
        }
        val view = remember {
            PreviewView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                // Zwykły widok zamiast osobnej powierzchni, żeby zaokrąglone rogi przycinały też obraz
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
            }
        }
        // Zdjęcie ma pierwszeństwo, więc w tym czasie podgląd się nie czyta
        val shooting = remember { AtomicBoolean() }
        DisposableEffect(controller, owner) {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val main = ContextCompat.getMainExecutor(context)
            val reading = Executors.newSingleThreadExecutor()
            // Gotowy MlKitAnalyzer podaje miejsca tekstu obrócone o ćwierć obrotu względem podglądu, więc przebieg wypadał poza ramką
            controller.setImageAnalysisAnalyzer(reading) { picture ->
                if (shooting.get()) return@setImageAnalysisAnalyzer picture.close()
                val image = try {
                    picture.upright()
                } catch (_: RuntimeException) {
                    // Pojedyncza zepsuta klatka; za chwilę przyjdzie następna
                    return@setImageAnalysisAnalyzer picture.close()
                }
                // Następna klatka przychodzi dopiero po zamknięciu tej
                recognizer.process(InputImage.fromBitmap(image, 0)).addOnCompleteListener(main) { done ->
                    picture.close()
                    if (done.isSuccessful) report(done.result.textBlocks.flatMap { it.lines }.scanned().moved(0f, 0f, view.width.toFloat() / image.width))
                }
            }
            controller.bindToLifecycle(owner)
            onDispose {
                controller.unbind()
                controller.clearImageAnalysisAnalyzer()
                reading.shutdown()
                recognizer.close()
            }
        }
        LaunchedEffect(torch) { controller.enableTorch(torch) }
        val lit by rememberUpdatedState(torch)
        val exposure = remember { FloatArray(1) }
        fun brightness(ev: Float) {
            exposure[0] = ev
            controller.brightness(ev)
        }
        DisposableEffect(controller, owner, lens) {
            fun zoom(ratio: Float) {
                controller.setZoomRatio(minOf(ratio, controller.zoomState.value?.maxZoomRatio ?: ratio))
            }
            val seen = Observer<ZoomState> { lens.ratio = it.zoomRatio; lens.most = it.maxZoomRatio }
            controller.zoomState.observe(owner, seen)
            lens.zoom = ::zoom
            lens.shutter = {
                shooting.set(true)
                try {
                    shoot(controller, view, lens.aim, ContextCompat.getMainExecutor(context))
                } finally {
                    shooting.set(false)
                }
            }
            zoom(lens.wanted)
            // Po zmianie wysokości podglądu system podłącza aparat od nowa, bez przybliżenia, lampy i jasności
            val resized = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) view.post {
                    lens.zoom?.invoke(lens.wanted)
                    if (lit) controller.enableTorch(true)
                    controller.brightness(exposure[0])
                }
            }
            view.addOnLayoutChangeListener(resized)
            onDispose {
                view.removeOnLayoutChangeListener(resized)
                controller.zoomState.removeObserver(seen)
                lens.zoom = null
                lens.shutter = null
            }
        }
        // Aparat wyłączony w tle wraca bez przybliżenia
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { lens.zoom?.invoke(lens.wanted) }
        LaunchedEffect(controller, searching, lens) {
            withTimeoutOrNull(START_MS) { controller.initializationFuture.finished(ContextCompat.getMainExecutor(context)) }
            // Paragon i bilet mają być jasne
            if (!searching) brightness(0f)
            var step = 0
            var focused = false
            while (searching) {
                brightness(DARKER[step % DARKER.size])
                // Ostrość szukana co chwilę sama by przeszkadzała
                if (step % 2 == 0 || !focused) focused = controller.focus(view, lens.aim) != null
                step++
                delay(TRY_MS)
            }
        }
        AndroidView(factory = { view }, modifier)
    }

    private fun CameraController.brightness(ev: Float) {
        val state = cameraInfo?.exposureState?.takeIf { it.isExposureCompensationSupported } ?: return
        val index = (ev / state.exposureCompensationStep.toFloat()).roundToInt().coerceIn(state.exposureCompensationRange.lower, state.exposureCompensationRange.upper)
        cameraControl?.setExposureCompensationIndex(index)
    }

    /** Ostrzy tam, gdzie się celuje, bo sam z siebie aparat łapie kierownicę. Jasność zostaje, jaka była. */
    private fun CameraController.focus(view: PreviewView, aim: Offset): ListenableFuture<FocusMeteringResult>? {
        if (view.width == 0) return null
        val point = view.meteringPointFactory.createPoint(view.width * aim.x, view.height * aim.y)
        return cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).build())
    }

    private suspend fun shoot(controller: CameraController, view: PreviewView, aim: Offset, main: Executor): Photo? {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            // Dotknąć można, zanim aparat się włączy
            withTimeoutOrNull(START_MS) { controller.initializationFuture.finished(main) }
            controller.focus(view, aim)?.let { withTimeoutOrNull(FOCUS_MS) { it.finished(main) } }
            withTimeoutOrNull(PHOTO_MS) { controller.picture(main) }?.use { shot ->
                withContext(Dispatchers.Default) { readPhoto(shot.upright(), aim) { image -> recognizer.process(InputImage.fromBitmap(image, 0)).await().textBlocks.flatMap { it.lines }.flatMap { it.pieces() } } }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: MlKitException) {
            null
        } catch (_: RuntimeException) {
            // Aparat się nie włączył albo oddał zdjęcie, którego nie da się otworzyć
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            recognizer.close()
        }
    }

    private suspend fun ListenableFuture<*>.finished(executor: Executor) = suspendCancellableCoroutine { waiting -> addListener({ if (waiting.isActive) waiting.resume(Unit) }, executor) }

    private suspend fun CameraController.picture(executor: Executor): ImageProxy? = suspendCancellableCoroutine { waiting ->
        takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) = waiting.resume(image) { _, _, _ -> image.close() }

                override fun onError(exception: ImageCaptureException) = waiting.resume(null)
            },
        )
    }

    private fun ImageProxy.upright(): Bitmap = toBitmap().upright(cropRect, imageInfo.rotationDegrees)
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
