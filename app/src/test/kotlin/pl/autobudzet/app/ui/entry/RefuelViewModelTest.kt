package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.RefuelField.AMOUNT
import pl.autobudzet.core.RefuelField.PRICE
import pl.autobudzet.core.RefuelField.VOLUME
import pl.autobudzet.core.SpokenRefuel

class RefuelViewModelTest : FormTest() {
    private fun model(saved: SavedStateHandle = SavedStateHandle(), id: Long? = null) = RefuelViewModel(saved, repo, id) { today.atTime(NOW) }

    private fun RefuelViewModel.fill(odometer: String = "84320", price: String = "6,08", amount: String = "268,13") {
        state.await { it.ready }
        setOdometer(odometer)
        set(PRICE, price)
        set(AMOUNT, amount)
    }

    private fun RefuelViewModel.now() = state.await { it.ready && it.form == currentForm }

    @Test fun `litry i część baku liczą się same`() {
        runBlocking { repo.saveCar(repo.car.first()!!.copy(tankMl = 60_000)) }
        val model = model().apply { fill() }
        val state = model.now()
        assertEquals(Computed(VOLUME, "44,10"), state.computed)
        assertEquals("wyliczona wartość nie udaje wpisanej", "", state.form.volume)
        assertEquals(44100L to 60_000L, state.volumeMl to state.tankMl)
        assertNull("zwykły przebieg jest bez uwag", state.odometerNotice)
        assertTrue(state.canSave)
    }

    @Test fun `zapisuje dokładnie to, co wpisano`() {
        val model = model().apply { fill(); setStation(" Przy obwodnicy ") }
        model.now()
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().filterIsInstance<Refuel>().maxBy { it.id }
        assertEquals(
            Refuel(saved.id, 1, today, 84320, 26813, 6080, 44100, FuelType.BENZYNA, "Przy obwodnicy", full = true, missedPrevious = false, time = NOW), saved,
        )
    }

    @Test fun `można wpisać litry zamiast kwoty`() {
        val model = model().apply { state.await { it.ready }; set(PRICE, "6,08"); set(VOLUME, "44,1") }
        assertEquals(Computed(AMOUNT, "268,13"), model.now().computed)
    }

    @Test fun `poprawienie jednej wartości przelicza wyliczoną, nie wpisane`() {
        val model = model().apply { fill(); set(AMOUNT, "200") }
        val state = model.now()
        assertEquals("6,08", state.form.price)
        assertEquals("200", state.form.amount)
        assertEquals(Computed(VOLUME, "32,89"), state.computed)
    }

    @Test fun `wyczyszczenie pola czyści też wynik`() {
        val model = model().apply { fill(); set(AMOUNT, "") }
        assertNull(model.now().computed)
        assertFalse(model.now().canSave)
    }

    @Test fun `trzy wartości z paragonu z rabatem zapisują się bez zmian`() {
        val model = model().apply { state.await { it.ready }; setOdometer("84320"); set(VOLUME, "44,10"); set(PRICE, "6,08"); set(AMOUNT, "260") }
        val state = model.now()
        assertNull(state.computed)
        assertEquals("Cena razy litry daje 268,13 zł. Zapiszę kwotę, którą wpisano.", state.amountNote)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().filterIsInstance<Refuel>().maxBy { it.id }
        assertEquals(listOf(44100L, 6080L, 26000L), listOf(saved.volumeMl, saved.priceMilli, saved.amountGr))
    }

    @Test fun `wyczyszczenie jednej z trzech wartości znowu ją liczy`() {
        val model = model().apply { fill(); set(VOLUME, "50") }
        assertNull(model.now().computed)
        model.set(VOLUME, "")
        assertEquals(Computed(VOLUME, "44,10"), model.now().computed)
        assertTrue(model.now().canSave)
    }

    @Test fun `cena z ostatniego tankowania przed tym dniem jest tylko podpowiedzią`() {
        val model = model().apply { state.await { it.ready }; set(AMOUNT, "268,13") }
        assertEquals("6,14", model.now().lastPrice)
        assertFalse("podpowiedź się nie liczy", model.now().canSave)
        assertNull(model.now().volumeMl)
        model.setDate(LocalDate.of(2026, 11, 10))
        assertEquals("6,19", model.now().lastPrice)
        model.setDate(LocalDate.of(2026, 10, 1))
        assertNull(model.now().lastPrice)
        assertNull("zapisany wpis jest bez podpowiedzi", model(id = 5).state.await { it.ready }.lastPrice)
    }

    @Test fun `niższy przebieg ostrzega, ale pozwala zapisać`() {
        val model = model().apply { fill(odometer = "83000") }
        assertEquals(OdometerNotice("O 790 km mniej niż ostatnio (83 790 km). Możesz zapisać mimo to.", suspicious = true), model.now().odometerNotice)
        assertTrue(model.now().canSave)
    }

    @Test fun `wpis wstecz z przebiegiem wyższym niż następny ostrzega`() {
        val model = model().apply { fill(odometer = "84000"); setDate(LocalDate.of(2026, 11, 20)) }
        assertEquals(OdometerNotice("Więcej niż w następnym wpisie (83 681 km). Możesz zapisać mimo to.", suspicious = true), model.now().odometerNotice)
    }

    @Test fun `bez kompletu danych nie da się zapisać i widać dlaczego`() {
        val model = model()
        model.state.await { it.ready }
        assertEquals("Wpisz dwie wartości: cenę, kwotę albo litry", model.now().problem)
        model.set(PRICE, "6,08")
        assertEquals("Wpisz dwie wartości: cenę, kwotę albo litry", model.now().problem)
        model.set(AMOUNT, "0")
        assertEquals("Cena, kwota i litry muszą być większe od zera", model.now().problem)
        model.set(AMOUNT, "2,6,8")
        assertEquals("Popraw liczbę w polu „Kwota”", model.now().problem)
        model.set(AMOUNT, "268.13")
        assertEquals("Wpisz przebieg", model.now().problem)
        model.setOdometer("84320")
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
        assertEquals(Computed(VOLUME, "44,10"), restored.computed)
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
        assertEquals("zapisany wpis jest bez podpowiedzi", listOf(null, null), listOf(state.odometerNotice, state.amountNote))
        assertFalse(state.changed)
        model.setOdometer("83682")
        assertNull(model.now().odometerNotice)
        model.setOdometer("93681")
        assertEquals(true, model.now().odometerNotice?.suspicious)
        model.setOdometer("83681")
        model.set(PRICE, "6,00")
        assertEquals("poprawka ceny nie rusza litrów", "42,60", model.now().form.volume)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(7, entries().size)
        val saved = entries().single { it.id == 5L } as Refuel
        assertEquals(listOf(6000L, 42600L, 26156L), listOf(saved.priceMilli, saved.volumeMl, saved.amountGr))
    }

    @Test fun `treść formularza zapisana przez inną wersję aplikacji nie wywraca jej przy starcie`() {
        val older = SavedStateHandle(mapOf("formularz" to """{"date":"2026-12-20","odometer":"84320","computed":"VOLUME"}"""))
        assertEquals("84320", model(older).state.await { it.ready }.form.odometer)
        val broken = SavedStateHandle(mapOf("formularz" to "{"))
        assertEquals("", model(broken).state.await { it.ready }.form.odometer)
    }

    @Test fun `za duży przebieg ostrzega i jest podejrzany`() {
        val model = model().apply { fill(odometer = "94320") }
        assertEquals(OdometerNotice("Aż 10 530 km od ostatniego wpisu, w 20 dni. Sprawdź, czy nie ma pomyłki.", suspicious = true), model.now().odometerNotice)
        assertTrue(model.now().canSave)
    }

    private val receipt = Receipt(44100, 6080, 26813, LocalDate.of(2026, 12, 21), LocalTime.of(17, 42), "Przy obwodnicy")

    @Test fun `odczyt z aparatu wypełnia pola, a zapis nadal należy do człowieka`() {
        val model = model().apply { state.await { it.ready }; fill(84320, receipt) }
        val state = model.now()
        assertEquals(RefuelForm("2026-12-21", "17:42", "14:18", "84320", "6,08", "268,13", "44,10", "Przy obwodnicy", fromReceipt = true), state.form)
        assertEquals("44,10 l × 6,08 zł = 268,13 zł, zgadza się", state.amountNote)
        assertTrue(state.canSave && state.changed)
        assertEquals("nic się nie zapisało", 7, entries().size)
    }

    @Test fun `czego aparat nie odczytał, zostaje bez zmian`() {
        val model = model().apply { state.await { it.ready }; setOdometer("84300"); setStation("Inna"); fill(null, receipt.copy(date = null, time = null, station = null)) }
        assertEquals(listOf("84300", "2026-12-23", "14:18", "Inna"), model.now().form.run { listOf(odometer, date, time, station) })
        model.fill(84320, null)
        assertEquals("84320" to "268,13", model.now().form.run { odometer to amount })
        val dated = model().apply { state.await { it.ready }; fill(null, receipt.copy(time = null)) }
        assertEquals("bieżąca godzina nie pasuje do dawnej daty", "", dated.now().form.time)
    }

    @Test fun `stacja wpisana ręcznie zostaje, a z poprzedniego paragonu nie`() {
        val model = model().apply { state.await { it.ready }; fill(null, receipt.copy(station = "Orlen, Kwiatowa 76, Miasteczko")) }
        model.fill(null, receipt.copy(station = "Orlen, Polna 5, Wioska"))
        assertEquals("drugi paragon poprawia pierwszy", "Orlen, Polna 5, Wioska", model.now().form.station)
        model.setStation("Orlen przy pracy")
        model.fill(null, receipt)
        assertEquals("Orlen przy pracy", model.now().form.station)
        model.setStation("")
        model.fill(null, receipt)
        assertEquals("wyczyszczone pole znowu wypełnia paragon", "Przy obwodnicy", model.now().form.station)
    }

    @Test fun `rabat zostaje jako zapłacona kwota, z uwagą`() {
        val model = model().apply { state.await { it.ready }; fill(84320, receipt.copy(amountGr = 25049)) }
        assertEquals("Cena razy litry daje 268,13 zł. Zapiszę kwotę, którą wpisano.", model.now().amountNote)
        assertEquals(83790, model.now().lastKm)
    }

    @Test fun `mówienie i paragon nie mylą się ze sobą`() {
        val model = model().apply { state.await { it.ready } }
        val receipt = Receipt(44100, 6080, 26013, null, null, null)
        model.speak(SpokenRefuel(volumeMl = 44100, priceMilli = 6080, amountGr = 28613))
        assertEquals("Cena razy litry daje 268,13 zł, a kwota to 286,13 zł. Sprawdź, czy liczby są dobrze usłyszane.", model.now().voiceDoubt)
        model.fill(null, receipt)
        assertEquals("rabat z paragonu to nie przesłyszenie", null, model.now().voiceDoubt)
        val note = model.now().amountNote
        assertNotNull(note)
        model.speak(SpokenRefuel(km = 84320))
        assertEquals("sam przebieg niczego nie zmienia", note to null, model.now().run { amountNote to voiceDoubt })
        assertEquals("84320", model.now().form.odometer)
        model.speak(SpokenRefuel(amountGr = 26813))
        assertEquals(null to null, model.now().run { amountNote to voiceDoubt })
    }
}
