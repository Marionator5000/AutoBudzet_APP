package pl.autobudzet.app.ui.more

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Category
import pl.autobudzet.core.CsvFormat
import pl.autobudzet.core.CsvRow
import pl.autobudzet.core.Expense
import pl.autobudzet.core.withTime
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime

/** W aplikacji jest siedem z ośmiu przykładowych wpisów, brakuje ostatniego tankowania. */
class ImportViewModelTest : FormTest() {
    private val names = listOf(Category(1, "OC/AC", true), Category(2, "Parking", true), Category(3, "Myjnia", true), Category(9, "Akcesoria", false))
    private var entriesWhenPutAside = -1
    private val model by lazy { ImportViewModel(repo, putAside = { entriesWhenPutAside = entries().size }) { today } }

    private fun file(vararg more: Expense) = CsvFormat.write(sampleEntries + more, names)
    private val accessory = Expense(0, 1, LocalDate.of(2026, 9, 4), 81900, 7700, 9, "Dywaniki")

    private inline fun <reified T : ImportState> read(bytes: ByteArray?): T {
        model.open { bytes }
        return model.state.await { it !is ImportState.Working } as T
    }

    @Test fun `podgląd pokazuje, co dojdzie, i niczego jeszcze nie zapisuje`() {
        val preview = read<ImportState.Preview>(file(accessory))
        assertEquals(2, preview.plan.add.size)
        assertEquals(26813L + 7700, preview.totalGr)
        assertEquals(LocalDate.of(2026, 9, 4) to LocalDate.of(2026, 12, 21), preview.from to preview.to)
        assertEquals(7, preview.plan.skipped.size)
        assertEquals(emptyList<CsvRow>(), preview.plan.similar)
        assertEquals("jest do czego wrócić", true, preview.canUndo)
        assertEquals(listOf("Akcesoria"), preview.newCategories)
        assertEquals(7, entries().size)
    }

    @Test fun `obecny stan jest odkładany przed zapisem, a drugi import nie dodaje niczego`() {
        read<ImportState.Preview>(file(accessory))
        model.confirm()
        assertEquals(ImportState.Done(2, 0), model.state.await { it is ImportState.Done })
        assertEquals(7, entriesWhenPutAside)
        assertEquals(9, entries().size)
        val again = read<ImportState.Preview>(file(accessory))
        assertEquals(0 to 9, again.plan.add.size to again.plan.skipped.size)
        assertEquals(emptyList<String>(), again.newCategories)
    }

    @Test fun `ponowne wczytanie pliku z godzinami tylko je uzupełnia`() {
        val timed = CsvFormat.write(sampleEntries.dropLast(1).map { it.withTime(LocalTime.of(12, 30)) }, names)
        val preview = read<ImportState.Preview>(timed)
        assertEquals(0 to 7, preview.plan.add.size to preview.plan.times.size)
        model.confirm()
        assertEquals(ImportState.Done(0, 7), model.state.await { it is ImportState.Done })
        assertEquals(List(7) { LocalTime.of(12, 30) }, entries().map { it.time })
        assertEquals(0, read<ImportState.Preview>(timed).plan.times.size)
    }

    @Test fun `błąd w pliku blokuje cały import`() {
        val text = String(file()) + "wydatek;21/12;;;12,00;;;;;;Parking;;;\r\n"
        assertEquals(ImportState.Problems(listOf("Wiersz 10: nieczytelna data „21/12”")), read<ImportState.Problems>(text.toByteArray()))
        model.confirm()
        assertEquals(7, entries().size)
    }

    @Test fun `plik bez wpisów, nieczytelny i za duży`() {
        assertEquals(listOf("W pliku nie ma żadnych wpisów."), read<ImportState.Problems>(CsvFormat.write(emptyList(), names)).list)
        assertEquals(listOf("Nie udało się odczytać pliku."), read<ImportState.Problems>(null).list)
        assertEquals(listOf("Plik jest za duży."), read<ImportState.Problems>(ByteArray(MAX_CSV_BYTES + 1)).list)
    }

    @Test fun `brak miejsca na odłożenie obecnego stanu nie zmienia wpisów`() {
        val full = ImportViewModel(repo, putAside = { throw IOException("ENOSPC") }) { today }
        full.open { file() }
        full.state.await { it is ImportState.Preview }
        full.confirm()
        assertEquals(ImportState.Problems(listOf("Za mało miejsca w telefonie.")), full.state.await { it is ImportState.Problems })
        assertEquals(7, runBlocking { entries().size })
    }
}
