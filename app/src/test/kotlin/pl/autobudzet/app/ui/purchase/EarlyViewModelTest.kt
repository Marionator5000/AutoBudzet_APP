package pl.autobudzet.app.ui.purchase

import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.ExpenseViewModel
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.entry.NOW
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Divide
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Former
import pl.autobudzet.core.Loan
import pl.autobudzet.core.allInterestGr
import pl.autobudzet.core.due
import pl.autobudzet.core.forecast
import pl.autobudzet.core.installment
import pl.autobudzet.core.isEarly
import pl.autobudzet.core.isPayOff
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.repaid
import pl.autobudzet.core.schedule

class EarlyViewModelTest : FormTest() {
    private val plan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!))

    @Before fun loan() = runBlocking { repo.save(plan, today) }

    private fun model(payOff: Boolean = false, on: LocalDate = today) = EarlyViewModel(SavedStateHandle(), repo, payOff) { on }.also { it.state.await { s -> s.math != null } }
    private fun EarlyViewModel.fill(change: (EarlyForm) -> EarlyForm): EarlyMath { change(change); return state.await { it.math != null && it.form == currentForm }.math!! }
    private fun EarlyViewModel.saveNow() { save(); state.await { it.save == EntrySaveState.Saved } }
    private fun stored() = runBlocking { repo.loan.first()!! }
    private fun installments() = entries().filterIsInstance<Expense>().filter { it.installment() != null }.sortedWith(compareBy({ it.date }, { it.id }))

    @Test fun `nadpłata skraca kredyt, a przed zapisem widać oba wyjścia`() {
        val model = model()
        assertEquals("Wpisz kwotę nadpłaty", model.state.value.math!!.problem)
        val math = model.fill { it.copy(amount = "10000", date = "2026-12-20") }
        assertEquals(
            Outcome(37, 124500, LocalDate.of(2030, 1, 10), 377334) to Outcome(48, 99623, LocalDate.of(2030, 12, 10), 194096), math.outcomes,
        )
        assertEquals(48 to listOf("Po nadpłacie zostanie 40 046,50 zł kredytu."), math.installments to math.notes)
        model.saveNow()
        assertEquals("raty bez zmian", plan.copy(added = 12), stored())
        assertEquals(13 to "Nadpłata kredytu", installments().size to installments().last().installment())
        assertEquals(37, stored().forecast(entries())!!.installments)
    }

    @Test fun `niższa rata według banku`() {
        val model = model()
        model.fill { it.copy(amount = "10000", date = "2026-12-20", lower = true) }
        fun problem(rate: String) = model.fill { it.copy(newAmount = rate) }.problem
        assertEquals("Nowa rata musi być niższa niż 1 245,00 zł", problem("1300"))
        assertEquals("Nowa rata musi być niższa niż 1 245,00 zł", problem("x"))
        assertNull(problem(""))
        val math = model.fill { it.copy(newAmount = "990") }
        assertEquals("Nowa rata będzie od 10.01.2027.", math.notes[1])
        assertEquals("za mała rata zostawia dług", true, math.notes.last().endsWith("Sprawdź nową ratę w banku."))
        model.fill { it.copy(newAmount = "996,30") }
        model.saveNow()
        assertEquals(plan.copy(added = 12, amountGr = 99630), stored())
        runBlocking { repo.addDueInstallments(1, LocalDate.of(2027, 1, 10)) }
        assertEquals("następna już niższa", 99630L to "Rata 13 z 60", installments().last().run { amountGr to installment() })
    }

    @Test fun `mówi, co jest nie tak`() {
        runBlocking { repo.saveCar(repo.car.first()!!.copy(bought = Bought(8500000, LocalDate.of(2025, 12, 3)))) }
        val model = model().also { it.state.await { s -> s.math?.problem != null } }
        fun problem(amount: String, date: String = "2026-12-20") = model.fill { it.copy(amount = amount, date = date) }.problem
        assertEquals("Popraw liczbę w polu „Kwota nadpłaty”", problem("x"))
        assertEquals("Kwota musi być większa od zera", problem("0"))
        assertEquals("Auto kupiono 3.12.2025, więc wybierz późniejszy dzień", problem("100", "2025-12-02"))
        assertEquals("Zostało do spłaty 50 046,50 zł. Żeby zamknąć kredyt, wróć i wybierz „Spłać całość”", problem("50046,50"))
        assertNull(problem("50000"))
        val whole = model(payOff = true)
        fun payOff(amount: String, date: String = "2026-12-20") = whole.fill { it.copy(amount = amount, date = date) }.problem
        assertEquals("Popraw liczbę w polu „Kwota z banku”", payOff("x"))
        assertEquals("Zostało do spłaty 50 046,50 zł. Jeśli spłacasz tylko część, wróć i wybierz „Nadpłać”", payOff("5000"))
        assertEquals("Po tym dniu w historii są już 2 raty. Usuń z historii te, których nie było, albo wybierz późniejszy dzień", payOff("", "2026-10-15"))
        assertEquals("Po tym dniu w historii jest już 1 rata. Usuń z historii te, których nie było, albo wybierz późniejszy dzień", payOff("", "2026-11-15"))
        assertNull("trochę mniej to zaokrąglenia banku", payOff("50000"))
        assertEquals("Kwota jest o 4 953,50 zł większa niż pozostały kredyt. Ta różnica trafi do odsetek.", whole.fill { it.copy(amount = "55000") }.doubt)
    }

    @Test fun `spłata całości kończy raty, a usunięcie wpisu przywraca je`() {
        val model = model(payOff = true)
        val math = model.fill { it.copy(date = "2026-12-20") }
        assertEquals("50 046,50 zł i odsetki za dziesięć dni", 5004650L + 12317, math.estimateGr)
        assertEquals(971350L - 12317 to null, math.savedGr to math.doubt)
        model.saveNow()
        assertEquals(0L, stored().repaid(entries())!!.leftGr)
        assertEquals("Spłata kredytu", installments().last().installment())
        runBlocking { repo.addDueInstallments(1, LocalDate.of(2027, 3, 1)) }
        assertEquals("nic nie dochodzi", 13, installments().size)
        runBlocking { repo.delete(installments().last().id); repo.addDueInstallments(1, LocalDate.of(2027, 3, 11)) }
        assertEquals("po usunięciu wpisu raty wracają", 15, installments().size)
    }

    @Test fun `poprawiona kwota spłaty zmienia odsetki, a raty nie wracają`() {
        val model = model(payOff = true)
        model.fill { it.copy(date = "2026-12-20") }
        model.saveNow()
        val payoff = installments().last()
        val form = ExpenseViewModel(SavedStateHandle(), repo, payoff.id) { today.atTime(NOW) }
        form.state.await { it.ready }
        // Przy pisaniu kwota bywa przez chwilę dużo mniejsza
        listOf("5", "501", "50119,67").forEach(form::setWhole)
        form.state.await { it.form.whole == "50119,67" }
        form.save()
        form.state.await { it.save == EntrySaveState.Saved }
        assertEquals(listOf(5004650L, 7317L), installments().last().items.map { it.amountGr })
        runBlocking { repo.addDueInstallments(1, LocalDate.of(2027, 3, 11)) }
        assertEquals(13 to 0L, installments().size to stored().repaid(entries())!!.leftGr)
        val notes = LoanViewModel(SavedStateHandle(), repo) { today }.state.await { it.summary != null }.summary!!
        assertEquals("10.12.2026" to listOf("Dodane już raty (12) zostają bez zmian.", "Kredyt jest spłacony, więc raty nie dochodzą."), notes.lastDate to notes.notes)
    }

    @Test fun `usunięta nadpłata z przeszłości oddaje dawny podział, a cofnięcie przywraca nowy`() {
        val before = installments()
        val model = model()
        model.fill { it.copy(amount = "10000", date = "2026-06-20") }
        model.saveNow()
        val after = installments()
        val overpayment = after.single { it.isEarly }
        runBlocking { repo.delete(overpayment.id) }
        assertEquals(before to 5004650L, installments() to stored().repaid(entries())!!.leftGr)
        runBlocking { repo.save(overpayment) }
        assertEquals(after, installments())
        runBlocking { repo.save(overpayment.copy(date = LocalDate.of(2026, 1, 4))) }
        assertEquals("przesunięta przed pierwszą ratę dalej się liczy", LocalDate.of(2026, 1, 4), stored().credit!!.from)
        assertEquals(6000000L - 1000000, before.first().let { stored().schedule(entries()).first().leftGr })
    }

    @Test fun `kredyt dawnego auta da się spłacić bez dodawania rat, których nie było`() {
        runBlocking { repo.setFormer(1, Former(LocalDate.of(2026, 12, 15))) }
        val model = model(payOff = true, on = LocalDate.of(2027, 4, 2))
        assertEquals("Zostało do spłaty 50 046,50 zł. Sprawdź kwotę z banku", model.fill { it.copy(amount = "5000", date = "2026-12-20") }.problem)
        model.fill { it.copy(amount = "") }
        model.saveNow()
        assertEquals(13 to 0L, installments().size to stored().repaid(entries())!!.leftGr)
    }

    /** Losowe nadpłaty i spłaty, także wsteczne i w dniu raty, której aplikacja jeszcze nie dodała: zapisuje się dokładnie to, co było na ekranie. Potem poprawki i usuwanie. */
    @Test fun `zapis zgadza się z tym, co było na ekranie`() = runBlocking {
        val random = Random(20)
        repeat(40) {
            entries().filterIsInstance<Expense>().filter { it.installment() != null }.forEach { repo.delete(it.id) }
            repo.deleteLoan(1)
            var day = today
            repo.save(plan, day)
            repeat(3) { step ->
                val left = stored().repaid(entries())!!.leftGr
                if (left == 0L) return@repeat
                // Czasem mija dzień raty, zanim aplikacja ją doda
                day = if (random.nextBoolean()) day.plusDays(random.nextLong(40)) else plan.dateOf(stored().added + 1).coerceAtLeast(day)
                val payOff = step == 2 && random.nextBoolean()
                val date = if (payOff) day else day.minusDays(random.nextLong(200)).coerceAtLeast(LocalDate.of(2026, 1, 5))
                val form = EarlyForm(date.toString(), if (payOff) "" else "${random.nextLong(100, 15_000)}", lower = random.nextBoolean())
                val math = EarlyMath(form, payOff, stored(), repo.current.filterNotNull().first(), day)
                val result = math.result ?: error("$form: ${math.problem}")
                val paidBefore = entries().filterIsInstance<Expense>().filter { it.installment() != null }.associate { it.id to it.amountGr }
                repo.repayEarly(result, day)
                val after = entries()
                val loan = stored()
                val where = "powtórzenie $it, krok $step, $form, dziś $day"
                assertEquals(where, result.leftGr, loan.repaid(after)!!.leftGr)
                assertEquals(where, result.forecast, loan.forecast(after))
                assertEquals(where, result.interestGr, loan.allInterestGr(after))
                assertEquals("$where: kwoty z historii się nie zmieniają", paidBefore, after.filterIsInstance<Expense>().filter { entry -> entry.id in paidBefore }.associate { entry -> entry.id to entry.amountGr })
                assertEquals("$where: kredyt i to, co zostało, dają całość", loan.credit!!.amountGr, loan.repaid(after)!!.run { creditGr + leftGr })
                assertEquals("$where: raty z planu są po jednej", loan.added, after.count { entry -> entry is Expense && !entry.isEarly && entry.items.any { item -> item.categoryId == BuiltInCategories.INSTALLMENT } })
            }
            // Podział w historii jest zawsze taki, jak policzony od początku
            fun consistent(what: String) {
                val loan = stored()
                assertEquals("powtórzenie $it: $what", emptyList<Expense>(), loan.due(loan.dateOf(loan.added), entries(), divide = Divide.ALL).divided)
            }
            consistent("po nadpłatach")
            installments().filter { entry -> entry.isEarly && !entry.isPayOff }.forEach { entry ->
                repo.save(entry.copy(date = entry.date.minusDays(random.nextLong(60)), items = listOf(entry.items[0].copy(amountGr = random.nextLong(10_000, 900_000)))))
                consistent("po poprawce")
                val changed = repo.delete(entry.id)!!
                consistent("po usunięciu")
                repo.save(changed)
                consistent("po cofnięciu")
            }
            installments().filter { entry -> entry.isEarly }.forEach { entry -> repo.delete(entry.id) }
            consistent("bez nadpłat")
            assertEquals("pierwsze raty jak na początku", listOf(38110L, 5004650L), stored().schedule(entries())[11].run { listOf(interestGr, leftGr) })
        }
    }
}
