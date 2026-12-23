package pl.autobudzet.app.ui.more

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType

class CarViewModelTest : FormTest() {
    private fun model(id: Long? = 1) = CarViewModel(SavedStateHandle(), repo, id) { today }.also { it.state.await { s -> s.ready } }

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

    @Test fun `nowe auto dostaje własny stały numer i zostaje wybrane, a dotychczasowe się nie zmienia`() {
        val model = model(null)
        assertEquals("", model.now().form.name)
        model.change { it.copy(name = " moje AUTO ", odometer = "5") }
        assertEquals("Masz już auto o tej nazwie", model.now().problem)
        model.change { it.copy(name = "Drugie", fuel = FuelType.DIESEL) }
        model.now()
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val (first, second) = runBlocking { repo.cars.first() }
        assertEquals(Car(1, "Moje auto", FuelType.BENZYNA, 80000), first)
        assertEquals(second, runBlocking { repo.car.first() })
        assertEquals(36, second.uid.length)
    }

    @Test fun `poprawienie auta nie zmienia jego stałego numeru, a własna nazwa nie przeszkadza`() {
        val id = runBlocking { repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 5, uid = "b")) }
        val model = model(id)
        model.change { it.copy(name = "drugie", odometer = "7") }
        assertNull(model.now().problem)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(Car(id, "drugie", FuelType.DIESEL, 7, uid = "b"), runBlocking { repo.car.first() })
    }
}
