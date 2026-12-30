package pl.autobudzet.app.ui.car

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.entry.RefuelViewModel
import pl.autobudzet.app.ui.more.CarViewModel
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Car
import pl.autobudzet.core.Expense
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Reading
import pl.autobudzet.core.installment

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class NewCarViewModelTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private fun model(saved: SavedStateHandle = SavedStateHandle()) = NewCarViewModel(saved, repo) { today }.also { it.state.await { s -> s.ready } }
    private fun NewCarViewModel.now() = state.await { it.ready && it.form == currentForm }
    private val loan = PurchaseForm(PurchaseKind.LOAN, "85000,00", "2025-12-03", own = "25000,00", amount = "1245,00", count = "60", first = "2026-01-10")

    private fun NewCarViewModel.fill(purchase: PurchaseForm = loan) = apply {
        change { it.copy(name = "Drugie", make = "Marka", plate = "xx 00001", year = "2019", fuel = FuelType.DIESEL) }
        now(); next()
        change { it.copy(start = "62100", now = "84320") }
        now(); next()
        changePurchase { purchase }
        now()
    }

    private fun NewCarViewModel.saveNow() {
        next()
        if (now().form.step == NewCarViewModel.REVIEW) next()
        state.await { it.save == EntrySaveState.Saved }
    }

    @Test fun `auto na raty zapisuje się z wpłatą, zaległymi ratami i podziałem`() {
        val model = model().fill()
        assertEquals(12, model.now().paid.size)
        model.saveNow()
        val car = runBlocking { repo.car.first() }!!
        assertNotEquals(Car.FIRST, car.uid)
        assertEquals(Reading(84320, today) to 62100, car.now to car.startOdometerKm)
        assertEquals("Marka" to "XX 00001", car.make to car.plate)
        val history = entries().sortedBy { it.date }
        assertEquals(13 to 39940_00L, history.size to history.sumOf { it.amountGr })
        assertEquals("wpłata ma przebieg z dnia zakupu", 62100, history[0].odometerKm)
        assertEquals("rata 12 według harmonogramu", listOf(86390L, 38110L), (history.last() as Expense).items.map { it.amountGr })
        assertEquals("pierwsze auto bez zmian", 7, runBlocking { repo.entriesOf(1).size })
    }

    @Test fun `zapłacone raty trafiają do historii dopiero po sprawdzeniu, z poprawionymi kwotami`() {
        val model = model().fill()
        model.next()
        assertEquals(NewCarViewModel.REVIEW, model.now().form.step)
        assertEquals("nic się jeszcze nie zapisało", 1, runBlocking { repo.cars.first() }.size)
        model.back()
        assertEquals(3, model.now().form.step)
        model.next()
        model.changePurchase { it.copy(changes = listOf(PaidChange(7, 120561, following = true), PaidChange(2, null))) }
        model.now()
        model.saveNow()
        val rates = entries().filterIsInstance<Expense>().filter { it.installment()?.startsWith("Rata") == true }.sortedBy { it.date }
        assertEquals(List(5) { 124500L } + List(6) { 120561L }, rates.map { it.amountGr })
        assertEquals("numery bez brakującej", listOf("1 z 60", "3 z 60"), rates.take(2).map { it.items[0].description })
        val plan = runBlocking { repo.loan.first() }!!
        assertEquals(120561L to 12, plan.amountGr to plan.added)
        runBlocking { repo.addDueInstallments(plan.carId, LocalDate.of(2027, 1, 10)) }
        assertEquals("następna w nowej wysokości", 120561L, entries().maxBy { it.date }.amountGr)
    }

    @Test fun `przebieg teraz działa w podpowiedziach i ostrzeżeniach, a pomyłkę da się poprawić`() {
        val model = model().fill(PurchaseForm(PurchaseKind.SKIP))
        model.saveNow()
        val refuel = RefuelViewModel(SavedStateHandle(), repo, null) { today.plusDays(1).atTime(12, 0) }
        refuel.setOdometer("74400")
        val state = refuel.state.await { it.ready && it.form.odometer == "74400" }
        assertEquals(84320, state.lastKm)
        assertEquals(true, state.odometerNotice?.suspicious)
        refuel.setOdometer("84400")
        assertEquals(84320, refuel.state.await { it.form.odometer == "84400" }.lastKm)
        refuel.close()
        val id = runBlocking { repo.carId() }
        val car = CarViewModel(SavedStateHandle(), repo, id) { today }
        car.state.await { it.ready && it.form.now == "84320" }
        car.change { it.copy(now = "") }
        car.save()
        car.state.await { it.save == EntrySaveState.Saved }
        assertNull(runBlocking { repo.car.first() }!!.now)
    }

    @Test fun `krok nie puści dalej z błędem, a przebieg teraz może zostać pusty`() {
        val model = model()
        model.next()
        assertEquals("Wpisz nazwę auta" to 1, model.now().run { problem to form.step })
        model.change { it.copy(name = " moje AUTO ") }
        assertEquals("Masz już auto o tej nazwie", model.now().problem)
        model.change { it.copy(name = "Drugie") }
        model.now(); model.next()
        assertEquals("Wpisz przebieg" to 2, model.now().run { problem to form.step })
        model.change { it.copy(start = "5000", now = "4000") }
        assertEquals("Teraz nie może być mniej niż na początku", model.now().problem)
        model.change { it.copy(now = "") }
        assertNull(model.now().problem)
        model.next()
        model.changePurchase { it.copy(kind = PurchaseKind.SKIP) }
        model.now()
        model.saveNow()
        assertEquals(null to emptyList<Any>(), runBlocking { repo.car.first() }!!.now to entries())
    }

    @Test fun `przerwany kreator wraca w tym samym miejscu, z zakupem`() {
        val saved = SavedStateHandle()
        model(saved).fill().back()
        val again = model(saved)
        assertEquals(2 to loan, again.now().form.run { step to purchase })
        assertEquals("Drugie", again.now().form.name)
        assertEquals(true, again.now().changed)
    }

    @Test fun `trzeci krok jak na makiecie`() {
        val model = model().fill()
        rule.show { NewCarScreen(model, today, {}) {} }
        listOf(
            "29,4", "60 000,00 zł", "Cena minus wkład własny", "Od zakupu minęło już 12 rat. Pokażę je na następnym ekranie do sprawdzenia.", "Dalej: sprawdź raty",
        ).forEach { text -> rule.onNodeWithText(text).let { if (text.startsWith("Dalej")) it else it.performScrollTo() }.assertIsDisplayed() }
        rule.photo("auto-krok-3")
    }

    @Test fun `trzeci krok przy dużej czcionce`() {
        val model = model().fill()
        rule.show(1.3f) { NewCarScreen(model, today, {}) {} }
        rule.onNodeWithText("Cena minus wkład własny").performScrollTo().assertIsDisplayed()
        rule.photo("auto-krok-3-duza-czcionka")
        rule.onNodeWithContentDescription("Popraw kwotę kredytu").performClick()
        rule.onNodeWithContentDescription("Kwota kredytu, zł").performScrollTo().performTextInput("61200")
        rule.waitUntil { rule.countText("61 200,00 zł") == 1 }
        rule.onNodeWithText("Kwota podana przez Ciebie").assertExists()
    }

    @Test fun `lista zapłaconych rat jak na makiecie`() {
        val model = model().fill(loan.copy(amount = "1244,92"))
        model.next()
        model.now()
        rule.show { NewCarScreen(model, today, {}) {} }
        rule.onNodeWithText("Sprawdź zapłacone raty").assertIsDisplayed()
        rule.onNodeWithText("7. rata, 10.07.2026").performClick()
        rule.onNodeWithText("Od 8. do 12. i wszystkie przyszłe").assertIsDisplayed()
        rule.photo("raty-lista-pytanie")
        rule.onNodeWithContentDescription("Kwota, zł").performTextClearance()
        rule.onNodeWithContentDescription("Kwota, zł").performTextInput("1205,61")
        rule.onNodeWithText("Zapisz").performClick()
        rule.waitUntil { rule.countText("niższa niż poprzednia") == 1 }
        model.changePurchase { it.with(PaidChange(10, 121796, following = true), 12) }
        rule.waitUntil { rule.countText("wyższa niż poprzednia") == 1 }
        rule.onNodeWithText("14 740,23 zł").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Dodaj 12 rat do historii").assertIsDisplayed()
        rule.onNodeWithText("Następna, 10.01.2027, będzie za 1 217,96 zł.").performScrollTo().assertIsDisplayed()
        rule.photo("raty-lista")
        rule.onNodeWithText("4. rata, 10.04.2026").performScrollTo().performClick()
        rule.onNodeWithText("Tej raty nie było").performClick()
        rule.onNodeWithText("Zapisz").performClick()
        rule.waitUntil { rule.countText("nie było") == 1 }
        rule.onNodeWithText("Dodaj 11 rat do historii").assertIsDisplayed()
    }
}
