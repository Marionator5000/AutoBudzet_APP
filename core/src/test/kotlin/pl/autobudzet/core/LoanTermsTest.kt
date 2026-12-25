package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kredyt o zmiennej stopie. Aplikacja zna tylko kwoty rat, a porównuje się ją z bankiem prowadzonym obok. */
class LoanTermsTest {
    /** Bank zna stopę. Po jej zmianie liczy ratę od nowa na tyle samo rat. */
    private class Bank(var left: Long, var yearly: Double, var remaining: Int) {
        var amount = annuity()
        private fun annuity() = (yearly / 12).let { rate -> (left * rate / (1 - (1 + rate).pow(-remaining))).roundToLong() }

        fun change(yearly: Double) { this.yearly = yearly; amount = annuity() }

        /** Zwraca zapłaconą kwotę i odsetki. */
        fun pay(extra: Long = 0): Pair<Long, Long> {
            val interest = (left * yearly / 12).roundToLong()
            val paid = if (remaining == 1) left + interest else amount + extra
            left -= paid - interest
            remaining--
            if (extra > 0) shorten()
            return paid to interest
        }

        fun overpay(gr: Long, lower: Boolean) { left -= gr; if (lower) amount = annuity() else shorten() }

        private fun shorten() {
            var rest = left
            var needed = 0
            while (rest > 0 && needed < remaining) { needed++; rest -= amount - (rest * yearly / 12).roundToLong() }
            remaining = needed
        }
    }

    private val first = LocalDate.of(2026, 1, 10)
    private fun plan(amount: Long, count: Int = 60) = Loan(1, amount, YearMonth.of(2026, 1), day = 10, count = count, credit = Credit(6000000, first))
    private fun rata(number: Int, gr: Long, count: Int = 60, description: String? = "$number z $count") =
        Expense(number.toLong(), 1, first.plusMonths(number - 1L), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, description)))

    /** Historia dzielona od początku, tak jak po wpisaniu kwoty kredytu. */
    private fun Loan.divided(history: List<Expense>): List<Expense> {
        val divided = due(dateOf(added), history, divide = Divide.ALL).divided.associateBy { it.id }
        return history.map { divided[it.id] ?: it }
    }

    private val rates = listOf(0.0898, 0.0748, 0.0798)
    private fun changing(months: Int): Pair<List<Expense>, Bank> {
        val bank = Bank(6000000, rates[0], 60)
        return (1..months).map { month ->
            if (month == 7) bank.change(rates[1])
            if (month == 10) bank.change(rates[2])
            rata(month, bank.pay().first)
        } to bank
    }

    @Test
    fun `po zmianie stopy odsetki wynikają z nowej kwoty raty`() {
        val (history, bank) = changing(12)
        assertEquals(listOf(124492L, 120561L, 121796L), listOf(history[0], history[6], history[11]).map { it.amountGr })
        val loan = plan(121796).copy(added = 12)
        val divided = loan.divided(history)
        assertEquals("siódma rata", listOf(86194L, 34367L), divided[6].items.map { it.amountGr })
        assertTrue(abs(loan.repaid(divided)!!.leftGr - bank.left) <= 5)
        assertEquals("7,98% i tyle samo rat", 798 to Forecast(48, 847564, 0), loan.yearlyBasisPoints(divided) to loan.forecast(divided)!!.copy(interestGr = 847564))
        assertEquals("kwoty rat z historii się nie zmieniają", history.map { it.amountGr }, divided.map { it.amountGr })
    }

    @Test
    fun `stała rata liczy się tak samo jak dotąd`() {
        val before = plan(124500).copy(credit = Credit(6000000, first, rateNano(6000000, 124500, 60)))
        val until = LocalDate.of(2031, 1, 1)
        assertEquals(before.due(until, emptyList()).entries, plan(124500).due(until, emptyList()).entries)
    }

    @Test
    fun `jedna inna rata nie zmienia oprocentowania, a ostatnia zmiana dotyczy przyszłości`() {
        val history = (1..12).map { rata(it, if (it == 5) 200000 else 124500) }
        val loan = plan(124500).copy(added = 12)
        assertEquals(898, loan.yearlyBasisPoints(loan.divided(history)))
        val last = (1..12).map { rata(it, if (it == 12) 120000 else 124500) }
        assertEquals("tylko w grudniu", 898, loan.yearlyBasisPoints(loan.divided(last)))
        assertTrue("na stałe", loan.copy(amountGr = 120000).run { yearlyBasisPoints(divided(last)) }!! < 800)
        assertEquals("nowa rata od stycznia", 60, loan.copy(amountGr = 120000).run { schedule(divided(last)) }.size)
    }

    @Test
    fun `pierwsza rata za mała na cały kredyt i rata, która go nie spłaci`() {
        val history = listOf(rata(1, 50000)) + (2..4).map { rata(it, 124500) }
        assertEquals("oprocentowanie z drugiej", true, plan(124500).copy(added = 4).run { yearlyBasisPoints(divided(history)) }!! in 850..950)
        val low = plan(90000).copy(added = 4)
        assertTrue("dług zostanie i widać ile", low.forecast(low.divided((1..4).map { rata(it, 124500) }))!!.unpaidGr > 90000)
        assertEquals("sto razy większa kwota to pomyłka, a nie stopa", 898, plan(12450000).copy(added = 4).run { yearlyBasisPoints(divided((1..4).map { rata(it, 124500) })) })
    }

    @Test
    fun `losowe kredyty o zmiennej stopie zgadzają się z bankiem`() {
        for (seed in 1..1500) {
            val random = Random(seed)
            val count = random.nextInt(12, 97)
            val credit = random.nextLong(1_000_000, 15_000_000)
            val bank = Bank(credit, random.nextDouble(0.03, 0.14), count)
            val history = mutableListOf<Expense>()
            val interest = mutableListOf<Long>()
            var month = 0
            var onceBefore = false
            val until = random.nextInt(3, count)
            while (month < until && bank.remaining > 8 && bank.left > bank.amount * 3) {
                month++
                // Po nadpłacie bank zmienia stopę najwcześniej po następnej racie, bo dwóch zmian naraz nie da się rozdzielić
                val calm = history.lastOrNull()?.isEarly != true
                // Powrotu do tej samej raty po jednym miesiącu nie da się odróżnić od jednej wyjątkowej raty
                val earlier = history.filter { !it.isEarly }.takeLast(2).firstOrNull()?.amountGr
                val changes = month > 1 && calm && random.nextInt(6) == 0
                if (changes) {
                    val yearly = bank.yearly
                    do bank.change((yearly + random.nextDouble(-0.025, 0.025)).coerceIn(0.02, 0.15)) while (bank.amount == earlier)
                }
                // Od czasu do czasu wpłata wyraźnie większa niż rata, ale tylko raz; w miesiącu zmiany stopy nie byłoby jej po czym poznać
                val once = month > 1 && !changes && !onceBefore && random.nextInt(12) == 0 && bank.left > bank.amount * 6
                onceBefore = once
                val (paid, part) = bank.pay(if (once) bank.amount * random.nextLong(30, 90) / 100 else 0)
                history += rata(month, paid, count)
                interest += part
                if (random.nextInt(8) == 0 && bank.left > 100_000) {
                    val lower = random.nextBoolean()
                    val gr = random.nextLong(10_000, bank.left / 4)
                    val before = bank.amount
                    bank.overpay(gr, lower)
                    fun plain(gr: Long) = "${gr / 100},${(gr % 100).toString().padStart(2, '0')}"
                    val what = if (!lower) OVERPAYMENT else "$LOWERED z ${plain(before)} na ${plain(bank.amount)}"
                    history += Expense(1000L + month, 1, first.plusMonths(month - 1L).plusDays(3), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, what)))
                }
            }
            val loan = Loan(1, bank.amount, YearMonth.of(2026, 1), 10, count, month, Credit(credit, first))
            val divided = loan.divided(history)
            val app = divided.filter { !it.isEarly }.map { it.items[1].amountGr }
            // Rata ma pełne grosze, więc stopę zna się z dokładnością do ułamka grosza na racie
            assertTrue("odsetki, seed $seed: ${app.zip(interest).maxOf { (a, b) -> abs(a - b) }}", app.zip(interest).all { (a, b) -> abs(a - b) <= 5 })
            assertTrue("dług, seed $seed", abs(loan.repaid(divided)!!.leftGr - bank.left) <= 3L * month)
            val forecast = loan.forecast(divided)!!
            assertEquals("ile rat zostało, seed $seed", bank.remaining, forecast.installments)
            assertEquals("kredyt się spłaci, seed $seed", 0L, forecast.unpaidGr)
        }
    }

    @Test
    fun `raty sprawdzone przez właściciela mają jego kwoty, a brakującej nie ma`() {
        val today = LocalDate.of(2026, 12, 24)
        val (history, bank) = changing(12)
        val paid = history.associate { it.id.toInt() to it.amountGr as Long? }
        val due = plan(121796).due(today, emptyList(), creating = true, reviewed = Reviewed(paid, emptyMap()))
        assertEquals(history.map { it.amountGr } to 12, due.entries.map { it.amountGr } to due.added)
        assertTrue(abs(due.entries.sumOf { it.items[1].amountGr } - (history.sumOf { it.amountGr } - (6000000 - bank.left))) <= 5)
        val without = plan(121796).due(today, emptyList(), creating = true, reviewed = Reviewed(paid + (4 to null), emptyMap()))
        assertEquals("czwartej nie było", (1..12).filter { it != 4 }.map { "$it z 60" } to 12, without.entries.map { it.items[0].description } to without.added)
        val all = plan(124500).due(LocalDate.of(2031, 1, 1), emptyList(), creating = true, reviewed = Reviewed((1..60).associateWith { 124500L }, emptyMap()))
        assertEquals("ostatnia wyrównuje grosze", 0L, plan(124500).repaid(all.entries)!!.leftGr)
        assertEquals(60 * 124500L, all.entries.sumOf { it.amountGr })
    }

    private fun InstallmentChange.after(entries: List<Expense>) = (others + entry).associateBy { it.id }.let { new -> entries.map { new[it.id] ?: it } }

    @Test
    fun `zmiana ostatniej raty przechodzi na następne albo zostaje tylko w niej`() {
        val loan = plan(124500).copy(added = 12)
        val history = loan.divided((1..12).map { rata(it, 124500) })
        val changed = history[11].copy(odometerKm = 84500, items = listOf(history[11].items[0].copy(amountGr = 120000 - history[11].items[1].amountGr), history[11].items[1]))
        val lasting = loan.changeInstallment(changed, lasting = true, typedInterest = false, history)!!
        assertEquals(listOf(120000L, 120000L), listOf(lasting.loan.amountGr, lasting.entry.amountGr))
        assertEquals(84500 to emptyList<Expense>(), lasting.entry.odometerKm to lasting.others)
        val rate = rateNano(loan.repaid(history.take(11))!!.leftGr, 120000, 49)!!
        assertEquals("odsetki z nowej raty", (loan.repaid(history.take(11))!!.leftGr * (rate / 1e9)).roundToLong(), lasting.entry.items[1].amountGr)
        assertEquals("nadal 48 rat", 48, lasting.loan.forecast(lasting.after(history))!!.installments)
        val once = loan.changeInstallment(changed, lasting = false, typedInterest = false, history)!!
        assertEquals("odsetki jak dotąd, reszta spłaca kredyt", Triple(124500L, 120000L, history[11].items[1].amountGr), Triple(once.loan.amountGr, once.entry.amountGr, once.entry.items[1].amountGr))
        val typed = changed.copy(items = listOf(changed.items[0].copy(amountGr = 90000), changed.items[1].copy(amountGr = 30000)))
        assertEquals("wpisane ręcznie", 30000L, loan.changeInstallment(typed, lasting = true, typedInterest = true, history)!!.entry.items[1].amountGr)
        assertEquals("ta sama kwota", null, loan.changeInstallment(history[11].copy(odometerKm = 5), lasting = true, typedInterest = false, history))
    }

    @Test
    fun `zmiana dawnej raty obejmuje późniejsze o tej samej kwocie`() {
        val loan = plan(124500).copy(added = 12)
        val byHand = loan.divided((1..12).map { rata(it, 124500, description = null) })
        val changed = byHand[6].copy(items = listOf(byHand[6].items[0].copy(amountGr = 120561 - byHand[6].items[1].amountGr), byHand[6].items[1]))
        val change = loan.changeInstallment(changed, lasting = true, typedInterest = false, byHand)!!
        val after = change.after(byHand)
        assertEquals(5 to 120561L, change.following to change.loan.amountGr)
        assertEquals(List(6) { 124500L } + List(6) { 120561L }, after.map { it.amountGr })
        assertEquals("raty wpisane ręcznie dostają numery", (1..12).map { "$it z 60" }, after.map { it.items[0].description })
        assertEquals("nic już nie ma do przeliczenia", emptyList<Expense>(), change.loan.due(loan.dateOf(12), after, divide = Divide.ALL).divided)
        val once = loan.changeInstallment(changed, lasting = false, typedInterest = false, byHand)!!
        assertEquals(1, once.after(byHand).count { it.amountGr == 120561L })
        val again = after.map { if (it.id == 11L) it.copy(items = listOf(it.items[0].copy(amountGr = it.items[0].amountGr + 1000), it.items[1])) else it }
        val middle = change.loan.copy(amountGr = 121561).changeInstallment(after[6].copy(items = listOf(after[6].items[0].copy(amountGr = 85000), after[6].items[1])), lasting = true, typedInterest = false, again)!!
        assertEquals("tylko do następnej zmiany, a przyszłe zostają", 3 to 121561L, middle.following to middle.loan.amountGr)
    }

    @Test
    fun `usunięcie nadpłaty, która obniżyła ratę, przywraca poprzednią`() {
        val today = LocalDate.of(2026, 12, 24)
        val loan = plan(124500).copy(added = 12)
        val history = loan.divided((1..12).map { rata(it, 124500) })
        val amount = loan.lowerAmountGr(history, loan.overpay(1000000, LocalDate.of(2026, 12, 20), history, today))!!
        val lower = loan.overpay(1000000, LocalDate.of(2026, 12, 20), history, today, amount)
        val entry = lower.entry.copy(id = 60)
        assertEquals(listOf(99623L, 60L), listOf(lower.loan.amountGr, lower.loan.count.toLong()))
        assertEquals(48, lower.forecast.installments)
        assertEquals("po usunięciu", loan, lower.loan.divideAgain(entry, null, history)!!.first)
        assertEquals("po cofnięciu usunięcia", lower.loan, loan.divideAgain(null, entry, history + entry)!!.first)
        val next = lower.loan.due(LocalDate.of(2027, 1, 10), history + entry).entries.single().copy(id = 61)
        val later = lower.loan.copy(added = 13)
        assertEquals("gdy była już niższa rata, zostaje", later, later.divideAgain(entry, null, history + next)!!.first)
        val bank = loan.overpay(1000000, LocalDate.of(2026, 12, 20), history, today, 100100)
        val typed = bank.entry.copy(id = 60)
        assertEquals("kwota podana przez bank wraca taka sama", 100100L, loan.divideAgain(null, typed, history + typed)!!.first.amountGr)
        val once = history.dropLast(1) + rata(12, 200000)
        val after = loan.overpay(1000000, LocalDate.of(2026, 12, 20), once, today, 97745)
        assertEquals("ostatnia rata była wyjątkowa, a wraca zwykła", 124500L, after.loan.divideAgain(after.entry.copy(id = 60), null, once)!!.first.amountGr)
        val moved = entry.copy(items = listOf(entry.items[0].copy(amountGr = 900000)))
        assertEquals("poprawka kwoty nadpłaty nie rusza raty", lower.loan, lower.loan.divideAgain(entry, moved, history + moved)!!.first)
        val old = plan(124500).copy(added = 12, credit = Credit(6000000, first, rateNano(6000000, 124500, 60)))
        val fixed = old.overpay(1000000, LocalDate.of(2026, 12, 20), history, today, 99623)
        assertEquals("także przy oprocentowaniu ze starszej wersji", old, fixed.loan.divideAgain(fixed.entry.copy(id = 60), null, history)!!.first)
    }

    @Test
    fun `dwie wyjątkowe raty obok siebie nie zmieniają oprocentowania`() {
        val history = (1..13).map { rata(it, if (it == 12) 200000 else if (it == 13) 190000 else 124500) }
        val loan = plan(124500).copy(added = 13)
        val divided = loan.divided(history)
        assertEquals(898, loan.yearlyBasisPoints(divided))
        assertEquals("odsetki trzynastej od tego, co zostało", true, divided[12].items[1].amountGr in 36000..37500)
        val before = (1..12).map { rata(it, if (it == 6) 200000 else if (it > 6) 120561 else 124500) }
        assertEquals("wyjątkowa tuż przed zmianą stopy", true, plan(120561).copy(added = 12).divided(before)[5].items[1].amountGr in 41000..42500)
        val monthly = Bank(6000000, 0.09, 60)
        val changing = (1..12).map { month -> if (month > 1) monthly.change(0.09 - month * 0.001); rata(month, monthly.pay().first) }
        assertTrue("stopa zmieniana co miesiąc", plan(changing.last().amountGr).copy(added = 12).run { abs(repaid(divided(changing))!!.leftGr - monthly.left) } <= 20)
    }

    /** Kredyt zapisany przez wersję 0.020 albo 0.021: oprocentowanie jest zapisane, a nadpłata obniżyła ratę, czego jej opis nie mówi. */
    private val oldPlan = plan(124500).copy(added = 12, credit = Credit(6000000, first, rateNano(6000000, 124500, 60)))
    private fun oldLowered(gr: Long, amount: Long): Pair<Loan, List<Expense>> {
        val history = oldPlan.divided((1..12).map { rata(it, 124500) })
        return oldPlan.copy(amountGr = amount) to history + Expense(60, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, OVERPAYMENT)))
    }

    @Test
    fun `zmiana raty po nadpłacie ze starszej wersji liczy oprocentowanie z tego, co zostało`() {
        val (loan, entries) = oldLowered(1000000, 99623)
        assertEquals("sama historia tego nie mówi", false, loan.followsFromInstallments(entries))
        assertEquals("zwykły kredyt ze starszej wersji", true, oldPlan.followsFromInstallments(entries.dropLast(1)))
        val lower = loan.agreed(98000, 60, entries)
        assertEquals(812 to Forecast(48, 0, 0), lower.yearlyBasisPoints(entries) to lower.forecast(entries)!!.copy(interestGr = 0))
        assertEquals(1428, loan.agreed(110000, 60, entries).yearlyBasisPoints(entries))
        val shorter = loan.agreed(110000, 52, entries)
        assertEquals("krótszy kredyt", 40 to 0L, shorter.forecast(entries)!!.run { installments to unpaidGr })
    }

    @Test
    fun `liczba rat poprawiona po nadpłacie nie skraca kredytu drugi raz`() {
        val history = plan(124500).copy(added = 12).let { loan -> loan.divided((1..12).map { rata(it, 124500) }) }
        val entries = history + Expense(60, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 1000000, OVERPAYMENT)))
        val same = plan(121700).copy(added = 12).yearlyBasisPoints(entries)
        val loan = plan(121700, count = 49).copy(added = 12)
        assertEquals(same to 0L, loan.yearlyBasisPoints(entries) to loan.forecast(entries)!!.unpaidGr)
    }

    @Test
    fun `poprawka dawnej raty nie rusza tego, co umówiono później`() {
        val changed = oldPlan.copy(amountGr = 120561)
        val history = oldPlan.divided((1..12).map { rata(it, if (it > 6) 120561 else 124500) })
        fun edit(loan: Loan, number: Int, gr: Long, lasting: Boolean = true) =
            loan.changeInstallment(history[number - 1].let { it.copy(items = listOf(it.items[0].copy(amountGr = gr - it.items[1].amountGr), it.items[1])) }, lasting, typedInterest = false, history)!!
        val sixth = edit(changed, 6, 134500)
        assertEquals("oprocentowanie i przyszła rata zostają", changed, sixth.loan)
        assertEquals(0 to false, sixth.following to sixth.isLast)
        val last = edit(oldPlan.copy(amountGr = 130000), 12, 121000, lasting = false)
        assertEquals("umówiona już rata zostaje", 130000L to true, last.loan.amountGr to last.isLast)
    }

    @Test
    fun `jednorazowa zmiana raty wpisanej ręcznie nie robi z niej nadpłaty`() {
        val loan = plan(124500).copy(added = 12)
        val byHand = loan.divided((1..12).map { rata(it, 124500, description = null) })
        val changed = byHand[6].copy(items = listOf(byHand[6].items[0].copy(amountGr = 300000 - byHand[6].items[1].amountGr), byHand[6].items[1]))
        val change = loan.changeInstallment(changed, lasting = false, typedInterest = false, byHand)!!
        assertEquals("7 z 60" to byHand[6].items[1].amountGr, change.entry.items[0].description to change.entry.items[1].amountGr)
        assertEquals("nadal jest siódmą ratą", 7, change.loan.numberOf(change.entry, change.after(byHand)))
    }

    @Test
    fun `nadpłata obniżająca ratę wpisana po czasie nie psuje późniejszych rat i da się ją usunąć`() {
        val today = LocalDate.of(2026, 12, 24)
        val loan = plan(124500).copy(added = 12)
        val history = loan.divided((1..12).map { rata(it, 124500) })
        for (day in listOf(LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 5))) {
            val shorter = loan.overpay(1000000, day, history, today)
            val lower = loan.overpay(1000000, day, history, today, loan.lowerAmountGr(history, shorter)!!)
            val entry = lower.entry.copy(id = 60)
            val (again, divided) = loan.divideAgain(null, entry, history + entry)!!
            val after = (history + entry).map { old -> divided.find { it.id == old.id } ?: old }
            assertEquals("po dodaniu, $day", lower.loan to lower.leftGr, again to again.repaid(after)!!.leftGr)
            assertEquals("oprocentowanie bez zmian, $day", 898, again.yearlyBasisPoints(after))
            assertTrue("odsetki po nadpłacie są niższe, $day", after.filterIsInstance<Expense>().first { it.id == 12L }.items[1].amountGr in 30000..31500)
            assertEquals("kredyt się spłaci, $day", 0L, lower.forecast.unpaidGr)
            assertEquals("po usunięciu, $day", loan, again.divideAgain(entry, null, after - entry)!!.first)
        }
    }

    @Test
    fun `kwota z banku trochę inna niż policzona nie zostawia długu`() {
        val today = LocalDate.of(2026, 12, 24)
        val loan = plan(124500).copy(added = 12)
        val history = loan.divided((1..12).map { rata(it, 124500) })
        for (bank in listOf(99400L, 99623, 99700, 100100)) {
            val lower = loan.overpay(1000000, LocalDate.of(2026, 12, 20), history, today, bank)
            assertEquals("$bank", 48 to 0L, lower.forecast.run { installments to unpaidGr })
        }
    }

    @Test
    fun `kilka takich samych wyjątkowych rat, po których wraca zwykła, nie zmienia oprocentowania`() {
        val history = (1..12).map { rata(it, if (it in 6..7) 200000 else 124500) }
        val loan = plan(124500).copy(added = 12)
        val divided = loan.divided(history)
        assertEquals(898, loan.yearlyBasisPoints(divided))
        assertTrue(divided[5].items[1].amountGr in 41000..42500)
        assertTrue(divided[6].items[1].amountGr in 40000..41500)
    }

    @Test
    fun `rata wpisana po swojemu między ratami z numerami jest ratą, a nie nadpłatą`() {
        val history = (1..12).map { rata(it, if (it == 5) 138662 else 124500, description = if (it == 5) "bank" else "$it z 60") }
        val loan = plan(124500).copy(added = 12)
        assertEquals(listOf(5), loan.schedule(loan.divided(history)).filter { it.creditGr + it.interestGr == 138662L }.map { it.number })
        val overpaid = history.filter { it.id != 5L } + rata(5, 20000, description = "bank")
        assertEquals("mała wpłata nią nie jest", null, loan.numberOf(overpaid.last(), overpaid))
    }

    @Test
    fun `jednorazowa poprawka przy oprocentowaniu ze starszej wersji nie rusza innych rat`() {
        val (loan, entries) = oldLowered(1000000, 99623)
        val january = loan.due(LocalDate.of(2027, 1, 10), entries).entries.single().copy(id = 61)
        val now = loan.copy(added = 13)
        val all = entries + january
        val changed = january.copy(items = listOf(january.items[0].copy(amountGr = 110000 - january.items[1].amountGr), january.items[1]))
        val lasting = now.changeInstallment(changed, lasting = true, typedInterest = false, all)!!
        val after = lasting.after(all)
        assertEquals("nowa rata spłaca kredyt co do grosza", 47 to 0L, lasting.loan.forecast(after)!!.run { installments to unpaidGr })
        val eleventh = after[10].let { it.copy(items = listOf(it.items[0].copy(amountGr = 90000), it.items[1])) }
        val once = lasting.loan.changeInstallment(eleventh, lasting = false, typedInterest = false, after)!!
        assertEquals(emptyList<Expense>() to after[10].items[1].amountGr, once.others to once.entry.items[1].amountGr)
    }

    @Test
    fun `przy oprocentowaniu ze starszej wersji zmieniona rata zachowuje odsetki, których formularz nie podał`() {
        val history = oldPlan.divided((1..12).map { rata(it, 124500) })
        // Tak wysyła ją ekran: cała nowa kwota i puste odsetki
        fun sent(number: Int, gr: Long) = history[number - 1].let { it.copy(odometerKm = 84500, items = listOf(it.items[0].copy(amountGr = gr), it.items[1].copy(amountGr = 0))) }
        for (lasting in listOf(true, false)) {
            val loan = oldPlan.copy(amountGr = if (lasting) 119000 else 124500)
            val number = if (lasting) 11 else 12
            val before = if (lasting) history.dropLast(1) + rata(12, 119000) else history
            val change = loan.changeInstallment(sent(number, 130000), lasting, typedInterest = false, before)!!
            val interest = history[number - 1].items[1].amountGr
            assertEquals("na stałe: $lasting", listOf(130000 - interest, interest) to 84500, change.entry.items.map { it.amountGr } to change.entry.odometerKm)
        }
        assertEquals("wpisane zero zostaje", 0L, oldPlan.changeInstallment(sent(12, 130000), lasting = false, typedInterest = true, history)!!.entry.items[1].amountGr)
        val free = plan(124500).copy(added = 12)
        assertEquals("a gdy oprocentowanie wynika z rat, odsetki liczą się same", history[11].items[1].amountGr, free.changeInstallment(sent(12, 130000), lasting = false, typedInterest = false, history)!!.entry.items[1].amountGr)
    }

    @Test
    fun `nadpłata wpisana po czasie z za niską ratą z banku nie zostawia długu, a po usunięciu wyjątkowa rata ma dawne odsetki`() {
        val today = LocalDate.of(2026, 12, 24)
        val loan = plan(124500).copy(added = 12)
        val history = loan.divided((1..12).map { rata(it, 124500) })
        val lower = loan.overpay(1000000, LocalDate.of(2026, 12, 5), history, today, 99000)
        assertEquals(0L, lower.forecast.unpaidGr)
        val once = loan.divided(history.dropLast(1) + rata(12, 130000))
        val entry = loan.overpay(1000000, LocalDate.of(2026, 12, 5), once, today, 99437).entry.copy(id = 60)
        val (with, divided) = loan.divideAgain(null, entry, once + entry)!!
        val after = once.map { old -> divided.find { it.id == old.id } ?: old }
        val undone = with.divideAgain(entry, null, after)!!
        assertEquals(loan to once[11], undone.first to undone.second.single { it.id == 12L })
    }

    /** Raty dodane przy liczbie rat [old], a potem plan z [new]. */
    private fun recounted(old: Int, new: Int, amount: Long = 124500, history: (Int) -> Expense = { rata(it, amount, old) }): Pair<Loan, List<Expense>> =
        plan(amount, new).copy(added = 12) to plan(amount, old).copy(added = 12).divided((1..12).map(history))

    private fun Loan.correct(entries: List<Expense>): List<Expense> =
        due(dateOf(added), entries, corrected = true).divided.associateBy { it.id }.let { new -> entries.map { new[it.id] ?: it } }

    private val overpayment = Expense(60, 1, LocalDate.of(2026, 6, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 500000, OVERPAYMENT)))

    @Test
    fun `poprawiona liczba rat obowiązuje od pierwszej raty, razem z odsetkami`() {
        listOf(72 to 60, 60 to 72).forEach { (wrong, right) ->
            val (loan, before) = recounted(wrong, right)
            assertEquals("wygląda na pomyłkę", true to true, loan.canRecount(before) to loan.looksMiscounted(before))
            assertEquals("bez odpowiedzi nic się nie zmienia", emptyList<Expense>(), loan.due(loan.dateOf(12), before).divided)
            val expected = loan.divided((1..12).map { rata(it, 124500, right) })
            assertEquals("z $wrong na $right", expected, loan.correct(before))
            assertEquals("potem nie ma już czego poprawiać", false to false, loan.canRecount(expected) to loan.looksMiscounted(expected))
            assertEquals(right - 12 to 0L, loan.forecast(expected)!!.run { installments to unpaidGr })
        }
    }

    @Test
    fun `poprawiona liczba rat bez kwoty kredytu zmienia sam opis`() {
        val loan = plan(124500, 60).copy(added = 3, credit = null)
        assertEquals((1..3).map { rata(it, 124500, 60) }, loan.correct((1..3).map { rata(it, 124500, 48) }))
    }

    @Test
    fun `liczba poprawiona wcześniej obejmuje też raty sprzed poprawki, choć doszły już następne`() {
        val history = plan(124500, 72).copy(added = 12).divided((1..12).map { rata(it, 124500, if (it <= 10) 72 else 60) })
        val loan = plan(124500, 60).copy(added = 12)
        assertTrue(loan.looksMiscounted(history))
        assertEquals(loan.divided((1..12).map { rata(it, 124500, 60) }), loan.correct(history))
    }

    @Test
    fun `pomyłkę w liczbie rat da się cofnąć także po nadpłacie`() {
        val loan = plan(124500, 60).copy(added = 12)
        val right = loan.divided(((1..12).map { rata(it, 124500, 60) } + overpayment).sortedWith(entryOrder))
        val wrong = loan.copy(count = 72)
        val spoiled = wrong.correct(right)
        assertTrue(spoiled != right)
        assertEquals(right, loan.correct(spoiled))
    }

    @Test
    fun `zmiana przez bank albo nadpłata nie wygląda na pomyłkę`() {
        val (loan, before) = recounted(60, 72)
        assertEquals("inna kwota", false, loan.copy(amountGr = 110000).looksMiscounted(before))
        assertEquals("zmieniona ostatnia rata", false, recounted(60, 72) { rata(it, if (it == 12) 110000 else 124500) }.let { it.first.copy(amountGr = 110000).looksMiscounted(it.second) })
        assertEquals("brakuje raty", false, loan.looksMiscounted(before - before[7]))
        assertEquals("nadpłata", false, plan(124500, 49).copy(added = 12).looksMiscounted(before + overpayment))
    }

    @Test
    fun `nie pyta o pomyłkę, gdy taka liczba rat nie mogła obowiązywać`() {
        val (loan, before) = recounted(60, 72)
        assertEquals("tyle rat nie spłaciłoby kredytu", false, recounted(60, 40).let { it.first.canRecount(it.second) })
        assertEquals("oprocentowanie wpisane ręcznie", false, loan.copy(credit = loan.credit!!.copy(rateNano = 7000000)).canRecount(before))
        val payOff = Expense(61, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 5004650, PAYOFF)))
        assertEquals("spłacony w całości", false, loan.canRecount(before + payOff))
    }

    @Test
    fun `poprawka po dawnej zmianie przez bank dotyczy tylko ostatniej liczby`() {
        val history = (1..12).map { if (it <= 6) rata(it, 124500, 60) else rata(it, 110000, 72) }
        val loan = plan(110000, 74).copy(added = 12)
        assertEquals((1..12).map { if (it <= 6) "$it z 60" else "$it z 74" }, loan.correct(plan(110000, 72).copy(added = 12).divided(history)).map { it.items[0].description })
    }
}
