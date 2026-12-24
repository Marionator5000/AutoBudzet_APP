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
import pl.autobudzet.core.forecast
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.repaid
import pl.autobudzet.core.schedule
import pl.autobudzet.core.yearlyBasisPoints

class PurchaseFormTest {
    private val full = PurchaseForm(PurchaseKind.LOAN, "85 000,00", "2025-12-03", own = "25000", amount = "1245", count = "60", first = "2026-01-10")
    private val date = LocalDate.of(2025, 12, 3)

    private fun math(form: PurchaseForm = full, known: KnownPurchase = KnownPurchase(today)) = PurchaseMath(form, known)

    /** Kredyt i wszystkie odsetki, także przyszłe. */
    private fun PurchaseMath.totals(known: List<Expense> = emptyList()): Pair<Long, Long> {
        val due = due()
        val loan = loan().copy(added = due.added)
        val changed = due.divided.associateBy { it.id }
        val after = known.map { changed[it.id] ?: it } + due.entries
        return loan.credit!!.amountGr to loan.repaid(after)!!.interestGr + loan.forecast(after)!!.interestGr
    }

    @Test fun `raty jak na makiecie`() {
        assertEquals(6000000L to 1470000L, math().totals())
        assertEquals(898, math().loan().yearlyBasisPoints(emptyList()))
        val result = math().result(62100)
        assertEquals(Bought(8500000, date), result.bought)
        assertEquals(listOf(Expense(0, 0, date, 62100, listOf(ExpenseItem(BuiltInCategories.OWN_PAYMENT, 2500000)))), result.payments)
        val loan = result.loan!!
        assertEquals(Loan(0, 124500, YearMonth.of(2026, 1), 10, 60), loan.copy(credit = null))
        assertEquals("oprocentowanie wynika z rat", Credit(6000000, LocalDate.of(2026, 1, 10)), loan.credit)
    }

    @Test fun `lista zapłaconych rat - zmiana przechodzi na następne, a brakującej nie ma`() {
        val start = math()
        assertEquals((1..12).toList() to true, start.rows.map { it.number } to start.toReview)
        assertEquals(setOf(124500L), start.rows.map { it.gr }.toSet())
        val changed = full.copy(changes = listOf(PaidChange(7, 120561, following = true), PaidChange(10, 121796, following = true), PaidChange(3, 130000), PaidChange(5, null)))
        val rows = math(changed).rows.map { it.gr }
        assertEquals(listOf(124500L, 124500, 130000, 124500, null, 124500, 120561, 120561, 120561, 121796, 121796, 121796), rows)
        val result = math(changed).result(0)
        assertEquals("przyszłe raty mają ostatnią kwotę", 121796L, result.loan!!.amountGr)
        assertEquals(12 to null, result.reviewed!!.paid.size to result.reviewed.paid[5])
        assertEquals("późniejsza poprawka zastępuje wcześniejsze", listOf(124500L, 119000L), math(changed.with(PaidChange(7, 119000, following = true), 12)).run { listOf(this.rows[5].gr, result(0).loan!!.amountGr) })
        assertEquals("tylko ostatnia, więc następne jak umowa", 124500L, math(full.copy(changes = listOf(PaidChange(12, 100000)))).result(0).loan!!.amountGr)
        assertEquals("rata wraca na listę", 124500L, math(full.copy(changes = listOf(PaidChange(5, null), PaidChange(5, 124500)))).rows[4].gr)
        assertEquals("raty dopiero będą", emptyList<PaidRow>() to null, math(full.copy(first = "2027-01-10")).let { it.rows to it.result(0).reviewed })
        assertEquals("poprawki rat, których już nie ma na liście", 124500L, math(full.copy(first = "2027-01-10", changes = changed.changes)).result(0).loan!!.amountGr)
    }

    private fun byHand(vararg amounts: Pair<Int, Long>) = amounts.map { (month, gr) -> Expense(100L + month, 1, LocalDate.of(2026, month, 12), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr))) }
    private fun PurchaseMath.after(history: List<Expense>) = due().let { due -> due.divided.associateBy { it.id }.let { new -> history.map { new[it.id] ?: it } } + due.entries }

    @Test fun `lista i zapis widzą te same raty z historii, także po zmianie kwoty`() {
        val three = byHand(1 to 124500, 2 to 124500, 3 to 124500)
        val math = math(full.copy(changes = listOf(PaidChange(7, 120561, following = true))), KnownPurchase(today, three))
        assertEquals(3 to 9, math.rows.count { it.known } to math.rows.count { !it.known })
        assertEquals("nic nie dochodzi drugi raz", (4..12).toList(), math.due().entries.map { it.date.monthValue })
        val after = math.after(three)
        assertEquals("ręczne też mają podział", List(12) { 2 }, after.map { it.items.size })
        assertEquals("i nie są nadpłatami", 12, math.loan().copy(added = 12).schedule(after.mapIndexed { i, entry -> entry.copy(id = i + 1L) }).count { it.paid && it.number != null })

        val lowered = byHand(*(1..12).map { it to if (it < 7) 124500L else 120561L }.toTypedArray())
        val all = math(full, KnownPurchase(today, lowered))
        assertEquals("także po zmianie stopy", 12 to 0, all.rows.count { it.known } to all.due().entries.size)
        assertEquals("na liście są kwoty z historii", 120561L, all.rows.last().gr)
        assertEquals("następna taka jak ostatnia", 120561L to LocalDate.of(2027, 1, 10), all.nextGr to all.nextDate)
        val half = math(full, KnownPurchase(today, lowered.take(8)))
        assertEquals("propozycje też", listOf(120561L, 120561L), half.rows.takeLast(2).map { it.gr })
    }

    @Test fun `ostatnia poprawka raty na liście zastępuje poprzednią`() {
        val form = full.with(PaidChange(12, 1300000, following = true), 12).with(PaidChange(12, 124500), 12)
        assertEquals("pomyłka nie zostaje w przyszłej racie", 124500L to 124500L, math(form).run { rows.last().gr to nextGr })
    }

    @Test fun `druga poprawka tej samej raty nie cofa następnych`() {
        val form = full.with(PaidChange(7, 120561, following = true), 12).with(PaidChange(7, null), 12)
        assertEquals(listOf(null, 120561L, 120561L), math(form).run { listOf(rows[6].gr, rows[7].gr, nextGr) })
    }

    @Test fun `wyjątkowa rata z historii nie staje się przyszłą, a gdy przyszła jest inna, lista to pokazuje`() {
        fun known(last: Long, day: Int = 12) = KnownPurchase(today, byHand(*(1..12).map { it to if (it == 12) last else 124500L }.toTypedArray()).map { if (it.date.monthValue == 12) it.copy(date = it.date.withDayOfMonth(day)) else it })
        assertEquals("w dniu raty to na pewno rata", Triple(124500L, false, 0), math(full, known(200000, day = 10)).run { Triple(nextGr, toReview, unrecognised.size) })
        val unsure = math(full, known(200000))
        assertEquals("innego dnia lista mówi, że jest taka wpłata", Triple(124500L, true, listOf(200000L)), unsure.run { Triple(nextGr, toReview, unrecognised.map { it.amountGr }) })
        assertEquals("po zaznaczeniu nic nie dochodzi", 0, math(full.with(PaidChange(12, null), 12), known(200000)).due().entries.size)
        assertEquals("podobna do zmiany stopy", 121000L to true, math(full, known(121000)).run { nextGr to toReview })
        val fee = byHand(1 to 124500).map { it.copy(items = it.items + ExpenseItem(BuiltInCategories.COMMISSION, 50000)) }
        assertEquals("sama rata, bez prowizji", 124500L, math(full, KnownPurchase(today, fee)).run { rows[0].gr.also { assertEquals(it, nextGr) } })
        val hole = byHand(*(1..12).filter { it != 4 }.map { it to if (it < 4) 124500L else 120561L }.toTypedArray())
        assertEquals("brakująca dawna rata nie zmienia przyszłej", 120561L, math(full.with(PaidChange(4, 125000, following = true), 12), KnownPurchase(today, hole)).nextGr)
    }

    @Test fun `poprawiona kwota kredytu po nadpłacie ze starszej wersji zostawia oprocentowanie z umowy`() {
        val overpayment = Expense(99, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 200000, "nadpłata")))
        val rate = rateNano(6000000, 124500, 60)
        val saved = loan.copy(amountGr = 119525, added = 12, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rate))
        val math = math(price.copy(credit = "61000"), KnownPurchase(today, installments + overpayment + paid(BuiltInCategories.OWN_PAYMENT, 2500000), saved))
        assertEquals(rateNano(6100000, 124500, 60), math.loan().credit!!.rateNano)
    }

    @Test fun `raty, które są już w historii, nie wchodzą na listę drugi raz`() {
        val known = KnownPurchase(today, installments.take(3))
        val math = math(full, known)
        assertEquals(listOf(true, true, true, false), math.rows.take(4).map { it.known })
        assertEquals((4..12).toList(), math.result(0).reviewed!!.paid.keys.toList())
        assertEquals(9, math.due().entries.size)
        assertEquals("wszystkie już są", false to 0, math(full, KnownPurchase(today, installments)).run { toReview to due().entries.size })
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
        assertEquals(6120000L to 1350000L, math(full.copy(credit = "61200")).totals())
        assertEquals("60 000,00" to 6120000L, math(full.copy(credit = "61200")).run { priceMinusOwn to creditGr })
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
        assertEquals("Wpisz kwotę pierwszej raty", problem(full.copy(amount = "")))
        assertEquals("Popraw liczbę w polu „Pierwsza rata”", problem(full.copy(amount = "x")))
        assertEquals("Wpisz liczbę rat", problem(full.copy(count = "")))
        assertEquals("Popraw liczbę rat", problem(full.copy(count = "601")))
        assertEquals("Wybierz datę pierwszej raty", problem(full.copy(first = null)))
        assertEquals("Raty dają razem 48 000,00 zł, mniej niż kredyt. Popraw liczby", problem(full.copy(amount = "800")))
        assertEquals("zero odsetek jest w porządku", null, problem(full.copy(amount = "1000")))
        assertEquals("bez odsetek", 6000000L to 0L, math(full.copy(amount = "1000")).totals())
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
            assertEquals(6000000L to 1470000L, math.totals(installments))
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
        assertEquals("policzone liczy się od nowa z umowy, bo przyszła rata jest już inna", rateNano(6120000, 124500, 60) to 12, fromContract.loan().credit!!.rateNano to fromContract.due().divided.size)
        assertEquals(listOf(82989L, 41511L), fromContract.due().divided.minBy { it.date }.items.map { it.amountGr })
    }

    @Test fun `plan skrócony po nadpłacie nie blokuje zapisu`() {
        val overpayment = Expense(99, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 2000000, "nadpłata")))
        val math = math(price, KnownPurchase(today, installments + overpayment + paid(BuiltInCategories.OWN_PAYMENT, 2500000), loan.copy(added = 12, count = 39)))
        assertEquals(null, math.problem)
        val history = (installments + overpayment).let { all -> math.due().divided.associateBy { it.id }.let { new -> all.map { new[it.id] ?: it } } }
        val plan = math.loan()
        assertEquals("ostatnia rata 10.03.2029", 27 to 0L, plan.forecast(history)!!.run { installments to unpaidGr })
    }

    @Test fun `rata obniżona po nadpłacie nie blokuje poprawiania zakupu`() {
        // Tylko jedna rata sprzed nadpłaty: 60 × 996,23 zł to mniej niż kredyt
        val rate = rateNano(6000000, 124500, 60)!!
        val lowered = loan.copy(amountGr = 99623, added = 3, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rate))
        val history = installments.take(3).mapIndexed { i, entry -> if (i == 0) entry else entry.copy(items = listOf(entry.items[0].copy(amountGr = 99623))) }
        val known = KnownPurchase(today, history + paid(BuiltInCategories.OWN_PAYMENT, 2500000), lowered)
        val same = math(price.copy(price = "86000", credit = "60000"), known)
        assertEquals(null to lowered, same.problem to same.loan())
        val other = math(price.copy(credit = "61000"), known)
        assertEquals("oprocentowanie zostaje", null to rate, other.problem to other.loan().credit!!.rateNano)
    }

    @Test fun `nadpłata sprzed pierwszej raty nie ginie po poprawieniu kwoty kredytu`() {
        val start = LocalDate.of(2025, 12, 5)
        val overpayment = Expense(99, 1, start, null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 1000000, "nadpłata")))
        val saved = loan.copy(added = 12, credit = Credit(6000000, start, rateNano(6000000, 124500, 60)!!))
        val math = math(price.copy(credit = "60100"), KnownPurchase(today, installments + overpayment + paid(BuiltInCategories.OWN_PAYMENT, 2500000), saved))
        assertEquals(6010000L to start, math.loan().credit!!.run { amountGr to from })
    }

    @Test fun `gdy raty nie mają numerów, pyta o umowę`() {
        val byHand = installments.map { it.copy(items = listOf(it.items[0].copy(description = null))) }
        val known = KnownPurchase(today, byHand + paid(BuiltInCategories.OWN_PAYMENT, 2500000), loan.copy(added = 12, count = 39))
        assertEquals(null, known.contract)
        assertEquals("Wpisz liczbę rat", math(price, known).problem)
        assertEquals("Wpisz kwotę pierwszej raty", math(price.copy(count = "60"), known).problem)
        assertEquals("Raty dają razem 48 555,00 zł, mniej niż kredyt. Popraw liczby", math(price.copy(amount = "1245", count = "39"), known).problem)
        val math = math(price.copy(amount = "1245", count = "60"), known)
        assertEquals("z umowy podanej teraz", null to rateNano(6000000, 124500, 60), math.problem to math.loan().credit!!.rateNano)
        assertEquals("plan rat się nie zmienia", 39 to 12, math.loan().count to math.due().divided.size)
    }
}
