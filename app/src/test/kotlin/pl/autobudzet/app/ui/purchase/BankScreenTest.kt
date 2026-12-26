package pl.autobudzet.app.ui.purchase

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BankBalance
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.isDivided
import pl.autobudzet.core.OVERPAYMENT
import pl.autobudzet.core.paidPoints
import pl.autobudzet.core.leftAfter
import pl.autobudzet.core.repaid

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class BankScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private var left = 0

    @Before fun loan() = runBlocking { repo.save(Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10))), today) }

    private fun current() = runBlocking { repo.loan.first()!! to repo.entries.first() }

    private fun model() = BankViewModel(SavedStateHandle(), repo).also { it.state.await { s -> s.math != null } }

    private fun open(fontScale: Float = 1f): BankViewModel {
        val model = model()
        rule.show(fontScale) { BankScreen(model) { left++ } }
        rule.waitForIdle()
        return model
    }

    private val field get() = rule.onNodeWithContentDescription("Zostało według banku, zł")

    /** Numer wpisu z ratą. */
    private fun rate(number: Int): Long = current().let { (loan, entries) -> loan.paidPoints(entries).single { it.number == number && !it.early }.entryId }

    private fun BankViewModel.math(amount: String): BankMath {
        setAmount(amount)
        return state.await { it.form.amount == amount }.math!!
    }

    @Test fun `kwota z banku jak na makiecie i zapis`() {
        val model = open()
        rule.onNodeWithText("Po racie 12 z 60, 10.12.2026").assertIsDisplayed()
        rule.onNodeWithContentDescription("Późniejsza wpłata").assertIsNotEnabled()
        rule.onNodeWithText("Przepisz kwotę z aplikacji banku albo z harmonogramu. W aplikacji jest 50\u00a0046,50\u00a0zł.").assertIsDisplayed()
        rule.onNodeWithText("Zapisz").assertIsNotEnabled()
        field.assertIsFocused().performTextInput("50119,90")
        rule.waitUntil(5_000) { rule.countText("9 880,10 zł") == 1 }
        listOf("Przepisz kwotę z aplikacji banku albo z harmonogramu. W aplikacji było 50\u00a0046,50\u00a0zł, czyli o 73,40\u00a0zł mniej.", "Dotąd spłacono", "9 953,50", "4 986,50", "5 059,90 zł")
            .forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("bank")
        val amounts = entries().associate { it.id to it.amountGr }
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        rule.waitUntil(5_000) { left == 1 }
        val (loan, entries) = current()
        assertEquals(5011990L to 505990L, loan.repaid(entries)!!.run { leftGr to interestGr })
        assertEquals(listOf(12), loan.credit!!.bank.map { it.number })
        assertEquals("kwoty wpisów te same", amounts, entries.associate { it.id to it.amountGr })
    }

    @Test fun `duża czcionka`() {
        open(fontScale = 1.3f)
        field.performTextInput("50119,90")
        rule.waitUntil(5_000) { rule.countText("9 880,10 zł") == 1 }
        rule.photo("bank-duza-czcionka")
    }

    @Test fun `komunikaty i pytanie, gdy różnica jest wielkości raty`() {
        val model = model()
        assertEquals("Wpisz kwotę z banku", model.math("").problem)
        assertEquals("Popraw liczbę w polu „Zostało według banku”", model.math("5,0,0").problem)
        assertEquals("Gdy kredyt jest już spłacony, wróć i wybierz „Spłać całość”", model.math("0").problem)
        assertEquals("Cały kredyt to 60 000,00 zł, więc nie mogło zostać więcej", model.math("60000,01").problem)
        assertEquals("Przy wpłatach z historii nie mogło tyle zostać. Sprawdź kwotę i to, po której wpłacie ją podano", model.math("45000").problem)
        assertEquals(null to null, model.math("50046,50").run { problem to doubt })
        assertEquals("W aplikacji było 50\u00a0046,50\u00a0zł, czyli tyle samo.", model.math("50046,50").difference)
        assertEquals("W aplikacji było 50\u00a0046,50\u00a0zł, czyli o 857,50\u00a0zł mniej. Sprawdź, czy to na pewno kwota po racie 12 z 60, 10.12.2026.", model.math("50904").doubt)
    }

    @Test fun `strzałki zmieniają ratę, a wpisana kwota zostaje`() {
        val model = open()
        field.performTextInput("50904")
        rule.waitUntil(5_000) { model.state.value.form.amount == "50904" }
        rule.onNodeWithContentDescription("Wcześniejsza wpłata").performClick()
        rule.waitUntil(5_000) { rule.countText("Po racie 11 z 60, 10.11.2026") == 1 }
        assertEquals(BankForm(rate(11), "50904"), model.state.value.form)
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        val (loan, entries) = current()
        assertEquals("po jedenastej z banku, a dwunasta policzona od niej", 5090400L to true, loan.leftAfter(11, entries) to (loan.leftAfter(12, entries)!! in 5002000L..5005000L))
        val again = model()
        assertEquals("przy ostatniej nie ma jeszcze kwoty z banku", BankForm(rate(12), ""), again.state.value.form)
        again.show(rate(11))
        assertEquals("a przy jedenastej jest zapisana", "50 904,00", again.state.await { it.form.entryId == rate(11) }.form.amount)
    }

    @Test fun `odsetki wpisane ręcznie w racie nie psują kwoty z banku, a kopia ją zachowuje`() {
        runBlocking { assertEquals(true, repo.confirmBalance(12, 5011990)) }
        val rate = entries().filterIsInstance<Expense>().filter { it.isDivided }.minBy { it.date }
        runBlocking { repo.save(rate.copy(items = listOf(rate.items[0].copy(amountGr = 124500 - 50000), rate.items[1].copy(amountGr = 50000)))) }
        val (loan, entries) = current()
        assertEquals(50000L, (entries.find { it.id == rate.id } as Expense).items.single { it.categoryId == BuiltInCategories.INTEREST }.amountGr)
        assertEquals(5011990L, loan.repaid(entries)!!.leftGr)
        runBlocking {
            val copy = repo.snapshot(1)!!
            repo.confirmBalance(12, 5000000)
            repo.restore(listOf(copy))
        }
        assertEquals(listOf(BankBalance(12, 5011990, 1494000)), current().first.credit!!.bank)
    }

    @Test fun `po nadpłacie wpisuje się kwotę już po niej, a po usunięciu jedynej raty ekran nie wyłącza aplikacji`() {
        runBlocking { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 50000, OVERPAYMENT)))) }
        val model = open()
        rule.onNodeWithText("Po nadpłacie z 20.12.2026").assertIsDisplayed()
        field.performTextInput("49600")
        rule.waitUntil(5_000) { model.state.value.form.amount == "49600" }
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(4960000L, current().let { (loan, entries) -> loan.repaid(entries)!!.leftGr })
        assertEquals("zapisana kwota wraca taka, jaką wpisano", "49 600,00", model().state.value.form.amount)
        runBlocking { entries().filterIsInstance<Expense>().filter { it.isDivided }.forEach { repo.delete(it.id) } }
        val empty = BankViewModel(SavedStateHandle(), repo)
        Thread.sleep(300)
        assertEquals(null, empty.state.value.math)
    }

    @Test fun `poprawiona kwota z banku zastępuje poprzednią`() {
        runBlocking { repo.confirmBalance(12, 5011990) }
        val model = open()
        assertEquals("50 119,90", model.state.value.form.amount)
        field.performTextReplacement("50100")
        rule.waitUntil(5_000) { model.state.value.form.amount == "50100" }
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(listOf(5010000L), current().first.credit!!.bank.map { it.leftGr })
    }
}
