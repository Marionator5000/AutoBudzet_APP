package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Cover
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem

class ExpenseViewModelTest : FormTest() {
    private fun model(saved: SavedStateHandle = SavedStateHandle(), id: Long? = null, category: Long? = null, text: String? = null) =
        ExpenseViewModel(saved, repo, id, category, text) { today.atTime(NOW) }.also { it.state.await { state -> state.ready } }

    private fun ExpenseViewModel.now() = state.await { it.ready && it.form == currentForm }
    private fun ExpenseViewModel.saved(): Expense {
        now()
        save()
        state.await { it.save == EntrySaveState.Saved }
        return entries().maxBy { it.id } as Expense
    }

    @Test fun `wymaga kwoty i kategorii, reszta jest opcjonalna`() {
        val model = model()
        assertEquals("Wpisz kwotę", model.now().problem)
        model.setAmount("35")
        assertEquals("Wybierz kategorię", model.now().problem)
        model.setCategory(BuiltInCategories.CAR_WASH)
        assertNull(model.now().problem)
        val saved = model.saved()
        assertEquals(Expense(saved.id, 1, today, null, listOf(ExpenseItem(BuiltInCategories.CAR_WASH, 3500)), null, NOW), saved)
    }

    @Test fun `zapisuje opis, miejsce i przebieg`() {
        val saved = model(category = BuiltInCategories.PARKING).apply { setAmount("12,50"); setText(" Lotnisko "); setPlace(" Centrum "); setOdometer("84400") }.saved()
        assertEquals(listOf(ExpenseItem(BuiltInCategories.PARKING, 1250, "Lotnisko")), saved.items)
        assertEquals("Centrum" to 84400, saved.place to saved.odometerKm)
    }

    @Test fun `zła kwota i zły przebieg blokują zapis, a darmowy serwis nie`() {
        val model = model(category = BuiltInCategories.SERVICE_CHECK).apply { setAmount("3x") }
        assertEquals("Popraw liczbę w polu „Kwota”", model.now().problem)
        model.setAmount("0")
        assertNull(model.now().problem)
        assertEquals("Kwota musi być większa od zera", model(category = BuiltInCategories.PARKING).apply { setAmount("0") }.now().problem)
        model.setOdometer("12,5")
        assertEquals("Przebieg wpisz bez miejsc po przecinku", model.now().problem)
    }

    @Test fun `podpowiedź wybiera kategorię i czyści opis, który nic nie dodaje`() {
        val model = model().apply { setText("klocki") }
        val suggestion = model.now().suggestions.single()
        assertEquals("Klocki i hamulce", suggestion.category.name)
        model.pick(suggestion)
        assertEquals(ItemForm(text = "", categoryId = 4004), model.currentForm!!.items.single())
        assertTrue("po wybraniu nie ma czego podpowiadać", model.now().suggestions.isEmpty())
        val other = model().apply { setText("klocki Firma X") }
        other.pick(other.now().suggestions.single())
        assertEquals("klocki Firma X", other.currentForm!!.items.single().text)
    }

    @Test fun `uczy się z wcześniejszych wpisów`() {
        model(category = BuiltInCategories.ROADS).apply { setAmount("12"); setText("Bilet na most") }.saved()
        val suggestion = model().apply { setText("bilet") }.now().suggestions.first()
        assertEquals("Parkingi i opłaty drogowe" to "Bilet na most", suggestion.category.name to suggestion.description)
    }

    @Test fun `tytuł to podkategoria, a przy kilku pozycjach to samo, co potem w historii`() {
        assertEquals("Wydatek", model().now().title)
        val model = model(category = BuiltInCategories.OIL)
        assertEquals("Wymiana oleju", model.now().title)
        model.setCategory(BuiltInCategories.SERVICE)
        model.setText("Klocki")
        assertEquals("opis nie zmienia tytułu przy każdej literze", "Serwis i naprawy", model.now().title)
        model.addItem()
        assertEquals("Klocki", model.now().title)
        model.setCategory(5003L)
        assertEquals("Klocki i wymiana sezonowa", model.now().title)
        assertEquals("Parking", model(id = 4).now().title)
    }

    @Test fun `zwykły przebieg jest bez uwag, podejrzany ostrzega`() {
        val model = model(category = BuiltInCategories.OIL)
        assertEquals(null, model.now().odometerNotice)
        model.setOdometer("84000")
        assertEquals(null, model.now().odometerNotice)
        model.setOdometer("8400")
        assertEquals(true, model.now().odometerNotice?.suspicious)
    }

    @Test fun `jedna faktura, dwie kategorie`() {
        val model = model(category = BuiltInCategories.OIL).apply { setAmount("380"); addItem() }
        assertEquals("pusta pozycja nie przeszkadza", null, model.now().problem)
        model.setText("wymiana opon")
        assertEquals("Wpisz kwotę pozycji „wymiana opon”", model.now().problem)
        model.setAmount("200")
        assertEquals("Wybierz kategorię pozycji „wymiana opon”", model.now().problem)
        model.pick(model.now().suggestions.single())
        assertEquals("580,00", model.now().total)
        val saved = model.saved()
        assertEquals(listOf(ExpenseItem(BuiltInCategories.OIL, 38000), ExpenseItem(BuiltInCategories.TYRE_CHANGE, 20000, "wymiana opon")), saved.items)
        assertEquals(58000L, saved.amountGr)
    }

    @Test fun `usunięcie pozycji wraca do zwykłego wydatku bez utraty kwoty`() {
        val model = model(category = BuiltInCategories.OIL).apply { setAmount("380"); addItem(); setAmount("50"); addItem() }
        model.removeItem(0)
        assertEquals(1 to listOf("50", ""), model.currentForm!!.run { open to items.map { it.amount } })
        model.openItem(0)
        model.removeItem(1)
        assertEquals(ExpenseForm(today.toString(), "14:18", "14:18", items = listOf(ItemForm(amount = "50"))), model.currentForm)
        model.removeItem(0)
        assertEquals(ExpenseForm(today.toString(), "14:18", "14:18"), model.currentForm)
    }

    @Test fun `własna podkategoria jest od razu wybrana, a powtórzona wybiera istniejącą`() {
        val model = model().apply { setAmount("35"); addCategory("Bilety", BuiltInCategories.ROADS) }
        // Lista kategorii i formularz odświeżają się osobno
        val state = model.state.await { state -> state.categories.any { it.id == state.form.items.single().categoryId } }
        assertEquals("Bilety", state.categories.single { it.id == state.form.items.single().categoryId }.name)
        val again = model().apply { addCategory(" parking ", BuiltInCategories.ROADS) }
        assertEquals(BuiltInCategories.PARKING, again.state.await { it.form.items.single().categoryId != null }.form.items.single().categoryId)
    }

    @Test fun `edycja otwiera zapisane wartości i zapisuje je bez zmian`() {
        val before = Expense(30, 1, LocalDate.of(2026, 12, 3), 83790, listOf(ExpenseItem(4002, 26900, "5W30"), ExpenseItem(4003, 4030)), "U Jana", NOW)
        runBlocking { repo.save(before) }
        val model = model(id = 30)
        assertFalse(model.now().changed)
        assertEquals("309,30", model.now().total)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(before, entries().single { it.id == 30L })
    }

    @Test fun `godzina podpowiada się dziś, znika przy innym dniu i daje się ustawić`() {
        val model = model(category = BuiltInCategories.CAR_WASH)
        assertEquals("14:18", model.currentForm!!.time)
        assertFalse(model.now().changed)
        model.setDate(today.minusDays(2))
        assertEquals("", model.currentForm!!.time)
        model.setDate(today)
        assertEquals("14:18", model.currentForm!!.time)
        model.setTime(LocalTime.of(9, 5))
        model.setDate(today.minusDays(2))
        assertEquals("wpisana godzina zostaje", "09:05", model.currentForm!!.time)
        val without = model().apply { setTime(null); setDate(today.minusDays(1)); setDate(today) }
        assertEquals("usunięta nie wraca", "", without.currentForm!!.time)
        model.setAmount("35")
        assertEquals(today.minusDays(2) to LocalTime.of(9, 5), model.saved().run { date to time })
    }

    @Test fun `w poprawianym wpisie można godzinę dodać i usunąć`() {
        fun edit(time: LocalTime?): LocalTime? {
            val model = model(id = 7).apply { now(); setTime(time) }
            model.now()
            model.save()
            model.state.await { it.save == EntrySaveState.Saved }
            return entries().single { it.id == 7L }.time
        }
        assertEquals("nieznana godzina nie jest zgadywana", "", model(id = 7).currentForm!!.time)
        assertEquals(LocalTime.of(18, 0), edit(LocalTime.of(18, 0)))
        assertEquals("18:00", model(id = 7).currentForm!!.time)
        assertNull(edit(null))
    }

    @Test fun `kategoria i tekst na start nie liczą się jako zmiana`() {
        assertFalse(model(category = BuiltInCategories.CAR_WASH).now().changed)
        val named = model(text = "Przegląd").now()
        assertFalse(named.changed)
        assertEquals(2, named.suggestions.size)
    }

    @Test fun `przerwany formularz wraca po zamknięciu aplikacji`() {
        val saved = SavedStateHandle()
        model(saved).apply { setText("olej"); setAmount("380"); addItem() }
        val restored = model(SavedStateHandle(saved.keys().associateWith { saved[it] }))
        assertEquals(listOf("olej", "") to 1, restored.currentForm!!.run { items.map { it.text } to open })
        assertTrue(restored.now().changed)
    }

    @Test fun `ubezpieczenie - zaznaczony zakres, jedna cena i dopisek`() {
        val model = model()
        model.setText("polisa OC")
        model.pick(model.now().suggestions.single())
        assertEquals(setOf(Cover.OC) to "", model.now().form.items.single().run { covers to text })
        model.toggleCover(Cover.NNW)
        model.toggleCover(Cover.AC)
        model.toggleCover(Cover.NNW)
        model.setText("PZU")
        model.setAmount("2400")
        val saved = model.saved()
        assertEquals(listOf(ExpenseItem(BuiltInCategories.POLICY, 240000, "OC, AC; PZU")), saved.items)
        val again = model(id = saved.id)
        val form = again.state.await { it.ready }.form.items.single()
        assertEquals(setOf(Cover.OC, Cover.AC) to "PZU", form.covers to form.text)
        again.setCategory(BuiltInCategories.INSPECTION)
        again.save()
        again.state.await { it.save == EntrySaveState.Saved }
        assertEquals("przy innej kategorii zakres znika, a dopisek zostaje", ExpenseItem(BuiltInCategories.INSPECTION, 240000, "PZU"), (runBlocking { repo.entry(saved.id) } as Expense).items.single())
    }
}
