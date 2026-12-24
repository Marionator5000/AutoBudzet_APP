package pl.autobudzet.app.ui.car

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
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

    private fun NewCarViewModel.saveNow() { next(); state.await { it.save == EntrySaveState.Saved } }

    @Test fun `auto na raty zapisuje się z wpłatą, zaległymi ratami i podziałem`() {
        val model = model().fill()
        assertEquals(
            listOf(
                "Dodam od razu 12 rat, które już minęły: od 10.01.2026 do 10.12.2026, razem 14 940,00 zł.",
                "Następne dodadzą się same, zawsze 10. dnia miesiąca. Dostaniesz wtedy powiadomienie z pytaniem o przebieg.",
            ),
            model.now().notes,
        )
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

    @Test fun `przebieg teraz działa w podpowiedziach i ostrzeżeniach, a pomyłkę da się poprawić`() {
        val model = model().fill(PurchaseForm(PurchaseKind.SKIP))
        model.saveNow()
        val refuel = RefuelViewModel(SavedStateHandle(), repo, null) { today.plusDays(1).atTime(12, 0) }
        refuel.setOdometer("74400")
        val state = refuel.state.await { it.ready && it.form.odometer == "74400" }
        assertEquals(84320, state.lastKm)
        assertEquals(true, state.odometerNotice?.suspicious)
        refuel.setOdometer("84400")
        assertEquals("Ostatnio 84 320 km, przejechane 80 km", refuel.state.await { it.form.odometer == "84400" }.odometerHint)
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
        assertEquals("policzona kwota kredytu i podsumowanie", 2, rule.countText("60 000,00"))
        assertEquals("policzone odsetki i podsumowanie", 2, rule.countText("14 700,00"))
        listOf("29,4", "zł kredytu", "zł odsetek", "Zapisz auto").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("auto-krok-3")
    }

    @Test fun `trzeci krok przy dużej czcionce`() {
        val model = model().fill()
        rule.show(1.3f) { NewCarScreen(model, today, {}) {} }
        rule.onNodeWithText("zł odsetek").performScrollTo().assertIsDisplayed()
        rule.photo("auto-krok-3-duza-czcionka")
    }
}
