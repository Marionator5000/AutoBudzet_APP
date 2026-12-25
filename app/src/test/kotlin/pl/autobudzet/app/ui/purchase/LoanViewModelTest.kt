package pl.autobudzet.app.ui.purchase

import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.history.historyState
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.forecast
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.yearlyBasisPoints

class LoanViewModelTest : FormTest() {
    private fun model(saved: SavedStateHandle = SavedStateHandle()) = LoanViewModel(saved, repo) { today }.also { it.state.await { s -> s.ready } }
    private fun LoanViewModel.now() = state.await { it.ready && it.form == currentForm }
    private fun LoanViewModel.fill(amount: String = "1245", date: String? = "2026-01-10", count: String = "60") = apply { change { it.copy(amount = amount, date = date, count = count) } }
    private fun LoanViewModel.saveNow() { now(); save(); state.await { it.save == EntrySaveState.Saved } }
    private fun loan(): Loan? = runBlocking { repo.loan.first() }
    private fun installments() = entries().filterIsInstance<Expense>().filter { entry -> entry.items.any { it.categoryId == BuiltInCategories.INSTALLMENT } }.sortedBy { it.date }
    private fun stored(loan: Loan, on: LocalDate = today) = runBlocking { repo.save(loan, on) }

    @Test fun `mówi, czego brakuje`() {
        val model = model()
        fun problem(amount: String, date: String?, count: String) = model.fill(amount, date, count).now().problem
        assertEquals("Wpisz kwotę raty", problem("", null, ""))
        assertEquals("Popraw liczbę w polu „Kwota raty”", problem("12x", null, ""))
        assertEquals("Kwota musi być większa od zera", problem("0", null, ""))
        assertEquals("Wybierz datę pierwszej raty", problem("1245", null, ""))
        assertEquals("Wpisz liczbę rat", problem("1245", "2026-01-10", ""))
        assertEquals("Popraw liczbę rat", problem("1245", "2026-01-10", "0"))
        assertEquals("Popraw liczbę rat", problem("1245", "2026-01-10", "6000"))
        assertEquals(null, problem("1245", "2026-01-10", "60"))
    }

    @Test fun `przed zapisem mówi, co doda, a potem dokładnie to dodaje`() {
        val model = model().fill()
        assertEquals(
            LoanSummary(
                "74 700,00", "zł razem", "10.12.2030",
                listOf(
                    "Dodam od razu 12 rat, które już minęły: od 10.01.2026 do 10.12.2026, razem 14 940,00 zł.",
                    "Następne dodadzą się same, zawsze 10. dnia miesiąca. Dostaniesz wtedy powiadomienie, z którego poprawisz kwotę albo przebieg.",
                ),
            ),
            model.now().summary,
        )
        model.saveNow()
        assertEquals(Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, added = 12), loan())
        assertEquals(12 to 1494000L, installments().size to installments().sumOf { it.amountGr })
    }

    @Test fun `raty w przyszłości, spłacone i wpisane już ręcznie`() {
        fun notes(date: String, count: String) = model().fill(date = date, count = count).now().summary!!.notes
        assertEquals(
            listOf("Raty dodadzą się same, zawsze 31. dnia miesiąca, a w krótszym miesiącu ostatniego dnia. Dostaniesz wtedy powiadomienie, z którego poprawisz kwotę albo przebieg."),
            notes("2027-01-31", "12"),
        )
        assertEquals(listOf("Dodam od razu ratę, która już minęła: 10.12.2026, 1 245,00 zł."), notes("2026-12-10", "1"))
        runBlocking { repo.save(expense(0, LocalDate.of(2026, 11, 10), 124500, BuiltInCategories.INSTALLMENT)) }
        assertEquals("W historii jest już 1 rata z tego okresu, więc nie dodam jej drugi raz.", notes("2026-11-10", "2")[1])
    }

    @Test fun `zmiana kwoty i liczby dotyczy tylko następnych rat`() {
        stored(Loan(1, 124500, YearMonth.of(2026, 1), 10, 60))
        val model = model()
        assertEquals(LoanForm("1 245,00", "2027-01-10", "60", added = 12, planned = "2027-01-10"), model.now().form)
        assertFalse(model.now().changed)
        model.change { it.copy(amount = "1300", count = "48") }
        assertEquals("46 800,00" to "zł zostało", model.now().summary!!.run { money to moneyLabel })
        model.saveNow()
        assertEquals(Loan(1, 130000, YearMonth.of(2026, 1), 10, 48, added = 12), loan())
        assertEquals(setOf(124500L), installments().map { it.amountGr }.toSet())
        assertEquals("Dodano już 12 rat, więc nie może być ich mniej", model().apply { change { it.copy(count = "11") } }.now().problem)
    }

    private fun credited(count: Int) = Loan(1, 124500, YearMonth.of(2026, 1), 10, count, credit = Credit(6000000, LocalDate.of(2026, 1, 10)))
    private fun titles() = historyState(entries(), BuiltInCategories.all, today, loan()).run { listOf(current) + earlier }.flatMap { it.rows }.map { it.title }.filter { it.startsWith("Rata") }

    /** Pozycje rat, gdyby od razu wpisano dobrą liczbę. */
    private fun rightItems(): List<List<ExpenseItem>> {
        stored(credited(60))
        return installments().map { it.items }.also { runBlocking { repo.deleteLoan(1); installments().forEach { repo.delete(it.id) } } }
    }

    @Test fun `poprawiona pomyłka w liczbie rat jest też w historii, razem z odsetkami`() {
        val right = rightItems()
        stored(credited(72))
        assertEquals("Rata 12 z 72", titles().first())
        assertFalse("bez zmiany nie ma o co pytać", model().now().asks)
        val state = model().apply { change { it.copy(count = "60") } }.now()
        assertEquals(true to true, state.asks to state.corrects)
        assertEquals("Kwoty dodanych już rat (12) się nie zmienią.", state.summary!!.notes.first())
        assertEquals("50 046,50" to "10.12.2030", state.summary!!.run { money to lastDate })
        model().apply { change { it.copy(count = "60") } }.saveNow()
        assertEquals((12 downTo 1).map { "Rata $it z 60" }, titles())
        assertEquals("tak samo, jakby od razu wpisano 60", right, installments().map { it.items })
    }

    @Test fun `gdy liczbę rat zmienił bank, odsetki w dodanych ratach zostają`() {
        stored(credited(60))
        val before = installments()
        val model = model().apply { change { it.copy(count = "72", correction = false) } }
        assertEquals("Dodane już raty (12) zostają bez zmian.", model.now().summary!!.notes.first())
        model.saveNow()
        assertEquals(before, installments())
        assertEquals("w historii widać obecną liczbę", "Rata 12 z 72", titles().first())
        runBlocking { repo.addDueInstallments(1, today) }
        assertEquals("codzienne sprawdzenie też ich nie rusza", before, installments())
    }

    @Test fun `razem z nową kwotą domyślna odpowiedź to bank`() {
        stored(credited(60))
        assertEquals(true to false, model().apply { change { it.copy(amount = "1100", count = "72") } }.now().run { asks to corrects })
    }

    @Test fun `liczbę poprawioną w starszej wersji można dokończyć samym zapisaniem`() {
        val right = rightItems()
        stored(credited(60))
        // Stan po zmianie liczby w starszej wersji: plan ma nową, a raty starą
        runBlocking { installments().forEach { rata -> repo.save(rata.copy(items = rata.items.map { it.copy(description = it.description?.replace("z 60", "z 48")) })) } }
        assertEquals("historia pokazuje obecną", "Rata 12 z 60", titles().first())
        val model = model()
        assertEquals(true to true, model.now().run { asks to corrects })
        model.saveNow()
        assertEquals(right, installments().map { it.items })
        assertFalse(model().now().asks)
    }

    @Test fun `nowy dzień następnej raty przesuwa też kolejne`() {
        stored(Loan(1, 124500, YearMonth.of(2026, 1), 10, 60))
        model().apply { change { it.copy(date = "2027-01-31") } }.saveNow()
        val after = loan()!!
        assertEquals(listOf("2027-01-31", "2027-02-28", "2027-03-31"), (13..15).map { after.dateOf(it).toString() })
        assertEquals("dodane zostają na swoich miejscach", 12, installments().size)
    }

    @Test fun `rata, która doszła w czasie wpisywania, nie dochodzi drugi raz`() {
        stored(Loan(1, 124500, YearMonth.of(2026, 1), 23, 60), on = today.minusDays(1))
        val model = model().apply { change { it.copy(amount = "1300") } }
        model.now()
        runBlocking { repo.addDueInstallments(1, today) }
        model.saveNow()
        assertEquals(12, installments().size)
        assertEquals(12 to LocalDate.of(2027, 1, 23), loan()!!.run { added to nextDate })
    }

    @Test fun `rata doszła w czasie zmiany dnia - nie powtarza się i nie ginie`() {
        stored(Loan(1, 124500, YearMonth.of(2026, 1), 23, 60), on = today.minusDays(1))
        val model = model().apply { change { it.copy(date = "2026-12-30") } }
        model.now()
        runBlocking { repo.addDueInstallments(1, today) }
        model.saveNow()
        assertEquals(12, installments().size)
        assertEquals(12 to LocalDate.of(2027, 1, 30), loan()!!.run { added to nextDate })
        assertEquals("następna dochodzi w nowym dniu", 1, runBlocking { repo.addDueInstallments(1, LocalDate.of(2027, 1, 30)) }.size)
    }

    @Test fun `ponowne założenie tych samych rat niczego nie powtarza`() {
        stored(Loan(1, 124500, YearMonth.of(2026, 1), 10, 60))
        runBlocking { repo.deleteLoan(1) }
        val model = model().fill()
        assertEquals("W historii jest już 12 rat z tego okresu, więc nie dodam ich drugi raz.", model.now().summary!!.notes.first())
        model.saveNow()
        assertEquals(12 to 12, installments().size to loan()!!.added)
    }

    @Test fun `przerwany formularz wraca po zamknięciu aplikacji`() {
        val saved = SavedStateHandle()
        model(saved).fill(count = "5")
        val restored = model(SavedStateHandle(saved.keys().associateWith { saved[it] }))
        assertEquals("5", restored.now().form.count)
    }

    private val credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!)
    private val divided = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, credit = credit)

    @Test fun `nowa rata mówi, jakie jest nowe oprocentowanie, a liczba rat zostaje`() {
        stored(divided)
        model().saveNow()
        assertEquals("sam podgląd niczego nie zmienia", credit, loan()!!.credit)
        val model = model()
        assertEquals(Triple("50 046,50", "zł kredytu zostało", "10.12.2030"), model.now().summary!!.run { Triple(money, moneyLabel, lastDate) })
        assertEquals("Z kwoty raty wynika oprocentowanie około 9,0% rocznie.", model.now().summary!!.notes.last())
        model.change { it.copy(amount = "1000") }
        assertEquals("Po ostatniej racie zostanie do spłaty 14 087,59 zł. Sprawdź kwotę raty.", model.now().summary!!.notes.let { it[it.lastIndex - 1] })
        model.change { it.copy(amount = "1305") }
        assertEquals("Z kwoty raty wynika oprocentowanie około 11,5% rocznie." to "10.12.2030", model.now().summary!!.run { notes.last() to lastDate })
        model.saveNow()
        assertEquals("od teraz oprocentowanie wynika z rat", credit.copy(rateNano = null) to 130500L, loan()!!.run { this.credit to amountGr })
    }

    @Test fun `oprocentowanie wpisane kiedyś ręcznie ustępuje nowej racie`() {
        stored(divided.copy(credit = credit.copy(rateNano = 9583333)))
        model().apply { change { it.copy(amount = "1200") } }.saveNow()
        assertEquals("niższe niż wpisane, bo rata jest niższa", true, loan()!!.yearlyBasisPoints(entries())!! < 1150)
        assertEquals("kredyt spłaci się w terminie", 48 to 0L, loan()!!.forecast(entries())!!.run { installments to unpaidGr })
    }

    @Test fun `przesunięcie terminu rat nie gubi kredytu`() {
        stored(divided)
        model().apply { change { it.copy(date = "2027-02-15") } }.saveNow()
        assertEquals(credit to 15, loan()!!.run { credit to day })
        runBlocking { repo.addDueInstallments(1, LocalDate.of(2027, 2, 15)) }
        assertEquals(listOf(87037L, 37463L), installments().last().items.map { it.amountGr })
    }
}
