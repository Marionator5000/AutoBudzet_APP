package pl.autobudzet.app.ui.entry

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.scan.FakeCamera
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.voice.FakeSpeech
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Divide
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Former
import pl.autobudzet.core.Loan
import pl.autobudzet.core.PAYOFF
import pl.autobudzet.core.due
import pl.autobudzet.core.installment
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.repaid

/** Rata, której kwotę zmienił bank. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class InstallmentTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val speech = FakeSpeech()
    private val plan = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10)))
    private val january = LocalDate.of(2027, 1, 10)

    @Before fun loan() = runBlocking { repo.save(plan, january) }

    private fun rates() = entries().filterIsInstance<Expense>().filter { it.installment() != null }.sortedBy { it.date }
    private fun stored() = runBlocking { repo.loan.first()!! }
    private fun model(number: Int) = ExpenseViewModel(SavedStateHandle(), repo, rates()[number - 1].id) { january.atTime(NOW) }.also { it.state.await { s -> s.ready && s.plan != null } }
    private fun ExpenseViewModel.now() = state.await { it.ready && it.form == currentForm }
    private fun ExpenseViewModel.saveNow() { now(); save(); state.await { it.save == EntrySaveState.Saved } }

    /** Podział w historii jest zawsze taki, jak policzony od początku. */
    private fun assertConsistent() = stored().let { assertEquals(emptyList<Expense>(), it.due(it.dateOf(it.added), entries(), divide = Divide.ALL).divided) }

    @Test fun `nowa kwota zmienia podział tej raty i następne`() {
        val model = model(13)
        assertNull("bez zmiany nie ma pytania", model.now().plan!!.change)
        assertEquals(listOf(37463L, 4917613L, 47L), model.now().plan!!.run { listOf(interestGr, leftGr, remaining.toLong()) })
        model.setWhole("1210")
        val change = model.now().plan!!
        assertEquals("odsetki liczą się same i są niższe", "" to true, model.now().form.items[1].amount to (change.interestGr!! < 37463))
        assertEquals(121000L to LocalDate.of(2027, 2, 10), change.nextGr to change.nextDate)
        model.setOdometer("84500")
        model.saveNow()
        val last = rates().last()
        assertEquals(121000L to 84500, last.amountGr to last.odometerKm)
        assertEquals("zapisało się to, co było na ekranie", change.interestGr to change.leftGr, last.items[1].amountGr to stored().repaid(entries())!!.leftGr)
        assertEquals(121000L, stored().amountGr)
        assertEquals("poprzednie bez zmian", List(12) { 124500L }, rates().dropLast(1).map { it.amountGr })
        assertConsistent()
        runBlocking { repo.addDueInstallments(1, LocalDate.of(2027, 2, 10)) }
        assertEquals(121000L to "Rata 14 z 60", rates().last().run { amountGr to installment() })
    }

    @Test fun `zmiana tylko jednej raty`() {
        val model = model(13)
        model.setWhole("2000")
        model.setLasting(false)
        assertEquals(124500L to 37463L, model.now().plan!!.run { nextGr to interestGr })
        model.saveNow()
        assertEquals(200000L to 124500L, rates().last().amountGr to stored().amountGr)
        assertConsistent()
    }

    @Test fun `dawna rata zmienia też późniejsze, a powrót do starej kwoty niczego nie rusza`() {
        val before = entries()
        val model = model(7)
        model.setWhole("1205,61")
        assertEquals(6, model.now().plan!!.change!!.following)
        model.setWhole("1245")
        assertEquals("odsetki wracają", null to rates()[6].items[1].amountGr, model.now().plan!!.run { change to interestGr })
        model.saveNow()
        assertEquals(before, entries())
        model(7).apply { setWhole("1205,61") }.saveNow()
        assertEquals(List(6) { 124500L } + List(7) { 120561L }, rates().map { it.amountGr })
        assertEquals(120561L, stored().amountGr)
        assertConsistent()
    }

    @Test fun `odsetki według banku zostają takie, jak je wpisano`() {
        val model = model(13)
        model.setWhole("1210")
        model.setInterest("350")
        assertEquals(35000L, model.now().plan!!.interestGr)
        model.setWhole("1211")
        assertEquals("poprawka kwoty ich nie kasuje", "350", model.now().form.items[1].amount)
        model.saveNow()
        assertEquals(listOf(86100L, 35000L), rates().last().items.map { it.amountGr })
        model(13).apply { setInterest("999999") }.now().let { assertEquals("Popraw odsetki: nie mogą być większe niż rata", it.problem) }
    }

    @Test fun `kredyt wpisany w starszej wersji - zmiana jednej raty nie gubi odsetek`() {
        runBlocking { repo.save(stored().copy(credit = plan.credit!!.copy(rateNano = rateNano(6000000, 124500, 60))), january) }
        val interest = rates().last().items[1].amountGr
        val model = model(13)
        model.setWhole("1300")
        model.setLasting(false)
        assertEquals("także na ekranie", interest, model.now().plan!!.interestGr)
        model.saveNow()
        assertEquals(listOf(130000 - interest, interest), rates().last().items.map { it.amountGr })
        model(13).apply { setWhole("1310"); setLasting(true) }.saveNow()
        assertEquals("na stałe też są odsetki", true, rates().last().items[1].amountGr > interest)
    }

    @Test fun `rata bez kwoty kredytu też przechodzi na następne`() {
        runBlocking { rates().forEach { repo.delete(it.id) }; repo.deleteLoan(1); repo.save(plan.copy(credit = null), january) }
        val model = model(13)
        model.setAmount("1210")
        assertEquals(null to 121000L, model.now().plan!!.run { interestGr to nextGr })
        model.saveNow()
        assertEquals(121000L to 121000L, rates().last().amountGr to stored().amountGr)
    }

    @Test fun `poprawka ostatniej raty nie rusza raty, którą umówiono już na przyszłość`() {
        runBlocking { repo.save(stored().copy(amountGr = 130000), january) }
        val model = model(13)
        model.setWhole("1250")
        val now = model.now()
        assertEquals("domyślnie tylko ta rata", false to 130000L, now.form.lasting to now.plan!!.nextGr)
        model.saveNow()
        assertEquals(125000L to 130000L, rates().last().amountGr to stored().amountGr)
    }

    @Test fun `bez następnych rat nie ma o nich mowy`() {
        runBlocking { repo.setFormer(1, Former(january)) }
        val model = model(13).apply { setWhole("1210") }
        assertNull("dawne auto z zatrzymanymi ratami", model.state.await { it.plan?.change != null }.plan!!.nextDate)
        runBlocking { repo.setFormer(1, null); repo.save(expense(0, january.plusDays(2), 5000000, BuiltInCategories.INSTALLMENT, PAYOFF)) }
        assertNull("po spłacie całości, także przy dawnej racie", model(7).apply { setWhole("1210") }.state.await { it.plan?.change != null }.plan!!.nextDate)
    }

    @Test fun `ręczny wpis z odsetkami na początku otwiera zwykły formularz`() {
        val entry = rates()[12].let { it.copy(items = it.items.reversed()) }
        runBlocking { repo.save(entry) }
        val state = ExpenseViewModel(SavedStateHandle(), repo, entry.id) { january.atTime(NOW) }.state.await { it.ready }
        assertEquals(null to 2, state.form.stored to state.form.items.size)
    }

    @Test fun `ekran jak na makiecie`() {
        val model = model(13)
        model.setWhole("1200,47")
        model.now()
        rule.show { EntryScreen(EntryKind.EXPENSE, model, FakeCamera(), speech, {}, {}, january) }
        listOf("Rata 13 z 60", "Od teraz taka rata co miesiąc", "Dotąd 1\u00a0245,00\u00a0zł. Następna, 10.02.2027, będzie za 1\u00a0200,47\u00a0zł.", "Z czego się składa").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithContentDescription("W tym odsetki, zł").assertIsDisplayed()
        rule.photo("rata-nowa-kwota")
        rule.onNodeWithText("47, do 10.12.2030").performScrollTo().assertIsDisplayed()
        rule.photo("rata-nowa-kwota-dol")
    }

    @Test fun `odsetki większe od raty nie zabierają klawiatury w połowie pisania`() {
        val model = model(13)
        rule.show { EntryScreen(EntryKind.EXPENSE, model, FakeCamera(), speech, {}, {}, january) }
        val field = rule.onNodeWithContentDescription("W tym odsetki, zł")
        field.performScrollTo().performTextClearance()
        // Zapomniany przecinek: przy czwartej cyfrze odsetki są większe niż rata
        for (digit in "37463") {
            field.performTextInput(digit.toString())
            rule.waitForIdle()
            field.assertIsFocused()
        }
        assertEquals("37463", model.now().form.items[1].amount)
        rule.onNodeWithText("Więcej niż rata").assertIsDisplayed()
        field.performTextReplacement("374,63")
        field.assertIsFocused()
        rule.waitUntil(5_000) { rule.countText("Więcej niż rata") == 0 && rule.countText("870,37 zł") == 1 }
    }
}
