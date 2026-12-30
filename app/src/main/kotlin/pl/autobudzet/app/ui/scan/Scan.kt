package pl.autobudzet.app.ui.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.core.OdometerReader
import pl.autobudzet.core.ParkingTicket
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.ReceiptReader
import pl.autobudzet.core.ScannedLine
import pl.autobudzet.core.SeenNumber
import pl.autobudzet.core.TicketReader

enum class ScanStep(val label: String) { ODOMETER("Licznik"), RECEIPT("Paragon"), TICKET("Bilet") }

/**
 * Przebieg jednego skanowania: licznik, a potem paragon, jeśli jest [receipts]. Niczego nie zapisuje. Zatwierdzone liczby od razu trafiają
 * do formularza, więc wyjście w połowie nie gubi przebiegu. Przy parkingu ([tickets]) wybiera się jedno: bilet albo licznik.
 */
class Scan(
    lastKm: Int?, private val receipts: ReceiptReader?, private val onKm: (Int) -> Unit, private val onReceipt: (Receipt) -> Unit, private val onEnd: () -> Unit,
    private val tickets: TicketReader? = null, private val onTicket: (ParkingTicket) -> Unit = {},
) {
    private val odometer = OdometerReader(lastKm)

    /** Zrobione zdjęcie licznika i liczby na nim. Dopóki jest na ekranie, obraz z aparatu niczego nie zmienia. */
    var photo by mutableStateOf<Photo?>(null)
        private set
    var numbers by mutableStateOf<List<SeenNumber>>(emptyList())
        private set

    /** Przebieg wskazany na zdjęciu: przez program ([guessed]) albo dotknięciem. */
    var chosen by mutableStateOf<SeenNumber?>(null)
        private set
    var guessed by mutableStateOf(false)
        private set

    /** Przebieg wpisany obok zdjęcia, gdy na nim go nie widać. */
    var typed by mutableStateOf("")
        private set
    val photoKm: Int? get() = chosen?.km ?: OdometerInput.parse(typed)

    /** Zakładki do wyboru; puste, gdy kroki idą po kolei. */
    val choices = if (tickets == null) emptyList() else listOf(ScanStep.TICKET, ScanStep.ODOMETER)
    var step by mutableStateOf(choices.firstOrNull() ?: ScanStep.ODOMETER)
        private set
    var km by mutableStateOf<Int?>(null)
        private set

    /** Liczba, która powtarza się na liczniku, ale nie pasuje do ostatniego przebiegu. */
    var strangeKm by mutableStateOf<Int?>(null)
        private set
    var receipt by mutableStateOf<Receipt?>(null)
        private set
    var ticket by mutableStateOf<ParkingTicket?>(null)
        private set
    val steps = if (receipts == null) 1 else 2
    val found get() = when (step) {
        ScanStep.ODOMETER -> if (photo != null) photoKm != null else km != null
        ScanStep.RECEIPT -> receipt != null
        ScanStep.TICKET -> ticket != null
    }

    fun onPhoto(taken: Photo) {
        // Zdjęcie robi się chwilę i w tym czasie można już przejść dalej
        if (step != ScanStep.ODOMETER) return
        val reading = odometer.photo(taken.passes)
        numbers = reading.numbers
        chosen = reading.best
        guessed = reading.best != null
        typed = ""
        photo = taken
    }

    fun pick(number: SeenNumber) {
        chosen = number
        guessed = false
        typed = ""
    }

    fun type(text: String) {
        typed = text
        chosen = null
    }

    /** Z powrotem do obrazu z aparatu. */
    fun retake() {
        photo = null
        numbers = emptyList()
        chosen = null
        typed = ""
    }

    fun onText(lines: List<ScannedLine>) {
        if (photo != null) return
        when (step) {
            ScanStep.ODOMETER -> {
                odometer.add(lines)?.let { km = it }
                strangeKm = odometer.strange
            }
            ScanStep.RECEIPT -> receipts?.add(lines)?.let { receipt = it }
            ScanStep.TICKET -> tickets?.add(lines)?.let { ticket = it }
        }
    }

    fun confirm() {
        when (step) {
            ScanStep.ODOMETER -> onKm((if (photo != null) photoKm else km) ?: return)
            ScanStep.RECEIPT -> onReceipt(receipt ?: return)
            ScanStep.TICKET -> onTicket(ticket ?: return)
        }
        next()
    }

    fun choose(step: ScanStep) {
        if (step in choices) this.step = step
        retake()
    }

    /** [from] to krok, w którym narysowano przycisk; szybkie drugie dotknięcie nie przeskakuje następnego. */
    fun skip(from: ScanStep) {
        if (from == step) next()
    }

    private fun next() {
        retake()
        if (step == ScanStep.ODOMETER && receipts != null) step = ScanStep.RECEIPT else onEnd()
    }
}
