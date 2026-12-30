package pl.autobudzet.app.ui.scan

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.LocalDate
import java.time.LocalTime
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.AskedPermission
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.KeepOrientation
import pl.autobudzet.app.ui.theme.MARGIN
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
    val allowed = rememberPermission(Manifest.permission.CAMERA)
    BackHandler(onBack = onBack)
    KeepOrientation()
    // Aparat gaśnie w tle razem z lampą
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { torch = false }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        Header(scan, torch, onBack) { torch = !torch }
        val picture = @Composable { modifier: Modifier ->
            Box(modifier.clip(AppShape).background(App.colors.ink), Alignment.Center) { if (allowed.granted) View(scan, camera, torch) else NoCamera(allowed) }
        }
        val wide = LocalWindowInfo.current.containerSize.run { width > height }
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
                if (scan.choices.isEmpty()) PillButton("Pomiń", { scan.skip(step) }, Modifier.weight(1f), primary = false, minHeight = 58.dp)
                else PillButton("Anuluj", onBack, Modifier.weight(1f), primary = false, minHeight = 58.dp)
                PillButton("Zatwierdź", scan::confirm, Modifier.weight(2f), enabled = scan.found, minHeight = 58.dp)
            }
        }
    }
}

@Composable
private fun Header(scan: Scan, torch: Boolean, onBack: () -> Unit, onTorch: () -> Unit) {
    val margin = Modifier.padding(horizontal = MARGIN)
    Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 3.dp, top = 12.dp, end = MARGIN), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(AppIcons.Back, "Wróć", tint = App.colors.ink) }
            Text(if (scan.choices.isEmpty()) scan.step.label else "Parking", Modifier.weight(1f), color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
            IconButton(onTorch, Modifier.size(52.dp).background(if (torch) App.colors.ink else App.colors.surface, CircleShape)) {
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
            ScanStep.ODOMETER -> "Nakieruj ramkę na przebieg."
            ScanStep.RECEIPT -> "Pokaż cały paragon."
            ScanStep.TICKET -> "Pokaż cały bilet albo paragon."
        }
        Text(number + how, margin, color = App.colors.secondary, fontSize = 15.sp)
    }
}

@Composable
private fun View(scan: Scan, camera: TextCamera, torch: Boolean) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val odometer = scan.step == ScanStep.ODOMETER
    camera.Preview(
        torch,
        if (odometer) ODOMETER_ZOOM else 1f,
        { lines -> scan.onText(if (scan.step == ScanStep.ODOMETER) lines.inside(odometerFrame(size, density)) else lines) },
        Modifier.fillMaxSize().onSizeChanged { size = it },
    )
    Canvas(Modifier.fillMaxSize()) {
        val frame = if (odometer) odometerFrame(IntSize(this.size.width.toInt(), this.size.height.toInt()), this) else Rect(Offset.Zero, this.size).deflate(18.dp.toPx())
        corners(frame)
    }
}

/** Kierownica nie pozwala podejść bliżej, a cyfry przebiegu bywają kilka razy mniejsze niż reszta wskaźników. */
private const val ODOMETER_ZOOM = 2f

/** Ramka na środku podglądu; liczy się tylko tekst, którego środek w niej leży. */
private fun odometerFrame(size: IntSize, density: Density): Rect = with(density) {
    val height = 96.dp.toPx()
    val width = size.width * 0.8f
    Rect(Offset((size.width - width) / 2, (size.height - height) / 2), Size(width, height))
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
    val byHand = if (scan.choices.isEmpty()) "pomiń i wpisz go ręcznie" else "wpisz go ręcznie"
    val (title, number, note) = when (scan.step) {
        ScanStep.ODOMETER -> scan.km.let { km ->
            val strange = scan.strangeKm
            if (km == null && strange != null && lastKm != null) {
                Triple("To nie pasuje do ostatniego wpisu", "${Numbers.km(strange)} km", "Ostatnio było ${Numbers.km(lastKm)} km. Jeśli się zgadza, ${byHand.replace("go ", "")}.")
            } else if (km == null) Triple("Szukam przebiegu…", "–", "Gdy się nie uda, $byHand.")
            else Triple("Odczytano", "${Numbers.km(km)} km", lastKm?.let { "${Numbers.km(km - it)} km od ostatniego wpisu" }.orEmpty())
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
        Text(title, color = App.colors.secondary, fontSize = 14.sp)
        BigNumber(number, size = 36)
        Text(note, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 19.sp)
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
        Text("Aplikacja nie ma zgody na aparat. Zdjęcia nigdzie się nie zapisują.$how", color = Color.White, fontSize = 17.sp, lineHeight = 25.sp)
        PillButton("Pozwól na aparat", permission.ask, minHeight = 52.dp)
    }
}
