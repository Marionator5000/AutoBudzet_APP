package pl.autobudzet.app.ui.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pl.autobudzet.core.OdometerReader
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.ReceiptReader
import pl.autobudzet.core.ScannedLine
import java.time.LocalDate

enum class ScanStep { ODOMETER, RECEIPT }

/** Przebieg jednego skanowania: licznik, a potem paragon, jeśli jest [receipts]. Niczego nie zapisuje; wynik trafia do formularza. */
class Scan(lastKm: Int?, private val receipts: ReceiptReader?, private val onDone: (km: Int?, receipt: Receipt?) -> Unit) {
    private val odometer = OdometerReader(lastKm)

    var step by mutableStateOf(ScanStep.ODOMETER)
        private set
    var km by mutableStateOf<Int?>(null)
        private set
    var receipt by mutableStateOf<Receipt?>(null)
        private set
    val steps = if (receipts == null) 1 else 2
    val found get() = if (step == ScanStep.ODOMETER) km != null else receipt != null

    fun onText(lines: List<ScannedLine>) {
        when (step) {
            ScanStep.ODOMETER -> odometer.add(lines)?.let { km = it }
            ScanStep.RECEIPT -> receipts?.add(lines)?.let { receipt = it }
        }
    }

    fun confirm() {
        if (found) next()
    }

    fun skip() {
        if (step == ScanStep.ODOMETER) km = null else receipt = null
        next()
    }

    private fun next() {
        if (step == ScanStep.ODOMETER && receipts != null) step = ScanStep.RECEIPT else onDone(km, receipt)
    }

    companion object {
        fun forRefuel(lastKm: Int?, stations: List<String>, today: LocalDate, onDone: (Int?, Receipt?) -> Unit) = Scan(lastKm, ReceiptReader(today, stations), onDone)

        fun forExpense(lastKm: Int?, onDone: (Int?) -> Unit) = Scan(lastKm, null) { km, _ -> onDone(km) }
    }
}
