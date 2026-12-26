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
import pl.autobudzet.core.History
import pl.autobudzet.core.ParkingTicket
import pl.autobudzet.core.ServiceJobs
import pl.autobudzet.core.VoiceReader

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

    @Test fun `tytuł to podkategoria, a przy kilku pozycjach kategoria główna albo ich nazwy`() {
        assertEquals("Wydatek", model().now().title)
        val model = model(category = BuiltInCategories.OIL)
        assertEquals("Wymiana oleju", model.now().title)
        model.setCategory(BuiltInCategories.SERVICE)
        model.setText("Klocki")
        assertEquals("opis nie zmienia tytułu przy każdej literze", "Serwis i naprawy", model.now().title)
        model.addItem()
        assertEquals("Serwis i naprawy", model.now().title)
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
        assertEquals("Wpisz kwotę pozycji „wymiana opon” albo sumę z faktury", model.now().problem)
        model.setAmount("200")
        assertEquals("Wybierz kategorię pozycji „wymiana opon”", model.now().problem)
        model.pick(model.now().suggestions.single())
        assertEquals("580,00", model.now().total)
        val saved = model.saved()
        assertEquals(listOf(ExpenseItem(BuiltInCategories.OIL, 38000), ExpenseItem(BuiltInCategories.TYRE_CHANGE, 20000, "wymiana opon")), saved.items)
        assertEquals(58000L, saved.amountGr)
    }

    private fun jobs(vararg items: Pair<String, String>) = items.map { (name, amount) ->
        ServiceJobs.groups.flatMap { it.second }.single { it.name == name }.let { ItemForm(it.description.orEmpty(), amount, it.categoryId) }
    }

    @Test fun `suma z faktury liczy jedną brakującą kwotę`() {
        val model = model().apply { state.await { it.ready }; setJobs(jobs("Olej" to "180", "Klocki" to "320", "Akumulator" to "480", "Robocizna" to "")) }
        assertEquals("Serwis i naprawy", model.now().title)
        assertEquals("Wpisz kwotę pozycji „Robocizna” albo sumę z faktury", model.now().problem)
        model.setTotal("1640")
        assertEquals(66000L to null, model.now().run { form.restGr to problem })
        val saved = model.saved()
        assertEquals(
            listOf(ExpenseItem(4002, 18000, "Olej"), ExpenseItem(4004, 32000, "Klocki"), ExpenseItem(4005, 48000), ExpenseItem(4000, 66000, "Robocizna")), saved.items,
        )
        assertEquals(164000L, saved.amountGr)
        assertEquals("Olej, klocki i 2 inne", History.title(saved, BuiltInCategories.all.associateBy { it.id }))
        val again = model(id = saved.id).now()
        assertEquals("po otwarciu suma wynika z pozycji", listOf("", "1 640,00", null, false), again.run { listOf(form.total, total, problem, changed) })
    }

    @Test fun `gdy na fakturze jest tylko suma, reszta jest osobną pozycją`() {
        val model = model().apply { state.await { it.ready }; setJobs(jobs("Olej" to "180", "Klocki" to "", "Robocizna" to "")); setTotal("1000") }
        assertEquals(82000L to null, model.now().run { form.restGr to problem })
        val saved = model.saved()
        assertEquals(listOf(18000L, 0L, 0L, 82000L), saved.items.map { it.amountGr })
        assertEquals(ServiceJobs.UNDIVIDED, saved.items.last().description)
        assertEquals("Olej, klocki i robocizna", History.title(saved, BuiltInCategories.all.associateBy { it.id }))
        val again = model(id = saved.id)
        assertEquals("pozycje bez ceny są znowu puste", listOf("180,00", "", ""), again.now().form.items.map { it.amount })
        assertEquals(listOf(false, null, 82000L), again.now().run { listOf(changed, problem, form.restGr) })
        again.setAmountOf(1, "320")
        assertEquals("cena wpisana później zmniejsza resztę, a nie powiększa sumy", listOf(18000L, 32000L, 50000L), again.saved().items.map { it.amountGr })
    }

    @Test fun `suma, która nie zgadza się z pozycjami`() {
        val model = model().apply { state.await { it.ready }; setJobs(jobs("Olej" to "180", "Klocki" to "320")) }
        fun problem(total: String) = model.setTotal(total).let { model.now().problem }
        assertEquals("Pozycje dają razem 500,00 zł, więcej niż suma", problem("400"))
        assertEquals("Do sumy brakuje 100,00 zł. Popraw kwoty albo sumę", problem("600"))
        assertEquals("Popraw liczbę w polu „Razem”", problem("6,0,0"))
        assertEquals("Suma musi być większa od zera", problem("0"))
        assertEquals(null, problem("500"))
        assertEquals(null, problem(""))
        model.setAmountOf(1, "")
        assertEquals("Pozycje dają razem 180,00 zł, więcej niż suma", problem("100"))
        assertEquals("zero na ostatnią pozycję też jest w porządku", null, problem("180"))
    }

    @Test fun `lista prac zostawia wpisane kwoty, a jedna pozycja przejmuje sumę`() {
        val model = model().apply { state.await { it.ready }; setJobs(jobs("Olej" to "", "Klocki" to "")); setTotal("500"); setAmountOf(0, "180") }
        model.setJobs(model.currentForm!!.items + jobs("Tarcze" to ""))
        assertEquals(listOf("180", "", ""), model.now().form.items.map { it.amount })
        model.setJobs(jobs("Klocki" to ""))
        assertEquals(ItemForm("Klocki", "500", 4004) to "", model.now().form.run { items.single() to total })
        assertEquals("Klocki i hamulce", model.now().title)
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

    private fun ExpenseViewModel.say(text: String) = apply {
        speak(VoiceReader.invoice(text, now().form.items.mapNotNull { jobName(it, state.value.categories) }))
        now()
    }

    private fun ExpenseViewModel.rows() = now().form.items.map { it.text to it.amount }

    @Test fun `powiedziana faktura trafia do właściwych wierszy`() {
        val model = model().apply { state.await { it.ready }; setJobs(jobs("Klocki" to "", "Olej" to "180")) }
        model.say("klocki przednie 320 wahacz 250")
        assertEquals("nazwa z dopiskiem zastępuje zaznaczoną", listOf("Klocki przednie" to "320,00", "Olej" to "180", "Wahacz" to "250,00"), model.rows())
        model.say("klocki 330 olej 190")
        assertEquals("poprawka", listOf("Klocki przednie" to "330,00", "Olej" to "190,00", "Wahacz" to "250,00"), model.rows())
        model.say("klocki tylne 280 wymiana klocków 120 razem 1170")
        assertEquals(listOf("330,00", "190,00", "250,00", "280,00", "120,00"), model.rows().map { it.second })
        assertEquals("1 170,00" to null, model.now().run { form.total to problem })
        assertEquals(listOf(4004L, 4002L, 4000L, 4004L, 4004L), model.now().form.items.map { it.categoryId })
    }

    @Test fun `sama podkategoria dostaje powiedzianą nazwę, a pojedyncza rzecz swoją cenę`() {
        val filters = model(category = 4003).apply { state.await { it.ready } }.say("filtr kabinowy 45")
        assertEquals(listOf("Filtr kabinowy" to "45,00"), filters.rows())
        assertEquals("Filtr kabinowy", (filters.saved().items.single()).description)
        val service = model(category = BuiltInCategories.SERVICE).apply { state.await { it.ready } }.say("wahacz przedni 250")
        assertEquals(listOf("Wahacz przedni" to "250,00"), service.rows())
        val plugs = model(category = BuiltInCategories.SERVICE).apply { state.await { it.ready } }.say("4 świece 120 zł")
        assertEquals("ilość to nie cena, a sama kategoria ustępuje dokładniejszej", listOf(ItemForm("Świece", "120,00", 4007)), plugs.now().form.items)
    }

    @Test fun `kwota wpisana przed podyktowaniem faktury to jej suma`() {
        fun typed(text: String, category: Long = BuiltInCategories.SERVICE, amount: String = "1640", vararg more: ItemForm) =
            model(category = category).apply { state.await { it.ready }; setAmount(amount); now(); if (more.isNotEmpty()) setJobs(currentForm!!.items + more); say(text) }.now().run {
                form.items.map { (it.text.ifEmpty { "${it.categoryId}" }) to it.amount } to form.total
            }
        assertEquals(listOf("Olej" to "180,00", "Klocki" to "320,00", "Robocizna" to "") to "1 640,00", typed("olej 180 klocki 320 robocizna"))
        assertEquals("reszta ma swój wiersz", listOf("Olej" to "180,00", "Klocki" to "320,00", "4000" to "") to "1 640,00", typed("olej 180 klocki 320"))
        assertEquals(listOf("Olej" to "180,00", "4000" to "") to "1 640,00", typed("olej 180"))
        assertEquals("cała suma rozdzielona", listOf("Olej" to "180,00", "Klocki" to "320,00") to "500,00", typed("olej 180 klocki 320", amount = "500"))
        assertEquals("podana suma jest nowsza", listOf("Olej" to "180,00", "Klocki" to "") to "1 700,00", typed("olej 180 klocki razem 1700"))
        assertEquals("jedna rzecz bez ceny", listOf("Klocki" to "1 640,00") to "", typed("klocki"))
        assertEquals("większa cena poprawia wpisaną", listOf("Klocki" to "330,00") to "", typed("klocki 330", amount = "320"))
        assertEquals("przegląd zostaje na fakturze", listOf("Olej" to "180,00", "Klocki" to "320,00", "4001" to "") to "1 640,00", typed("olej 180 klocki 320", BuiltInCategories.SERVICE_CHECK))
        assertEquals("sam przegląd dostaje nową cenę", listOf("4001" to "600,00") to "", typed("przegląd 600", BuiltInCategories.SERVICE_CHECK))
        assertEquals("za mała na sumę, więc osobna pozycja", listOf("4001" to "100", "Olej" to "180,00") to "", typed("olej 180", BuiltInCategories.SERVICE_CHECK, "100"))
        assertEquals("akumulator to rzecz, a nie cała faktura", listOf("4005" to "480", "Olej" to "180,00") to "", typed("olej 180", 4005, "480"))
        assertEquals("zaznaczone wcześniej na liście", listOf("Klocki" to "320,00", "Olej" to "180,00", "4000" to "") to "1 640,00", typed("klocki 320 olej 180", more = arrayOf(ItemForm("Klocki", "", 4004))))
    }

    @Test fun `bilet wypełnia opłatę za parking, a tego, czego na nim nie ma, nie rusza`() {
        val model = model(category = BuiltInCategories.PARKING).apply { state.await { it.ready }; setPlace("Rynek") }
        val time = model.now().form.time
        model.fill(ParkingTicket(1200, today, null, today, LocalTime.of(16, 20)))
        assertEquals("godziny nie widać, więc zostaje podpowiedziana", listOf(today.toString(), time, "Rynek"), model.now().form.run { listOf(date, this.time, place) })
        assertEquals(ItemForm("Postój do 16:20", "12,00", BuiltInCategories.PARKING), model.now().form.items.single())
        val day = today.minusDays(2)
        model.fill(ParkingTicket(1500, day, LocalTime.of(14, 20), day, LocalTime.of(17, 0), "ul. Przykładowa 12"))
        assertEquals(listOf(day.toString(), "14:20", "ul. Przykładowa 12"), model.now().form.run { listOf(date, this.time, place) })
        assertEquals("opis z poprzedniego biletu się zmienia", "Postój 14:20–17:00" to "15,00", model.now().form.items.single().run { text to amount })
        model.setText("Koncert")
        model.fill(ParkingTicket(null, day, LocalTime.of(14, 20), day, LocalTime.of(18, 0), entry = true))
        assertEquals("własny opis i kwota zostają", "Koncert" to "15,00", model.now().form.items.single().run { text to amount })
        val saved = model.saved()
        assertEquals(listOf(day, LocalTime.of(14, 20), "ul. Przykładowa 12", 1500L), saved.run { listOf(date, this.time, place, amountGr) })
        assertEquals("następnym razem to miejsce jest znane", listOf("ul. Przykładowa 12"), model(category = BuiltInCategories.PARKING).state.await { it.ready && it.parkings.isNotEmpty() }.parkings)
    }
}
