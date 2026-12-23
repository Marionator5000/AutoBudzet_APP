package pl.autobudzet.app.ui.car

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Divide
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.due
import pl.autobudzet.core.rateNano

class PurchaseFormTest {
    private val full = PurchaseForm(PurchaseKind.LOAN, "85 000,00", "2025-12-03", own = "25000", amount = "1245", count = "60", first = "2026-01-10")
    private val date = LocalDate.of(2025, 12, 3)

    private fun math(form: PurchaseForm = full, known: KnownPurchase = KnownPurchase(today)) = PurchaseMath(form, known)

    @Test fun `raty jak na makiecie`() {
        val figures = math().figures()!!
        assertEquals(6000000L to 1470000L, figures.creditGr to figures.interestGr)
        assertEquals("Razem z wkładem 99 700,00 zł. Ostatnia rata 10.12.2030. Oprocentowanie około 9,0% rocznie.", figures.text)
        val result = math().result(62100)
        assertEquals(Bought(8500000, date), result.bought)
        assertEquals(listOf(Expense(0, 0, date, 62100, listOf(ExpenseItem(BuiltInCategories.OWN_PAYMENT, 2500000)))), result.payments)
        val loan = result.loan!!
        assertEquals(Loan(0, 124500, YearMonth.of(2026, 1), 10, 60), loan.copy(credit = null))
        assertEquals(6000000L to LocalDate.of(2026, 1, 10), loan.credit!!.amountGr to loan.credit!!.from)
    }

    @Test fun `wkład w złotych liczy procent, a w procentach złote`() {
        assertEquals("29,4", math().computedPercent)
        assertEquals(null, math().computedOwn)
        val percent = full.copy(own = "", percent = "20")
        assertEquals("17 000,00", math(percent).computedOwn)
        assertEquals("68 000,00", math(percent).computedCredit)
        assertEquals("po zmianie ceny", "18 000,00", math(percent.copy(price = "90000")).computedOwn)
        assertEquals("bez wkładu", "85 000,00", math(full.copy(own = "")).computedCredit)
        assertEquals("sama cena, jeszcze bez liczb", listOf(null, null, null), math(PurchaseForm()).run { listOf(computedOwn, computedPercent, computedCredit) })
    }

    @Test fun `kwotę kredytu da się poprawić, na przykład o prowizję`() {
        val figures = math(full.copy(credit = "61200")).figures()!!
        assertEquals(6120000L to 1350000L, figures.creditGr to figures.interestGr)
        assertEquals("wpłata własna bez zmian", 2500000L, math(full.copy(credit = "61200")).result(0).payments.single().amountGr)
    }

    @Test fun `gotówka to jeden wpis z ceną, a pominięcie nic`() {
        val cash = math(PurchaseForm(PurchaseKind.CASH, "85000", "2025-12-03")).result(5)
        assertEquals(listOf(Expense(0, 0, date, 5, listOf(ExpenseItem(BuiltInCategories.CAR_PRICE, 8500000)))) to null, cash.payments to cash.loan)
        assertEquals(PurchaseResult(null, emptyList(), null), math(PurchaseForm(PurchaseKind.SKIP, price = "x")).result(5))
        assertEquals(null, math(PurchaseForm(PurchaseKind.SKIP, price = "x")).problem)
        assertEquals("bez wkładu nie ma wpłaty", 0, math(full.copy(own = "0", amount = "1600")).result(5).payments.size)
    }

    @Test fun `mówi, czego brakuje`() {
        fun problem(form: PurchaseForm) = math(form).problem
        assertEquals("Wpisz cenę auta", problem(PurchaseForm()))
        assertEquals("Popraw liczbę w polu „Cena auta”", problem(full.copy(price = "85k")))
        assertEquals("Wybierz datę zakupu", problem(full.copy(date = null)))
        assertEquals("Popraw liczbę w polu „Wkład własny”", problem(full.copy(own = "x")))
        assertEquals("Popraw liczbę procent", problem(full.copy(own = "", percent = "120")))
        assertEquals("Wkład własny jest większy niż cena", problem(full.copy(own = "90000")))
        assertEquals("Przy takim wkładzie nie ma czego spłacać. Wybierz „Gotówka”", problem(full.copy(own = "85000")))
        assertEquals("Popraw liczbę w polu „Kwota kredytu”", problem(full.copy(credit = "x")))
        assertEquals("Wpisz kwotę raty", problem(full.copy(amount = "")))
        assertEquals("Wpisz liczbę rat", problem(full.copy(count = "")))
        assertEquals("Popraw liczbę rat", problem(full.copy(count = "601")))
        assertEquals("Wybierz datę pierwszej raty", problem(full.copy(first = null)))
        assertEquals("Raty dają razem 48 000,00 zł, mniej niż kredyt. Popraw liczby", problem(full.copy(amount = "800")))
        assertEquals("zero odsetek jest w porządku", null, problem(full.copy(amount = "1000")))
        assertEquals("Bez odsetek.", math(full.copy(amount = "1000")).figures()!!.text.takeLast(12))
        assertEquals(null, problem(full))
    }

    private fun paid(category: Long, gr: Long, id: Long = 90) = Expense(id, 1, date, null, listOf(ExpenseItem(category, gr)))
    private val loan = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60)
    private val installments = loan.due(today, emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = i + 1L) }
    private val price = PurchaseForm(PurchaseKind.LOAN, "85000", "2025-12-03")

    @Test fun `tego, co już jest w historii, nie dodaje drugi raz`() {
        for (category in listOf(BuiltInCategories.OWN_PAYMENT, BuiltInCategories.CAR_PRICE)) {
            val math = math(price, KnownPurchase(today, installments + paid(category, 2500000), loan.copy(added = 12)))
            assertEquals(null, math.problem)
            assertEquals("29,4", math.computedPercent)
            assertEquals(6000000L to 1470000L, math.figures()!!.run { creditGr to interestGr })
            val result = math.result(0)
            assertEquals("także wpłata zapisana jako cena auta", emptyList<Expense>(), result.payments)
            assertEquals("raty zostają, dochodzi tylko kredyt", loan.copy(added = 12), result.loan!!.copy(credit = null))
            assertEquals(6000000L to LocalDate.of(2026, 1, 10), result.loan.credit!!.run { amountGr to from })
            assertEquals(Divide.UNDIVIDED, result.divide)
        }
    }

    @Test fun `gotówka nie dolicza ceny, gdy za auto już coś zapłacono`() {
        val cash = price.copy(kind = PurchaseKind.CASH)
        for (known in listOf(listOf(paid(BuiltInCategories.OWN_PAYMENT, 2500000)), listOf(paid(BuiltInCategories.CAR_PRICE, 8500000)), installments)) {
            assertEquals(emptyList<Expense>(), math(cash, KnownPurchase(today, known)).result(0).payments)
        }
        assertEquals("bez wpłat dodaje całą", 8500000L, math(cash, KnownPurchase(today, listOf(paid(BuiltInCategories.PARKING, 500)))).result(0).payments.single().amountGr)
        assertEquals("W historii jest już więcej wpłat, niż wynosi cena", math(price, KnownPurchase(today, listOf(paid(BuiltInCategories.CAR_PRICE, 9000000)), loan)).problem)
    }

    @Test fun `ponowne otwarcie nie rusza oprocentowania, a inna kwota kredytu liczy wszystko od nowa`() {
        val credit = Credit(6000000, LocalDate.of(2026, 1, 10), 9583333)
        val saved = loan.copy(added = 12, amountGr = 130500, credit = credit)
        val divided = installments.map { it.copy(items = listOf(it.items[0].copy(amountGr = 80000), ExpenseItem(BuiltInCategories.INTEREST, 44500))) }
        val known = KnownPurchase(today, divided + paid(BuiltInCategories.OWN_PAYMENT, 2500000), saved)
        val same = math(price.copy(credit = "60 000,00", price = "86000"), known)
        assertEquals("sama poprawka ceny", saved to 0, same.result(0).loan to same.due().divided.size)
        val more = math(price.copy(credit = "61200"), known)
        assertEquals("wpisane ręcznie zostaje", Divide.ALL to 9583333L, more.divide to more.loan().credit!!.rateNano)
        val counted = saved.copy(credit = credit.copy(rateNano = rateNano(6000000, 124500, 60)!!))
        val fromContract = math(price.copy(credit = "61200"), KnownPurchase(today, known.entries, counted))
        assertEquals("policzone liczy się od nowa z umowy, a nie z obecnej raty", 814 to 12, fromContract.loan().credit!!.yearlyBasisPoints to fromContract.due().divided.size)
        assertEquals(listOf(82989L, 41511L), fromContract.due().divided.minBy { it.date }.items.map { it.amountGr })
    }

    @Test fun `plan skrócony po nadpłacie nie blokuje zapisu`() {
        val overpayment = Expense(99, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 2000000, "nadpłata")))
        val math = math(price, KnownPurchase(today, installments + overpayment + paid(BuiltInCategories.OWN_PAYMENT, 2500000), loan.copy(added = 12, count = 39)))
        assertEquals(null, math.problem)
        assertEquals(898, math.loan().credit!!.yearlyBasisPoints)
        assertEquals("Ostatnia rata 10.03.2029.", math.figures()!!.text.substringAfter("zł. ").substringBefore(" Oprocentowanie"))
    }

    @Test fun `gdy raty nie mają numerów, pyta o umowę`() {
        val byHand = installments.map { it.copy(items = listOf(it.items[0].copy(description = null))) }
        val known = KnownPurchase(today, byHand + paid(BuiltInCategories.OWN_PAYMENT, 2500000), loan.copy(added = 12, count = 39))
        assertEquals(null, known.contract)
        assertEquals("Wpisz kwotę raty", math(price, known).problem)
        assertEquals("Raty dają razem 48 555,00 zł, mniej niż kredyt. Popraw liczby", math(price.copy(amount = "1245", count = "39"), known).problem)
        val math = math(price.copy(amount = "1245", count = "60"), known)
        assertEquals(null to 898, math.problem to math.loan().credit!!.yearlyBasisPoints)
        assertEquals("plan rat się nie zmienia", 39 to 12, math.loan().count to math.due().divided.size)
    }
}
