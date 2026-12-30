package pl.autobudzet.app.ui.scan

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.AskedPermission
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.FontUpTo
import pl.autobudzet.app.ui.theme.KeepOrientation
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.NumberLine
import pl.autobudzet.app.ui.theme.NumberRow
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Segments
import pl.autobudzet.app.ui.theme.rememberPermission
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.ParkingTicket
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.ScannedLine

/** [lastKm] służy tylko do podpisu pod odczytanym przebiegiem. */
@Composable
fun ScanScreen(scan: Scan, camera: TextCamera, lastKm: Int?, onBack: () -> Unit) {
    var torch by remember { mutableStateOf(false) }
    val step = scan.step
    val photo = scan.photo
    val lens = remember(step) { Lens(if (step == ScanStep.ODOMETER) ODOMETER_ZOOM else 1f) }
    val allowed = rememberPermission(Manifest.permission.CAMERA)
    val leave = { if (scan.photo != null) scan.retake() else onBack() }
    BackHandler(onBack = leave)
    KeepOrientation()
    // Aparat gaśnie w tle razem z lampą
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { torch = false }
    // Drugie szybkie dotknięcie „Zrób nowe” trafiłoby w „Pomiń” w tym samym miejscu
    var returned by remember { mutableStateOf(false) }
    LaunchedEffect(returned) {
        delay(DOUBLE_TAP_MS)
        returned = false
    }
    val wide = LocalWindowInfo.current.containerSize.run { width > height }
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        // Poziomo klawiatura zostawia miejsce tylko na pole i przyciski
        if (!wide || !typing) Header(scan, torch, leave) { torch = !torch }
        val picture = @Composable { modifier: Modifier ->
            Box(modifier.clip(AppShape).background(App.colors.ink), Alignment.Center) {
                if (photo != null) PhotoView(photo, scan.numbers, scan.chosen, lens.aim, scan::pick, Modifier.fillMaxSize())
                else if (allowed.granted) View(scan, camera, torch, lens) else NoCamera(allowed)
            }
        }
        // W telefonie trzymanym poziomo wynik stoi obok obrazu, bo pod nim zabrakłoby miejsca na jedno i drugie
        if (wide) {
            Row(Modifier.weight(1f).padding(horizontal = MARGIN), Arrangement.spacedBy(12.dp)) {
                picture(Modifier.weight(1f).fillMaxHeight())
                if (allowed.granted) Box(Modifier.width(300.dp).verticalScroll(rememberScrollState())) { Found(scan, lastKm) }
            }
        } else {
            picture(Modifier.weight(1f).fillMaxWidth().padding(horizontal = MARGIN))
        }
        Column(Modifier.padding(start = MARGIN, end = MARGIN, top = 14.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            // Bez zgody nie ma czego odczytać
            if (allowed.granted && !wide) Found(scan, lastKm)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (photo != null) PillButton("Zrób nowe", { returned = true; scan.retake() }, Modifier.weight(1.3f), primary = false, minHeight = 62.dp)
                else if (scan.choices.isEmpty()) PillButton("Pomiń", { if (!returned) scan.skip(step) }, Modifier.weight(1f), primary = false, minHeight = 62.dp)
                else PillButton("Anuluj", { if (!returned) onBack() }, Modifier.weight(1f), primary = false, minHeight = 62.dp)
                PillButton("Zatwierdź", scan::confirm, Modifier.weight(2f), enabled = scan.found, minHeight = 62.dp)
            }
        }
    }
}

@Composable
private fun Header(scan: Scan, torch: Boolean, onBack: () -> Unit, onTorch: () -> Unit) {
    val margin = Modifier.padding(horizontal = MARGIN)
    Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
        // Tyle co przycisk lampy, żeby nagłówek nie skakał, gdy znika ona przy zdjęciu
        Row(Modifier.fillMaxWidth().padding(start = 3.dp, top = 12.dp, end = MARGIN).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(AppIcons.Back, "Wróć", tint = App.colors.ink) }
            Text(if (scan.choices.isEmpty()) scan.step.label else "Parking", Modifier.weight(1f), color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
            if (scan.photo == null) IconButton(onTorch, Modifier.size(52.dp).background(if (torch) App.colors.ink else App.colors.surface, CircleShape)) {
                Icon(AppIcons.Light, if (torch) "Zgaś lampę" else "Włącz lampę", Modifier.size(28.dp), if (torch) Color.White else App.colors.ink)
            }
        }
        if (scan.choices.isNotEmpty()) Segments(scan.choices, scan.step, ScanStep::label, scan::choose, margin)
        if (scan.steps > 1) {
            Row(margin, Arrangement.spacedBy(6.dp)) {
                listOf(ScanStep.ODOMETER, ScanStep.RECEIPT).forEach { step ->
                    Box(Modifier.weight(1f).height(6.dp).background(if (step <= scan.step) App.colors.accent else App.colors.bar, CircleShape))
                }
            }
        }
        val number = if (scan.steps > 1) "Krok ${scan.step.ordinal + 1} z ${scan.steps}. " else ""
        val how = when (scan.step) {
            ScanStep.ODOMETER -> when {
                scan.photo == null -> "Nakieruj ramkę na przebieg albo zrób zdjęcie."
                scan.chosen != null -> "Sprawdź, czy zaznaczona liczba to przebieg."
                scan.numbers.isEmpty() -> "Powiększ zdjęcie palcami i wpisz przebieg."
                else -> "Dotknij przebiegu. Zdjęcie powiększysz palcami."
            }
            ScanStep.RECEIPT -> "Pokaż cały paragon."
            ScanStep.TICKET -> "Pokaż cały bilet albo paragon."
        }
        Text(number + how, margin, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun View(scan: Scan, camera: TextCamera, torch: Boolean, lens: Lens) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val odometer = scan.step == ScanStep.ODOMETER
    camera.Preview(
        torch,
        lens,
        odometer && scan.km == null,
        { lines -> scan.onText(if (scan.step == ScanStep.ODOMETER) lines.inside(odometerFrame(size, density)) else lines) },
        Modifier.fillMaxSize().onSizeChanged {
            size = it
            if (odometer && it.height > 0) lens.aim = odometerFrame(it, density).center.let { middle -> Offset(middle.x / it.width, middle.y / it.height) }
        },
    )
    Canvas(Modifier.fillMaxSize()) {
        val frame = if (odometer) odometerFrame(IntSize(this.size.width.toInt(), this.size.height.toInt()), this) else Rect(Offset.Zero, this.size).deflate(18.dp.toPx())
        corners(frame)
    }
    if (odometer) Box(Modifier.fillMaxSize()) { Controls(scan, lens, with(density) { size.height.toDp() } < LOW) }
}

/** Przybliżenie i spust; w niskim podglądzie stoją obok siebie, żeby nie zasłoniły ramki. */
@Composable
private fun BoxScope.Controls(scan: Scan, lens: Lens, low: Boolean) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val zooms = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZOOMS.filter { it <= maxOf(lens.most, 1f) }.forEach { zoom ->
                val on = abs(lens.ratio - zoom) < zoom * 0.05f
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(if (on) Color.White else App.colors.ink.copy(alpha = 0.62f))
                        .border(1.dp, Color.White.copy(alpha = if (on) 1f else 0.35f), CircleShape).selectable(on, role = Role.RadioButton) { lens.zoomTo(zoom) }.semantics { contentDescription = "Przybliżenie ${zoom.toInt()} razy" },
                    Alignment.Center,
                ) { FontUpTo(1.3f) { Text("${zoom.toInt()}×", color = if (on) App.colors.ink else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
            }
        }
    }
    val shutter = @Composable {
        Box(
            Modifier.size(72.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).clickable(enabled = !busy, onClickLabel = "Zrób zdjęcie", role = Role.Button) {
                busy = true
                failed = false
                scope.launch {
                    val photo = lens.shoot()
                    busy = false
                    if (photo != null) scan.onPhoto(photo) else failed = true
                }
            }.semantics { contentDescription = "Zrób zdjęcie" },
            Alignment.Center,
        ) { Box(Modifier.size(56.dp).background(Color.White.copy(alpha = if (busy) 0.35f else 1f), CircleShape)) }
    }
    val message = if (busy) "Czytam zdjęcie…" else if (failed) "Zdjęcie się nie udało. Spróbuj jeszcze raz." else null
    if (message != null) Text(message, Modifier.align(Alignment.TopCenter).semantics { liveRegion = LiveRegionMode.Polite }.padding(12.dp).background(App.colors.ink.copy(alpha = 0.8f), AppShape).padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
    if (low) {
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { zooms(); shutter() }
    } else {
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { zooms(); shutter() }
    }
}

private const val DOUBLE_TAP_MS = 500L
private val ZOOMS = listOf(1f, 2f, 4f, 8f)

/** Kierownica nie pozwala podejść bliżej, a cyfry przebiegu bywają kilka razy mniejsze niż reszta wskaźników. */
private const val ODOMETER_ZOOM = 4f

/** Poniżej tej wysokości podglądu przyciski są w jednym rzędzie. */
private val LOW = 320.dp
private val FRAME = 96.dp

/** Ramka pośrodku miejsca nad przyciskami; liczy się tylko tekst, którego środek w niej leży. */
private fun odometerFrame(size: IntSize, density: Density): Rect = with(density) {
    val height = FRAME.toPx()
    val width = size.width * 0.8f
    val controls = if (size.height.toDp() < LOW) 92.dp else 158.dp
    val top = ((size.height - controls.toPx() - height) / 2).coerceAtLeast(minOf(16.dp.toPx(), (size.height - height) / 2))
    Rect(Offset((size.width - width) / 2, top), Size(width, height))
}

private fun List<ScannedLine>.inside(frame: Rect) = filter { it.middle.toFloat() in frame.top..frame.bottom && it.left < frame.right }

/** Cztery places zamiast pełnej ramki, żeby nie zasłaniała cyfr. */
private fun DrawScope.corners(frame: Rect) {
    val arm = 34.dp.toPx()
    val outside = 8.dp.toPx()
    val places = Path().apply {
        for (x in listOf(frame.left - outside, frame.right + outside - arm)) for (y in listOf(frame.top - outside, frame.bottom + outside - arm)) {
            addRect(Rect(Offset(x, y), Size(arm, arm)))
        }
    }
    clipPath(places) {
        drawRoundRect(App.colors.accent, frame.topLeft, frame.size, CornerRadius(16.dp.toPx()), Stroke(5.dp.toPx()))
    }
}

@Composable
private fun Found(scan: Scan, lastKm: Int?) {
    if (scan.photo != null && scan.chosen == null) return TypedKm(scan, lastKm)
    val byHand = if (scan.choices.isEmpty()) "pomiń i wpisz go ręcznie" else "wpisz go ręcznie"
    val (title, number, note) = when (scan.step) {
        ScanStep.ODOMETER -> if (scan.photo != null) {
            Triple(if (scan.guessed) "Odczytano ze zdjęcia" else "Wybrano na zdjęciu", "${Numbers.km(scan.photoKm!!)} km", since(scan.photoKm!!, lastKm))
        } else scan.km.let { km ->
            val strange = scan.strangeKm
            if (km == null && strange != null && lastKm != null) {
                Triple("To nie pasuje do ostatniego wpisu", "${Numbers.km(strange)} km", "Ostatnio było ${Numbers.km(lastKm)} km. Jeśli się zgadza, ${byHand.replace("go ", "")}.")
            } else if (km == null) Triple("Szukam przebiegu…", "–", "Jeśli to trwa, zrób zdjęcie.")
            else Triple("Odczytano", "${Numbers.km(km)} km", since(km, lastKm))
        }
        ScanStep.RECEIPT -> scan.receipt.let { receipt ->
            if (receipt == null) Triple("Szukam litrów, ceny i kwoty…", "–", "Rozprostuj paragon i pokaż go razem z sumą. Gdy się nie uda, pomiń.")
            else Triple(read(receipt.date, receipt.time), "${Numbers.money(receipt.amountGr)} zł", details(receipt))
        }
        ScanStep.TICKET -> scan.ticket.let { ticket ->
            if (ticket == null) Triple("Szukam kwoty i daty…", "–", "Rozprostuj bilet i pokaż go w całości. Gdy się nie uda, wpisz dane ręcznie.")
            else Triple(read(ticket.date, ticket.start), ticket.amountGr?.let { "${Numbers.money(it)} zł" } ?: "Bez kwoty", details(ticket))
        }
    }
    Column(
        Modifier.fillMaxWidth().background(App.colors.card, AppShape).heightIn(min = 100.dp).padding(horizontal = CARD_PADDING, vertical = 12.dp),
        Arrangement.spacedBy(3.dp),
    ) {
        Text(title, color = App.colors.secondary, fontSize = 15.sp)
        BigNumber(number, size = 36)
        Text(note, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

/** Dotknąć można każdej liczby, więc ta, która nie pasuje, mówi, ile było ostatnio. */
private fun since(km: Int, lastKm: Int?): String = when {
    lastKm == null -> ""
    km >= lastKm -> "${Numbers.km(km - lastKm)} km od ostatniego wpisu"
    else -> "Ostatnio było ${Numbers.km(lastKm)} km, czyli więcej."
}

/** Program nie wie, która liczba to przebieg, więc można jej dotknąć albo przepisać ją z powiększonego zdjęcia. */
@Composable
private fun TypedKm(scan: Scan, lastKm: Int?) {
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).heightIn(min = 100.dp).padding(horizontal = CARD_PADDING, vertical = 12.dp), Arrangement.spacedBy(4.dp)) {
        val why = if (scan.numbers.isEmpty()) "Nie widzę na zdjęciu liczb. Wpisz przebieg tutaj albo zrób nowe." else "Nie ma pewności, która liczba to przebieg. Dotknij jej na zdjęciu albo wpisz ją tutaj."
        Text(scan.photoKm?.let { since(it, lastKm) }?.ifEmpty { null } ?: why, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        NumberRow("Przebieg") { NumberLine("Przebieg, km", scan.typed, scan::type, "km", it, keyboard = KeyboardType.Number, error = scan.typed.isNotBlank() && scan.photoKm == null, last = true) }
    }
}

private fun read(date: LocalDate?, time: LocalTime?): String =
    listOfNotNull("Odczytano", listOfNotNull(date?.let(Dates::full), time?.let(Dates::time)).joinToString(", ").ifEmpty { null }).joinToString(" ")

private fun details(ticket: ParkingTicket): String = when {
    ticket.amountGr != null -> listOfNotNull(ticket.place, ticket.description?.let { if (ticket.place == null) it else it.replaceFirstChar(Char::lowercase) }).joinToString(", ")
    else -> listOfNotNull(ticket.place, if (ticket.entry) "Na bilecie wjazdowym nie ma kwoty, wpiszesz ją w formularzu." else "Kwoty nie widać, wpiszesz ją w formularzu.").joinToString(". ")
}

private fun details(receipt: Receipt): String {
    val product = "${Numbers.price(receipt.volumeMl)} l × ${Numbers.price(receipt.priceMilli)} zł"
    return listOfNotNull(if (receipt.discounted) "$product, po rabacie" else "$product, zgadza się", receipt.station).joinToString("\n")
}

@Composable
private fun NoCamera(permission: AskedPermission) {
    Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        val how = if (permission.refused) " W ustawieniach wybierz: Uprawnienia, Aparat, Zezwalaj." else ""
        Text("Aplikacja nie ma zgody na aparat. Zdjęcia nigdzie się nie zapisują.$how", color = Color.White, fontSize = 17.sp, lineHeight = 23.sp)
        PillButton("Pozwól na aparat", permission.ask, minHeight = 48.dp)
    }
}
