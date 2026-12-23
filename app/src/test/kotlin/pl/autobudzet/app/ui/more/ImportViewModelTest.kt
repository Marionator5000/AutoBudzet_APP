package pl.autobudzet.app.ui.more

import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.ui.categories
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.CsvFormat
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.withTime

/** W aplikacji jest siedem z ośmiu przykładowych wpisów, brakuje ostatniego tankowania. */
class ImportViewModelTest : FormTest() {
    private val names = categories + Category(9001, "Narty", false, parentId = BuiltInCategories.ACCESSORIES)
    private var oldFiles = 0
    private var entriesWhenPutAside = -1
    private val model by lazy { ImportViewModel(repo, putAside = { entriesWhenPutAside = repo.entries.first().size }, onOldCategories = { oldFiles++ }) { today } }

    private val cars get() = runBlocking { repo.cars.first() }
    private fun file(vararg more: Expense) = CsvFormat.write(sampleEntries + more, names, cars)
    private val accessory = Expense(0, 1, LocalDate.of(2026, 9, 4), 81900, listOf(ExpenseItem(9001, 7700, "Uchwyt")))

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
        assertEquals(emptyList<Entry>(), preview.plan.similar)
        assertEquals("jest do czego wrócić", true, preview.canUndo)
        assertEquals(listOf("Narty"), preview.plan.newCategories.map { it.name })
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
        assertEquals(emptyList<Category>(), again.plan.newCategories)
        assertEquals("nowy plik nie wymaga zamiany kategorii", 0, oldFiles)
    }

    @Test fun `ponowne wczytanie pliku z godzinami tylko je uzupełnia`() {
        val timed = CsvFormat.write(sampleEntries.dropLast(1).map { it.withTime(LocalTime.of(12, 30)) }, names, cars)
        val preview = read<ImportState.Preview>(timed)
        assertEquals(0 to 7, preview.plan.add.size to preview.plan.times.size)
        model.confirm()
        assertEquals(ImportState.Done(0, 7), model.state.await { it is ImportState.Done })
        assertEquals(List(7) { LocalTime.of(12, 30) }, entries().map { it.time })
        assertEquals(0, read<ImportState.Preview>(timed).plan.times.size)
    }

    @Test fun `plik z wersji 0_008 wczytuje się i prosi o dokładniejsze kategorie`() {
        val old = "rodzaj;data;przebieg_km;kwota_zl;kategoria;opis;warsztat;pozycje\nserwis;2026-05-05;81200;99,00;;;U Jana;Wycieraczki=99,00\nwydatek;2026-05-06;;50,00;Inne;Tablice;;\n"
        read<ImportState.Preview>(old.toByteArray())
        model.confirm()
        model.state.await { it is ImportState.Done }
        assertEquals(1, oldFiles)
        val added = entries().filter { it.date.monthValue == 5 }.map { (it as Expense).items.single().categoryId to it.place }
        assertEquals(setOf(BuiltInCategories.SERVICE to "U Jana", BuiltInCategories.OTHER to null), added.toSet())
    }

    @Test fun `plik z dwoma autami trafia do obu i mówi, ile gdzie, a odkłada tylko te, które zmienia`() {
        val second = runBlocking { repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 0, uid = "b")) }
        var aside = emptySet<Long>()
        val model = ImportViewModel(repo, putAside = { aside = it }) { today }
        model.open { CsvFormat.write(sampleEntries + accessory.copy(carId = second), names, cars) }
        val preview = model.state.await { it is ImportState.Preview } as ImportState.Preview
        assertEquals(listOf("Moje auto" to 1, "Drugie" to 1), preview.perCar)
        model.confirm()
        model.state.await { it is ImportState.Done }
        assertEquals(listOf(8, 1), runBlocking { listOf(1L, second).map { repo.entriesOf(it).size } })
        assertEquals(setOf(1L, second), aside)
        val old = "rodzaj;data;kwota_zl;kategoria\nwydatek;2026-05-06;50,00;Parking\n"
        model.open { old.toByteArray() }
        model.state.await { it is ImportState.Preview }
        model.confirm()
        model.state.await { it is ImportState.Done }
        assertEquals("plik bez nazwy auta trafia do wybranego", 2 to setOf(second), runBlocking { repo.entriesOf(second).size } to aside)
    }

    @Test fun `błąd w pliku blokuje cały import`() {
        val text = String(file()) + ";wydatek;21/12;;;12,00;Inne;;;;;;;;;\r\n"
        assertEquals(ImportState.Problems(listOf("Wiersz 11: nieczytelna data „21/12”")), read<ImportState.Problems>(text.toByteArray()))
        model.confirm()
        assertEquals(7, entries().size)
    }

    @Test fun `plik bez wpisów, nieczytelny i za duży`() {
        assertEquals(listOf("W pliku nie ma żadnych wpisów."), read<ImportState.Problems>(CsvFormat.write(emptyList(), names, cars)).list)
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
