package pl.autobudzet.app.ui.purchase

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.car.PurchaseKind
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Loan

/** Auto jest w aplikacji od dawna, a cena i kredyt dochodzą teraz. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class PurchaseFormViewModelTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val loan = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60)
    private fun model() = PurchaseFormViewModel(SavedStateHandle(), repo) { today }.also { it.state.await { s -> s.ready } }
    private fun PurchaseFormViewModel.now() = state.await { it.ready && it.form == currentForm }
    private fun installments(): List<Expense> = entries().filterIsInstance<Expense>().filter { it.items[0].categoryId == BuiltInCategories.INSTALLMENT }.sortedBy { it.date }

    private fun addOwnAndLoan() = runBlocking {
        repo.save(expense(0, LocalDate.of(2025, 12, 3), 2500000, BuiltInCategories.OWN_PAYMENT))
        repo.save(loan, today)
        installments().first().let { repo.save(it.copy(odometerKm = 62300, time = LocalTime.NOON)) }
    }

    @Test fun `wypełnia się tym, co już jest, dzieli dawne raty i niczego nie dubluje`() {
        addOwnAndLoan()
        val before = entries()
        val model = model()
        val start = model.now()
        assertEquals(PurchaseKind.LOAN to "2025-12-03", start.form.kind to start.form.date)
        assertEquals(2500000L, start.known!!.ownGr)
        model.change { it.copy(price = "85000") }
        assertEquals(null to 12, model.now().run { problem to toDivide })
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        fun List<Entry>.facts() = map { listOf(it.id, it.date, it.odometerKm, it.time, it.amountGr) }.toSet()
        assertEquals("kwoty, daty, przebiegi i godziny bez zmian", before.facts(), entries().facts())
        assertEquals(List(12) { 2 }, installments().map { it.items.size })
        assertEquals(listOf(79586L, 44914L), installments().first().items.map { it.amountGr })
        val now = PurchaseViewModel(repo).state.await { it?.repaid != null }!!
        assertEquals(Bought(8500000, LocalDate.of(2025, 12, 3)), now.bought)
        assertEquals(listOf(995350L, 498650L, 5004650L), now.repaid!!.run { listOf(creditGr, interestGr, leftGr) })
        val again = model()
        assertEquals("drugi raz nie ma czego dzielić", 0 to "60 000,00", again.now().run { toDivide to form.credit })
    }

    @Test fun `zmiana kwoty kredytu pyta o podział od nowa`() {
        addOwnAndLoan()
        fun save(credit: String): PurchaseFormUiState {
            val model = model()
            model.change { it.copy(price = "85000", credit = credit) }
            return model.now().also { model.save(); model.state.await { it.save == EntrySaveState.Saved }; model.close() }
        }
        assertEquals(12 to false, save("").run { toDivide to again })
        assertEquals("ta sama kwota niczego nie zmienia", 0 to false, save("60 000,00").run { toDivide to again })
        assertEquals(12 to true, save("61200").run { toDivide to again })
        assertEquals(listOf(82989L, 41511L), installments().first().items.map { it.amountGr })
        assertEquals("kwoty rat bez zmian", setOf(124500L), installments().map { it.amountGr }.toSet())
    }

    @Test fun `przebieg początkowy trafia do wpisu tylko wtedy, gdy zgadza się z historią`() {
        fun cash(date: String): Expense {
            val model = model()
            model.change { it.copy(kind = PurchaseKind.CASH, price = "85000", date = date) }
            model.now()
            model.save()
            model.state.await { it.save == EntrySaveState.Saved }
            model.close()
            return entries().filterIsInstance<Expense>().single { it.items[0].categoryId == BuiltInCategories.CAR_PRICE }.also { runBlocking { repo.delete(it.id) } }
        }
        assertEquals("przed pierwszym odczytem", 80000, cash("2025-12-03").odometerKm)
        assertEquals("po wyższych odczytach", null, cash("2026-12-01").odometerKm)
    }

    @Test fun `auto za gotówkę dodaje cenę raz`() {
        fun save() {
            val model = model()
            model.change { it.copy(kind = PurchaseKind.CASH, price = "85000", date = "2025-12-03") }
            model.now()
            model.save()
            model.state.await { it.save == EntrySaveState.Saved }
        }
        save()
        save()
        val price = entries().filterIsInstance<Expense>().single { it.items[0].categoryId == BuiltInCategories.CAR_PRICE }
        assertEquals(8500000L to 80000, price.amountGr to price.odometerKm)
        assertEquals("za drugim razem forma zakupu jest już znana", PurchaseKind.CASH, model().now().form.kind)
    }

    @Test fun `przed podziałem dawnych rat pyta`() {
        addOwnAndLoan()
        val model = model()
        model.change { it.copy(price = "85000,00") }
        model.now()
        var left = 0
        rule.show { PurchaseFormScreen(model, today) { left++ } }
        rule.photo("zakup-uzupelnij")
        rule.onNodeWithText("Zapisz").performClick()
        rule.onNodeWithText("Podzielić 12 rat z historii?").assertIsDisplayed()
        rule.onNodeWithText("Wróć").performClick()
        assertEquals("rezygnacja niczego nie zapisuje", null to List(12) { 1 }, runBlocking { repo.loan.first() }!!.credit to installments().map { it.items.size })
        rule.onNodeWithText("Zapisz").performClick()
        rule.onNodeWithText("Podziel i zapisz").performClick()
        rule.waitUntil(5_000) { left == 1 }
        assertEquals(List(12) { 2 }, installments().map { it.items.size })
        assertEquals(12, runBlocking { repo.loan.first() }!!.added)
    }

    @Test fun `raty zakładane przy obecnym aucie też są najpierw do sprawdzenia, a te z historii się nie powtarzają`() {
        runBlocking {
            repo.save(expense(0, LocalDate.of(2026, 1, 12), 124500, BuiltInCategories.INSTALLMENT))
            repo.save(expense(0, LocalDate.of(2026, 5, 4), 300000, BuiltInCategories.INSTALLMENT))
        }
        val model = model()
        model.change { it.copy(kind = PurchaseKind.LOAN, price = "85000", date = "2025-12-03", own = "25000", amount = "1245", count = "60", first = "2026-01-10") }
        model.now()
        var left = 0
        rule.show { PurchaseFormScreen(model, today) { left++ } }
        rule.onNodeWithText("Dalej: sprawdź raty").performClick()
        rule.waitUntil { rule.countText("Dodaj 11 rat do historii") == 1 }
        rule.onNodeWithText("już jest w historii").assertIsDisplayed()
        rule.onNodeWithText("4.05.2026, 3 000,00 zł", substring = true).assertIsDisplayed()
        rule.photo("raty-lista-nierozpoznane")
        rule.onNodeWithContentDescription("Wróć").performClick()
        rule.waitUntil { rule.countText("Dalej: sprawdź raty") == 1 }
        assertEquals("powrót z listy nie zamyka formularza", 0 to 1, left to installments().size - 1)
        rule.onNodeWithText("Dalej: sprawdź raty").performClick()
        rule.waitUntil { rule.countText("Dodaj 11 rat do historii") == 1 }
        rule.onNodeWithText("Dodaj 11 rat do historii").performClick()
        rule.onNodeWithText("Podziel i zapisz").performClick()
        rule.waitUntil(5_000) { left == 1 }
        assertEquals("dwanaście rat i tamta wpłata", 13, installments().size)
        assertEquals(12, installments().count { it.items.size == 2 })
        assertEquals("wpisana ręcznie dostała numer", "1 z 60", installments().first().items[0].description)
    }
}
