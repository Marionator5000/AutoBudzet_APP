package pl.autobudzet.app.ui.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pl.autobudzet.core.OdometerReader
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.ReceiptReader
import pl.autobudzet.core.ScannedLine

enum class ScanStep { ODOMETER, RECEIPT }

/**
 * Przebieg jednego skanowania: licznik, a potem paragon, jeśli jest [receipts]. Niczego nie zapisuje. Zatwierdzone liczby od razu trafiają
 * do formularza, więc wyjście w połowie nie gubi przebiegu.
 */
class Scan(
    lastKm: Int?, private val receipts: ReceiptReader?, private val onKm: (Int) -> Unit, private val onReceipt: (Receipt) -> Unit, private val onEnd: () -> Unit,
) {
    private val odometer = OdometerReader(lastKm)

    var step by mutableStateOf(ScanStep.ODOMETER)
        private set
    var km by mutableStateOf<Int?>(null)
        private set

    /** Liczba, która powtarza się na liczniku, ale nie pasuje do ostatniego przebiegu. */
    var strangeKm by mutableStateOf<Int?>(null)
        private set
    var receipt by mutableStateOf<Receipt?>(null)
        private set
    val steps = if (receipts == null) 1 else 2
    val found get() = if (step == ScanStep.ODOMETER) km != null else receipt != null

    fun onText(lines: List<ScannedLine>) {
        when (step) {
            ScanStep.ODOMETER -> {
                odometer.add(lines)?.let { km = it }
                strangeKm = odometer.strange
            }
            ScanStep.RECEIPT -> receipts?.add(lines)?.let { receipt = it }
        }
    }

    fun confirm() {
        if (step == ScanStep.ODOMETER) onKm(km ?: return) else onReceipt(receipt ?: return)
        next()
    }

    /** [from] to krok, w którym narysowano przycisk; szybkie drugie dotknięcie nie przeskakuje następnego. */
    fun skip(from: ScanStep) {
        if (from == step) next()
    }

    private fun next() {
        if (step == ScanStep.ODOMETER && receipts != null) step = ScanStep.RECEIPT else onEnd()
    }
}
