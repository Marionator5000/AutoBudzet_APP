package pl.autobudzet.app.ui.more

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.carLine
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.refuel
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.installment
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.repaid

/** Rozstanie z autem i jego podsumowanie, na liczbach z makiet. Auto z makiety jest drugie, a pierwsze zostaje w użyciu. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class PartingTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private var id = 0L
    private val plan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!))
    private val sold = Former(LocalDate.of(2026, 12, 20), saleGr = 7200000, km = 84500)

    @Before fun fill() = runBlocking {
        id = repo.saveCar(Car(0, "Auto z makiety", FuelType.BENZYNA, 62100, uid = "b", bought = Bought(8500000, LocalDate.of(2025, 12, 3))))
        listOf(
            expense(0, LocalDate.of(2025, 12, 3), 2500000, BuiltInCategories.OWN_PAYMENT), refuel(0, LocalDate.of(2026, 12, 15), 84320, 1624000, 974400, 6000),
            expense(0, LocalDate.of(2026, 3, 1), 318000, BuiltInCategories.SERVICE), expense(0, LocalDate.of(2026, 2, 1), 245000, BuiltInCategories.POLICY), expense(0, LocalDate.of(2026, 4, 1), 112000, BuiltInCategories.PARKING),
        ).forEach { repo.save(if (it is Expense) it.copy(carId = id) else (it as pl.autobudzet.core.Refuel).copy(carId = id)) }
        repo.save(plan.copy(carId = id), today)
    }

    private fun model(hidden: MutableList<Long> = mutableListOf(), on: LocalDate = today) = PartingViewModel(SavedStateHandle(), repo, id, { hidden += it }) { on }.also { it.state.await { s -> s.math != null } }
    private fun PartingViewModel.fill(change: (PartingForm) -> PartingForm): PartingMath { change(change); return state.await { it.math != null && it.form == currentForm }.math!! }
    private fun PartingViewModel.saveNow() { save(); state.await { it.save == EntrySaveState.Saved } }
    private fun former() = runBlocking { repo.cars.first() }.single { it.id == id }.former
    private fun history() = runBlocking { repo.entriesOf(id) }
    private fun left() = runBlocking { repo.loan(id).first() }!!.repaid(history())!!.leftGr
    private fun cost() = CarCostViewModel(repo, id).state.await { it != null }!!.cost

    @Test fun `sprzedaż ze spłatą kredytu zapisuje wszystko naraz`() {
        val hidden = mutableListOf<Long>()
        val reminder = runBlocking { repo.save(Reminder(0, id, "OC", LocalDate.of(2027, 1, 5), null, 12, null)) }
        val model = model(hidden)
        assertEquals("Wpisz cenę sprzedaży", model.state.value.math!!.problem)
        val math = model.fill { it.copy(price = "72000", date = "2026-12-20", km = "84500") }
        assertEquals("spłata całości jest podpowiedziana", LoanFate.PAID_OFF to 5016967L, math.fate to math.estimateGr)
        assertEquals(2183033L to null, math.leftFromSaleGr to math.problem)
        model.saveNow()
        assertEquals(sold, former())
        assertEquals("Spłata kredytu" to 0L, (history().maxBy { it.id } as Expense).installment() to left())
        assertEquals(listOf(reminder), hidden)
        assertEquals("wybrane jest auto, które zostało", 1L, runBlocking { repo.carId() })
        assertEquals(3460367L, cost().costGr)
        assertEquals("Sprzedane za 72 000 zł" to 84500, runBlocking { repo.cars.first() }.single { it.id == id }.let { carLine(it, history()) }.run { details to km })
    }

    @Test fun `dalsze raty, przejęty kredyt i auto oddane`() {
        val entries = history()
        model().apply { fill { it.copy(price = "72000", date = "2026-12-20", loan = LoanFate.REPAYING) } }.saveNow()
        assertEquals(Former(LocalDate.of(2026, 12, 20), repaying = true, saleGr = 7200000), former())
        assertEquals("historia bez zmian", entries, history())
        assertEquals(5976000L, cost().futureGr)

        val again = model()
        assertEquals("poprawka zaczyna od tego, co zapisano", PartingForm("2026-12-20", true, "72 000,00", "", LoanFate.REPAYING), again.state.value.form)
        assertEquals(true, again.state.value.again)
        again.fill { it.copy(sold = false, loan = LoanFate.GONE) }
        again.saveNow()
        assertEquals(Former(LocalDate.of(2026, 12, 20)), former())
        assertEquals(entries to 5004650L, history() to cost().takenOverGr)
    }

    @Test fun `mówi, co jest nie tak`() {
        val model = model()
        fun problem(change: PartingForm.() -> PartingForm) = model.fill { PartingForm("2026-12-20", price = "72000").change() }.problem
        assertNull(problem { this })
        assertEquals("Popraw liczbę w polu „Cena sprzedaży”", problem { copy(price = "x") })
        assertEquals("Cena musi być większa od zera. Jeśli auto oddano za darmo, wybierz „Inaczej”", problem { copy(price = "0") })
        assertNull("bez sprzedaży cena nie ma znaczenia", problem { copy(price = "x", sold = false) })
        assertEquals("Auto kupiono 3.12.2025, więc wybierz późniejszy dzień", problem { copy(date = "2025-12-01") })
        assertEquals("Popraw liczbę w polu „Przebieg”", problem { copy(km = "x") })
        assertEquals("Popraw liczbę w polu „Kwota spłaty z banku”", problem { copy(bank = "x") })
        assertEquals("Zostało do spłaty 50 046,50 zł. Sprawdź kwotę z banku", problem { copy(bank = "500") })
        assertEquals("Po tym dniu w historii jest już 1 rata. Usuń z historii te, których nie było, albo wybierz późniejszy dzień", problem { copy(date = "2026-11-20") })
        assertNull("przy dalszych ratach to w porządku", problem { copy(date = "2026-11-20", loan = LoanFate.REPAYING) })
        assertEquals("cena nie pokrywa długu", -1016967L, model.fill { PartingForm("2026-12-20", price = "40000") }.leftFromSaleGr)
        runBlocking { repo.save(plan.copy(carId = id, added = 12, credit = null), today) }
        val without = model().fill { PartingForm("2026-12-20", price = "72000") }
        assertEquals("bez kwoty kredytu nie ma spłaty całości", false to "Wybierz, co z kredytem", without.canPayOff to without.problem)
        runBlocking { repo.deleteLoan(id) }
        assertEquals("bez rat nie pyta o kredyt", false to null, model().fill { PartingForm("2026-12-20", price = "72000") }.run { asksAboutLoan to problem })
    }

    private fun shown(vararg texts: String) = texts.forEach { rule.onNodeWithText(it).assertIsDisplayed() }

    @Test fun `sprzedaż jak na makiecie`() {
        val model = model().apply { fill { it.copy(price = "72000,00", date = "2026-12-20", km = "84500") } }
        rule.show { PartingScreen(model, today, {}) {} }
        shown("Nie mam już tego auta", "Spłacam całość", "21 830,33 zł", "50 169,67", "Zapisz")
        rule.photo("sprzedaz")
        rule.onNodeWithText("Dalej spłacam raty").performScrollTo().performClick()
        rule.waitUntil { rule.countText("Kwota spłaty z banku, zł") == 0 && model.state.value.math!!.fate == LoanFate.REPAYING }
        rule.onNodeWithText("Dalej spłacam raty").assertIsDisplayed()
    }

    @Test fun `podsumowanie jak na makiecie`() {
        model().apply { fill { it.copy(price = "72000", date = "2026-12-20", km = "84500") } }.saveNow()
        val state = CarCostViewModel(repo, id).state.await { it != null }
        rule.show { CarCostScreen(state, {}) {} }
        shown("Auto z makiety, 3.12.2025 – 20.12.2026, 22\u00a0400\u00a0km", "2 757 zł", "1,54 zł", "13 000,00 zł", "Z 85 000,00 zł na 72 000,00 zł", "5 109,67 zł", "16 494,00 zł", "9 744,00")
        rule.onNodeWithText("106 603,67 zł").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("− 72 000,00 zł").performScrollTo().assertIsDisplayed()
        assertEquals("koszt na górze i w rachunku", 2, rule.countText("34 603,67 zł"))
        rule.onNodeWithText("Auto z makiety, 3.12.2025 – 20.12.2026, 22\u00a0400\u00a0km").performScrollTo()
        rule.photo("podsumowanie")
    }

    @Test fun `podsumowanie bez ceny zakupu prosi o nią, także przy dużej czcionce`() {
        runBlocking { repo.saveCar(repo.cars.first().single { it.id == id }.copy(bought = null)); repo.setFormer(id, sold) }
        var asked = 0
        val state = CarCostViewModel(repo, id).state.await { it != null }
        rule.show(1.3f) { CarCostScreen(state, {}) { asked++ } }
        shown("Jazda, utrzymanie i odsetki", "21 480,50 zł")
        assertEquals(0, rule.countText("Skąd ta kwota"))
        rule.photo("podsumowanie-bez-ceny")
        rule.onNodeWithText("Uzupełnij zakup").performScrollTo().performClick()
        assertEquals(1, asked)
    }
}
