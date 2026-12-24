package pl.autobudzet.app.ui.more

import androidx.lifecycle.SavedStateHandle
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reminder

class CarViewModelTest : FormTest() {
    private fun model(id: Long = 1) = CarViewModel(SavedStateHandle(), repo, id) { today }.also { it.state.await { s -> s.ready } }

    private fun CarViewModel.now() = state.await { it.ready && it.form == currentForm }

    @Test fun `otwiera zapisane dane`() {
        val state = model().now()
        assertEquals("Moje auto", state.form.name)
        assertEquals("80000", state.form.odometer)
        assertEquals(FuelType.BENZYNA, state.form.fuel)
        assertFalse(state.changed)
    }

    @Test fun `wymaga nazwy i przebiegu`() {
        val model = model()
        model.change { it.copy(name = " ") }
        assertEquals("Wpisz nazwę auta", model.now().problem)
        model.change { it.copy(name = "Auto", odometer = "") }
        assertEquals("Wpisz przebieg", model.now().problem)
        model.change { it.copy(odometer = "81000") }
        assertNull(model.now().problem)
    }

    @Test fun `sprawdza rok i pojemność baku tylko, gdy są wpisane`() {
        val model = model()
        model.change { it.copy(year = "18") }
        assertEquals("Popraw rok produkcji", model.now().problem)
        model.change { it.copy(year = "2018", tank = "x") }
        assertEquals("Popraw pojemność baku", model.now().problem)
        model.change { it.copy(tank = "50") }
        assertNull(model.now().problem)
    }

    @Test fun `zapisuje wszystkie pola`() {
        val model = model()
        model.change {
            CarForm("Auto", FuelType.DIESEL, "81000", " Marka ", "Model", "2018", "xx 00000", "vin0", "50,5")
        }
        model.now()
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(
            Car(1, "Auto", FuelType.DIESEL, 81000, "Marka", "Model", 2018, "XX 00000", "VIN0", 50500), runBlocking { repo.car.first() },
        )
    }

    @Test fun `poprawienie auta nie zmienia jego stałego numeru, a własna nazwa nie przeszkadza`() {
        val id = runBlocking { repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 5, uid = "b")) }
        val model = model(id)
        model.change { it.copy(name = "MOJE auto") }
        assertEquals("Masz już auto o tej nazwie", model.now().problem)
        model.change { it.copy(name = "drugie", odometer = "7") }
        assertNull(model.now().problem)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(Car(id, "drugie", FuelType.DIESEL, 7, uid = "b"), runBlocking { repo.car.first() })
    }

    @Test fun `mówi, co zniknie razem z autem i czy raty jeszcze trwają`() {
        runBlocking {
            repo.save(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null))
            repo.save(Loan(1, 50000, YearMonth.of(2027, 1), 10, 5), today)
        }
        assertEquals(CarContents(7, 1, loan = true, repaying = true), runBlocking { model().contents() })
        runBlocking { repo.save(Loan(1, 50000, YearMonth.of(2027, 1), 10, 5, added = 5), today) }
        assertEquals("spłacone raty", CarContents(7, 1, loan = true, repaying = false), runBlocking { model().contents() })
    }

    @Test fun `dawne auto od wskazanego dnia, a niezapisane poprawki zostają w formularzu`() {
        val hidden = mutableListOf<Long>()
        val id = runBlocking { repo.save(Loan(1, 50000, YearMonth.of(2027, 1), 10, 5), today); repo.save(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null)) }
        val model = CarViewModel(SavedStateHandle(), repo, 1, hideReminder = { hidden += it }) { today }
        model.state.await { it.ready }
        model.change { it.copy(name = "Poprawiona") }
        model.makeFormer(LocalDate.of(2026, 12, 20), stillRepaying = false)
        val state = model.state.await { it.formerSince != null }
        assertEquals(LocalDate.of(2026, 12, 20) to "Poprawiona", state.formerSince to state.form.name)
        model.fate.await { it == CarFate.Here }
        assertEquals(listOf(id), hidden)
        assertEquals("plan rat zostaje", 5, runBlocking { repo.loan.first() }!!.count)
        model.change { it.copy(name = "") }
        assertEquals("pytanie o usunięcie zna zapisaną nazwę", "Moje auto", model.state.await { it.form.name.isEmpty() }.name)
        model.change { it.copy(name = "Poprawiona") }
        model.state.await { it.problem == null && it.form.name == "Poprawiona" }
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals("zapis formularza nie cofa rozstania", Former(LocalDate.of(2026, 12, 20)), runBlocking { repo.car.first() }!!.former)
        model.makeOwned()
        model.state.await { it.formerSince == null }
    }

    @Test fun `gdy nie da się odłożyć stanu, auto zostaje`() {
        val model = CarViewModel(SavedStateHandle(), repo, 1, putAside = { throw IOException("ENOSPC") }) { today }
        model.delete()
        assertEquals(CarFate.Failed("Za mało miejsca w telefonie. Nic się nie zmieniło."), model.fate.await { it is CarFate.Failed })
        assertEquals(7, entries().size)
        val rate = runBlocking { repo.save(expense(0, today, 50000, BuiltInCategories.INSTALLMENT, "1 z 5")) }
        val aside = mutableListOf<Long>()
        val hidden = mutableListOf<Long>()
        val backupEnded = CompletableDeferred<Unit>()
        val working = CarViewModel(SavedStateHandle(), repo, 1, putAside = { backupEnded.await(); aside += it }, hideInstallment = { hidden += it }) { today }
        working.delete()
        assertEquals("czeka na kopię i to widać", CarFate.Working, working.fate.await { it != CarFate.Here })
        working.makeFormer(today, stillRepaying = false)
        assertEquals("w tym czasie nic innego nie da się zrobić", null, runBlocking { repo.car.first() }!!.former)
        backupEnded.complete(Unit)
        working.fate.await { it == CarFate.Deleted }
        assertEquals(listOf(1L) to listOf(rate), aside to hidden)
        assertNull(runBlocking { repo.car.first() })
    }
}
