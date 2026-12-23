package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.RefuelField.AMOUNT
import pl.autobudzet.core.RefuelField.PRICE
import pl.autobudzet.core.RefuelField.VOLUME
import java.time.LocalDate

class RefuelViewModelTest : FormTest() {
    private fun model(saved: SavedStateHandle = SavedStateHandle(), id: Long? = null) = RefuelViewModel(saved, repo, id) { today }

    private fun RefuelViewModel.fill(odometer: String = "84320", price: String = "6,08", amount: String = "268,13") {
        state.await { it.ready }
        setOdometer(odometer)
        set(PRICE, price)
        set(AMOUNT, amount)
    }

    private fun RefuelViewModel.now() = state.await { it.ready && it.form == currentForm }

    @Test fun `litry, dystans i spalanie liczą się same`() {
        val model = model().apply { fill() }
        val state = model.now()
        assertEquals("44,10", state.form.volume)
        assertEquals(VOLUME, state.form.computed)
        assertEquals("Ostatnio 83 790 km, przejechane 530 km", state.odometerHint)
        // Dystans do spalania liczy się od poprzedniego pełnego baku: 84320 - 83681
        assertEquals("6,9", state.consumption)
        assertTrue(state.canSave)
    }

    @Test fun `zapisuje dokładnie to, co wpisano`() {
        val model = model().apply { fill(); setStation(" Przy obwodnicy ") }
        model.now()
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().filterIsInstance<Refuel>().maxBy { it.id }
        assertEquals(
            Refuel(saved.id, 1, today, 84320, 26813, 6080, 44100, FuelType.BENZYNA, "Przy obwodnicy", full = true, missedPrevious = false), saved,
        )
    }

    @Test fun `można wpisać litry zamiast kwoty`() {
        val model = model().apply { state.await { it.ready }; set(PRICE, "6,08"); set(VOLUME, "44,1") }
        assertEquals("268,13", model.now().form.amount)
        assertEquals(AMOUNT, model.now().form.computed)
    }

    @Test fun `poprawienie jednej wartości przelicza wyliczoną, nie wpisane`() {
        val model = model().apply { fill(); set(AMOUNT, "200") }
        val form = model.now().form
        assertEquals("6,08", form.price)
        assertEquals("200", form.amount)
        assertEquals("32,89", form.volume)
    }

    @Test fun `wyczyszczenie pola czyści też wynik`() {
        val model = model().apply { fill(); set(AMOUNT, "") }
        assertEquals("", model.now().form.volume)
        assertFalse(model.now().canSave)
    }

    @Test fun `niepełny bak nie pokazuje spalania`() {
        val model = model().apply { fill(); setFull(false) }
        assertEquals("–", model.now().consumption)
        assertTrue(model.now().canSave)
    }

    @Test fun `pominięte tankowanie nie pokazuje spalania`() {
        val model = model().apply { fill(); setMissedPrevious(true) }
        assertEquals("–", model.now().consumption)
    }

    @Test fun `niższy przebieg ostrzega, ale pozwala zapisać`() {
        val model = model().apply { fill(odometer = "83000") }
        assertEquals("Mniej niż ostatnio (83 790 km). Możesz zapisać mimo to.", model.now().odometerWarning)
        assertTrue(model.now().canSave)
    }

    @Test fun `wpis wstecz z przebiegiem wyższym niż następny ostrzega`() {
        val model = model().apply { fill(odometer = "84000"); setDate(LocalDate.of(2026, 11, 20)) }
        assertEquals("Więcej niż w następnym wpisie (83 681 km). Możesz zapisać mimo to.", model.now().odometerWarning)
    }

    @Test fun `bez kompletu danych nie da się zapisać i widać dlaczego`() {
        val model = model()
        model.state.await { it.ready }
        assertEquals("Wpisz przebieg", model.now().problem)
        model.setOdometer("84320")
        assertEquals("Wpisz dwie wartości: cenę, kwotę albo litry", model.now().problem)
        model.set(PRICE, "6,08")
        assertEquals("Wpisz dwie wartości: cenę, kwotę albo litry", model.now().problem)
        model.set(AMOUNT, "0")
        assertEquals("Cena, kwota i litry muszą być większe od zera", model.now().problem)
        model.set(AMOUNT, "2,6,8")
        assertEquals("Popraw liczbę w polu „Kwota”", model.now().problem)
        model.set(AMOUNT, "268.13")
        assertNull(model.now().problem)
        model.setOdometer("84320,5")
        assertEquals("Przebieg wpisz bez miejsc po przecinku", model.now().problem)
        assertFalse(model.now().canSave)
        model.save()
        assertEquals(7, entries().size)
    }

    @Test fun `dwa szybkie zapisy dają jeden wpis`() {
        val model = model().apply { fill() }
        model.now()
        model.save()
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        model.save()
        assertEquals(8, entries().size)
    }

    @Test fun `wpisane wartości przetrwają zamknięcie aplikacji przez system`() {
        val saved = SavedStateHandle()
        model(saved).apply { fill(); setStation("Stacja A"); setFull(false); setDate(LocalDate.of(2026, 12, 20)) }.now()
        val restored = model(SavedStateHandle(saved.keys().associateWith { saved[it] })).state.await { it.ready }
        assertEquals("84320", restored.form.odometer)
        assertEquals("44,10", restored.form.volume)
        assertEquals("Stacja A", restored.form.station)
        assertEquals("2026-12-20", restored.form.date)
        assertFalse(restored.form.full)
        assertTrue(restored.changed)
    }

    @Test fun `nietknięty formularz nie pyta o odrzucenie zmian`() {
        val model = model()
        assertFalse(model.state.await { it.ready }.changed)
        model.setStation("A")
        assertTrue(model.now().changed)
    }

    @Test fun `podpowiada ostatnio używane stacje`() =
        assertEquals(listOf("Przy obwodnicy"), model().state.await { it.ready && it.stations.isNotEmpty() }.stations)

    @Test fun `edycja otwiera zapisane wartości i zmienia ten sam wpis`() {
        val model = model(id = 5)
        val state = model.state.await { it.ready }
        assertEquals("83681", state.form.odometer)
        assertEquals("261,56", state.form.amount)
        assertEquals("6,8", state.consumption)
        assertNull(state.odometerWarning)
        assertFalse(state.changed)
        model.set(PRICE, "6,00")
        assertEquals("43,59", model.now().form.volume)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(7, entries().size)
        assertEquals(6000L, (entries().single { it.id == 5L } as Refuel).priceMilli)
    }
}
