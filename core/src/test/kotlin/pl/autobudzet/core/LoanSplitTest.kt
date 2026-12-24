package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kwoty w asercjach pochodzą z osobnego modelu kredytu, a nie z tego kodu. */
class LoanSplitTest {
    private val from = LocalDate.of(2026, 1, 10)
    private val later = LocalDate.of(2031, 1, 1)
    private val plain = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60)
    private val loan = plain.copy(credit = Credit(6000000, from, rateNano(6000000, 124500, 60)!!))
    private val whole = numbered(loan.due(later, emptyList()).entries)
    private val twelve = whole.take(12)

    private fun numbered(entries: List<Expense>) = entries.mapIndexed { i, entry -> entry.copy(id = i + 1L) }
    private fun Expense.parts() = items.map { it.categoryId to it.amountGr }
    private fun split(credit: Long, interest: Long) = listOf(BuiltInCategories.INSTALLMENT to credit, BuiltInCategories.INTEREST to interest)
    private fun rata(id: Long, date: LocalDate, gr: Long = 124500, description: String? = null) =
        Expense(id, 1, date, null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, description)))

    private fun overpayment(gr: Long, date: LocalDate = LocalDate.of(2026, 12, 20)) = rata(99, date, gr, "nadpłata")
    private fun Loan.left(entries: List<Entry>) = repaid(entries)!!.leftGr

    @Test
    fun `raty dzielą się na kredyt i odsetki, a razem spłacają dokładnie cały kredyt`() {
        assertEquals("8,98% rocznie", 898, loan.yearlyBasisPoints(emptyList()))
        assertEquals(60, whole.size)
        assertEquals(split(87037, 37463), whole[12].parts())
        assertEquals("13 z 60", whole[12].items[0].description)
        assertEquals(setOf(124500L), whole.map { it.amountGr }.toSet())
        assertEquals(Repaid(6000000, 1470000, 0), loan.repaid(whole))
        assertEquals("po dwunastu", Repaid(995350, 498650, 5004650), loan.repaid(twelve))
        assertTrue("odsetki maleją", whole.map { it.items[1].amountGr }.zipWithNext().all { (a, b) -> b < a })
        assertEquals(Forecast(48, 1470000 - 498650, 0), loan.copy(added = 12).forecast(twelve))
    }

    @Test
    fun `ogromna liczba wpisana w opis raty niczego nie psuje`() {
        val typed = rata(1, from, description = "999999999999 z 5")
        assertEquals(null, typed.label)
        assertEquals(6000000 - 124500, loan.left(listOf(typed)))
        assertEquals(60, loan.due(later, listOf(typed), creating = true, divide = Divide.ALL).let { it.entries.size + it.divided.size })
    }

    @Test
    fun `bez kwoty kredytu rata zostaje jedną pozycją`() {
        val due = plain.due(from, emptyList(), divide = Divide.ALL)
        assertEquals(listOf(listOf(BuiltInCategories.INSTALLMENT to 124500L)) to emptyList<Expense>(), due.entries.map { it.parts() } to due.divided)
        assertEquals(null to null, plain.repaid(whole) to plain.forecast(whole))
    }

    @Test
    fun `za małe raty nie spłacą kredytu, a równe są bez odsetek`() {
        assertEquals(null, rateNano(6000000, 99999, 60))
        assertEquals(0L, rateNano(6000000, 100000, 60))
        val free = plain.copy(amountGr = 100000, credit = Credit(6000000, from, 0))
        assertEquals("zero jest zapisane, więc widać, że to rata po podziale", listOf(split(100000, 0)), free.due(from, emptyList()).entries.map { it.parts() })
        assertEquals(Repaid(6000000, 0, 0), free.repaid(free.due(later, emptyList()).entries))
    }

    @Test
    fun `nadpłata zmniejsza następne odsetki, a po spłacie całości raty się kończą`() {
        fun due(gr: Long) = loan.copy(added = 12).due(LocalDate.of(2027, 2, 10), twelve + overpayment(gr))
        assertEquals("odsetki od 40 046,50 zł", split(94523, 29977), due(1000000).entries.first().parts())
        assertEquals("ostatnia rata jest mniejsza, a następnej nie ma", listOf(split(4650, 35)) to 13, due(5000000).run { entries.map { it.parts() } to added })
        assertEquals("nadpłata większa niż dług", emptyList<Expense>() to 12, due(9000000).run { entries to added })
        assertEquals("nadpłata okazała się pomyłką, więc raty wracają", 14, loan.copy(added = 12).due(LocalDate.of(2027, 2, 10), twelve + overpayment(900000)).added)
        assertEquals("nadpłata tej samej wysokości co rata", 5004650L - 124500, loan.left(twelve + overpayment(124500)))
        assertEquals("ta sama rata i nadpłata jednego dnia", 5004650L - 87037 - 50000, loan.left(twelve + whole[12] + overpayment(50000, whole[12].date)))
    }

    @Test
    fun `podział poprawiony według banku zmienia następne raty`() {
        val fixed = twelve.map { it.copy(items = listOf(it.items[0].copy(amountGr = 90000), it.items[1].copy(amountGr = 34500))) }
        assertEquals(6000000L - 12 * 90000, loan.left(fixed))
        assertEquals("odsetki od tego, co zostało", split(87671, 36829), loan.copy(added = 12).due(LocalDate.of(2027, 1, 10), fixed).entries.single().parts())
        val free = twelve.dropLast(1) + twelve.last().copy(items = listOf(twelve.last().items[0].copy(amountGr = 124500), ExpenseItem(BuiltInCategories.INTEREST, 0)))
        assertEquals("odsetki poprawione na zero", loan.left(twelve.dropLast(1)) - 124500, loan.left(free))
        assertEquals("nie jest to rata bez podziału", emptyList<Expense>(), loan.copy(added = 12).due(from, free, divide = Divide.UNDIVIDED).divided)
    }

    @Test
    fun `dawne raty po podziale mają te same kwoty, daty, przebiegi i godziny`() {
        val old = numbered(plain.due(LocalDate.of(2026, 12, 10), emptyList()).entries).mapIndexed { i, entry -> entry.copy(odometerKm = 80000 + i, time = LocalTime.NOON, place = "Bank") }
        val fee = old[2].copy(items = listOf(old[2].items[0].copy(description = null), ExpenseItem(2004, 5000)))
        val history = old.take(2) + fee + old.drop(3) + overpayment(300000, LocalDate.of(2026, 4, 20))
        val plan = loan.copy(added = 12)
        val divided = plan.due(today, history, divide = Divide.UNDIVIDED).divided.sortedBy { it.id }
        assertEquals("nadpłata zostaje cała", (1L..12L).toList(), divided.map { it.id })
        assertEquals(history.dropLast(1).map { it.copy(items = emptyList()) to it.amountGr }, divided.map { it.copy(items = emptyList()) to it.amountGr })
        assertEquals(listOf(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST, 2004L), divided[2].items.map { it.categoryId })
        assertEquals("tak samo, jakby dzieliły się od początku", twelve.take(4).map { it.items[1].amountGr }, divided.take(4).map { it.items[1].amountGr })
        val after = divided + history.last()
        assertEquals("drugi raz nie ma czego dzielić", emptyList<Expense>(), plan.due(today, after, divide = Divide.UNDIVIDED).divided)
        assertEquals("bez zgody nic się nie zmienia", emptyList<Expense>(), plan.due(today, history).divided)
    }

    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun `raty wpisane ręcznie - wcześniej, z inną kwotą i tuż przed planem`() {
        val byHand = listOf(rata(1, LocalDate.of(2026, 1, 8), 130000)) + (2..12).map { rata(it.toLong(), LocalDate.of(2026, it, 10)) }
        val plan = loan.copy(added = 12, credit = loan.credit!!.copy(from = plain.copy(added = 12).creditStart(byHand, today, creating = false)))
        assertEquals("dzień pierwszej wpłaty, a nie planu", LocalDate.of(2026, 1, 8), plan.credit!!.from)
        val divided = plan.due(today, byHand, divide = Divide.UNDIVIDED).divided.sortedBy { it.id }
        assertEquals(12 to split(85086, 44914), divided.size to divided[0].parts())
        assertEquals(4998679L, plan.left(divided))
    }

    @Test
    fun `przy zakładaniu rat wpisanych już ręcznie dzieli je i dodaje tylko brakujące`() {
        val byHand = listOf(rata(1, LocalDate.of(2026, 1, 8)), rata(2, LocalDate.of(2026, 2, 10)), rata(3, LocalDate.of(2026, 3, 2), 50000))
        val new = plain.copy(credit = Credit(6000000, plain.creditStart(byHand, today, creating = true), loan.credit!!.rateNano!!))
        val due = new.due(LocalDate.of(2026, 3, 20), byHand, creating = true, divide = Divide.UNDIVIDED)
        assertEquals("50 000 z marca to nadpłata", listOf(1L, 2L), due.divided.map { it.id })
        assertEquals(listOf("3 z 60") to 3, due.entries.map { it.items[0].description } to due.added)
        assertEquals("odsetki trzeciej raty już po nadpłacie", 6000000L - twelve.take(2).sumOf { it.items[0].amountGr } - 50000 - due.entries[0].items[0].amountGr, new.left(due.divided + byHand[2] + due.entries))
    }

    private val unsplit = numbered(plain.due(today, emptyList()).entries)

    @Test
    fun `raty założone od nowa z inną datą albo liczbą nie powtarzają tych, które już są`() {
        fun again(first: YearMonth, count: Int, history: List<Expense> = unsplit) = Loan(1, 124500, first, 10, count).due(today, history, creating = true)
        assertEquals("pozostałe 55 od czerwca", 0 to 7, again(YearMonth.of(2026, 6), 55).run { entries.size to added })
        assertEquals("pierwsza jednak w lutym", 0 to 11, again(YearMonth.of(2026, 2), 60).run { entries.size to added })
        val fromFebruary = Loan(1, 124500, YearMonth.of(2026, 2), 10, 60).due(today, emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = i + 1L) }
        assertEquals("pierwsza jednak w styczniu", listOf(from) to 12, again(YearMonth.of(2026, 1), 60, fromFebruary).run { entries.map { it.date } to added })
        assertEquals("także po podziale", 0, again(YearMonth.of(2026, 6), 55, twelve).entries.size)
    }

    @Test
    fun `nadpłata w dniu raty, której jeszcze nie dodano, zostaje nadpłatą`() {
        val day = LocalDate.of(2027, 1, 10)
        val due = loan.copy(added = 12).due(day, unsplit + overpayment(500000, day), divide = Divide.UNDIVIDED)
        assertEquals((1L..12L).toList() to listOf(split(87037, 37463)), due.divided.map { it.id }.sorted() to due.entries.map { it.parts() })
    }

    @Test
    fun `drugi kredyt na to samo auto nie rusza rat pierwszego`() {
        val first = numbered(Loan(1, 90000, YearMonth.of(2025, 1), 5, 12).due(today, emptyList()).entries)
        val plan = Loan(1, 100000, YearMonth.of(2026, 3), 10, 24, added = 10)
        val second = Loan(1, 100000, YearMonth.of(2026, 3), 10, 24).due(today, emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = 100L + i) }
        val credit = Credit(2000000, plan.creditStart(first + second, today, creating = false), rateNano(2000000, 100000, 24)!!)
        assertEquals(LocalDate.of(2026, 3, 10), credit.from)
        val divided = plan.copy(credit = credit).due(today, first + second, divide = Divide.ALL).divided
        assertEquals((100L..109L).toList(), divided.map { it.id }.sorted())
        assertEquals("raty pierwszego kredytu nie spłacają drugiego", 2000000L, plan.copy(credit = credit).left(first))
        assertEquals("umowa drugiego", 100000L to 24, plan.contract(first + second))
    }

    @Test
    fun `oprocentowanie wynika z umowy, także gdy raty potem zmieniono albo jedną poprawiono`() {
        val changed = plain.copy(amountGr = 130500, count = 57, added = 15)
        val history = twelve + (13..15).map { rata(it.toLong(), LocalDate.of(2027, it - 12, 10), 130500, "$it z 57") }
        assertEquals(124500L to 60, changed.contract(history))
        val edited = twelve.map { if (it.id == 1L) it.copy(items = listOf(it.items[0].copy(amountGr = 130000))) else it }
        assertEquals(124500L to 60, plain.copy(added = 12).contract(edited))
        assertEquals("bez numerów trzeba zapytać", null, plain.copy(added = 12).contract((1..12).map { rata(it.toLong(), LocalDate.of(2026, it, 10)) }))
    }

    @Test
    fun `prognoza po zmianie raty nie zgaduje nowego oprocentowania`() {
        val now = loan.copy(added = 12)
        assertEquals("wyższa rata, więc krócej", Forecast(46, 916553, 0), now.copy(amountGr = 130500).forecast(twelve))
        assertEquals("za niska rata", 1408759L, now.copy(amountGr = 100000).forecast(twelve)!!.unpaidGr)
        val overpaid = twelve + overpayment(2000000)
        assertEquals("po nadpłacie i drobnej zmianie odsetki są od tego, co zostało", split(102508, 22492), now.copy(amountGr = 125000).due(LocalDate.of(2027, 1, 10), overpaid).entries.single().parts())
        assertEquals(27, now.copy(amountGr = 125000).forecast(overpaid)!!.installments)
        assertEquals("plan skrócony po nadpłacie spłaca kredyt", 0L, now.copy(count = 39).forecast(overpaid)!!.unpaidGr)
        val bank = now.copy(amountGr = 130500, credit = loan.credit!!.copy(rateNano = 9583333))
        assertEquals("oprocentowanie z banku", split(82539, 47961) to 1150, bank.due(LocalDate.of(2027, 1, 10), twelve).entries.single().parts() to bank.yearlyBasisPoints(twelve))
    }

    @Test
    fun `podzielona rata ma w historii numer, a w zakupie liczy się raz i w całości`() {
        val entry = whole[12]
        val names = BuiltInCategories.all.associateBy { it.id }
        assertEquals("Rata 13 z 60", History.title(entry, names))
        assertEquals("Rata i odsetki", History.title(entry.copy(items = entry.items.map { it.copy(description = null) }), names))
        val bought = purchase(whole.take(2) + expense(9, "01-03", 2500000, category = BuiltInCategories.OWN_PAYMENT), BuiltInCategories.all)
        assertEquals(Triple(2, 249000L, 1), Triple(bought.installments, bought.installmentsGr, bought.payments.size))
        assertEquals("ta sama rata nie dochodzi drugi raz", 0 to 13, loan.copy(added = 12).due(LocalDate.of(2027, 1, 10), listOf(entry)).run { entries.size to added })
        val stats = Statistics.build(whole.take(12), BuiltInCategories.all, Period.year(2026), today, withPurchase = true)
        assertEquals(12 * 124500L, stats.totalGr)
        assertEquals(mapOf("Rata" to 995350L, "Odsetki" to 498650L), stats.groups.single().parts.associate { it.name to it.amountGr })
        val car = Car(1, "Auto", FuelType.BENZYNA, 0)
        val rows = CsvFormat.read(CsvFormat.write(twelve, BuiltInCategories.all, listOf(car)), listOf(car), car, today).rows
        assertEquals("plik CSV niczego nie dubluje", 0 to 12, planImport(rows, twelve, BuiltInCategories.all).run { add.size to skipped.size })
    }

    @Test
    fun `terminy rat przesunięte po czasie nie zmieniają tego, co już spłacono`() {
        val moved = plain.copy(firstMonth = YearMonth.of(2026, 3), day = 15, added = 2)
        assertEquals(from, moved.creditStart(whole.take(2), LocalDate.of(2026, 3, 1), creating = false))
        assertEquals("bez historii dzień z planu", LocalDate.of(2026, 3, 15), moved.copy(added = 0).creditStart(emptyList(), from, creating = false))
        for (months in 1L..2L) {
            val plan = plain.copy(firstMonth = YearMonth.of(2026, 1).plusMonths(months), added = 12)
            assertEquals("w nowym pierwszym miesiącu jest już dalsza rata", from, plan.creditStart(twelve, today, creating = false))
            assertEquals((1L..12L).toList(), plan.copy(credit = loan.credit).due(today, unsplit, divide = Divide.UNDIVIDED).divided.map { it.id }.sorted())
        }
        val earlier = rata(1, LocalDate.of(2026, 1, 2), 700000)
        assertEquals("wpłata sprzed kredytu", 6000000L, loan.left(listOf(earlier)))
    }

    @Test
    fun `kredyt podany dopiero po założeniu rat od nowa dzieli wszystkie raty nowego planu`() {
        fun plan(first: YearMonth, count: Int, added: Int) = Loan(1, 124500, first, 10, count, added)
        fun divided(plan: Loan, history: List<Expense>) = plan.copy(credit = Credit(5500000, plan.creditStart(history, today, creating = false), 7000000))
            .let { it.credit!!.from to it.due(today, history, divide = Divide.UNDIVIDED).divided.map { e -> e.id }.sorted() }
        assertEquals("od czerwca", LocalDate.of(2026, 6, 10) to (6L..12L).toList(), divided(plan(YearMonth.of(2026, 6), 55, 7), unsplit))
        assertEquals("od lutego", LocalDate.of(2026, 2, 10) to (2L..12L).toList(), divided(plan(YearMonth.of(2026, 2), 60, 11), unsplit))
        assertEquals("numery są ze starego planu, więc trzeba zapytać", null, plan(YearMonth.of(2026, 6), 55, 7).contract(unsplit))
        val next = unsplit + rata(13, LocalDate.of(2027, 1, 10), description = "8 z 55")
        assertEquals("po dodaniu następnej", LocalDate.of(2026, 6, 10) to (6L..13L).toList(), divided(plan(YearMonth.of(2026, 6), 55, 8), next))
        val moved = unsplit + rata(13, LocalDate.of(2027, 3, 10), description = "13 z 60")
        assertEquals("przesunięcie o dwa miesiące i następna rata", from to (1L..13L).toList(), divided(plan(YearMonth.of(2026, 3), 60, 13), moved))
    }

    /** Losuje, co mogło się dziać z ratami, i porównuje z rachunkiem prowadzonym obok, który wie, co jest ratą, a co nadpłatą. */
    @Test
    fun `losowe historie - podział zgadza się z rachunkiem prowadzonym obok, a kwoty się nie zmieniają`() {
        for (seed in 1..3000) {
            val random = kotlin.random.Random(seed)
            val amount = random.nextLong(40_000, 300_000)
            val count = random.nextInt(12, 97)
            val credit = (amount * count * random.nextDouble(0.75, 0.99)).toLong()
            val rate = rateNano(credit, amount, count)!!
            val plan = Loan(1, amount, YearMonth.of(2024, random.nextInt(1, 13)), random.nextInt(1, 32), count)
            val until = plan.dateOf(random.nextInt(2, count))
            var history = numbered(plan.due(until, emptyList()).entries)
            val added = history.size
            // Część rat wpisana ręcznie, w dniu raty albo dzień wcześniej w tym samym miesiącu
            val byHand = random.nextInt(4) == 0
            if (byHand) history = history.map { entry ->
                val date = if (entry.date.dayOfMonth > 1 && random.nextBoolean()) entry.date.minusDays(1) else entry.date
                entry.copy(date = date, items = listOf(entry.items[0].copy(description = null)))
            }
            // Jedna rata usunięta, ale nie pierwsza ani ostatnia, żeby początek kredytu był ten sam
            if (added > 3 && random.nextInt(3) == 0) history = history.filterIndexed { i, _ -> i != 1 }
            val installments = history.map { it.id }.toSet()
            val overpayments = List(random.nextInt(3)) { i -> rata(1000L + i, plan.dateOf(random.nextInt(1, added + 1)).plusDays(3), random.nextLong(1_000, amount / 2 - 1), "nadpłata") }
            history = history + overpayments
            val moved = !byHand && random.nextInt(3) == 0
            val now = plan.copy(added = added, firstMonth = if (moved) plan.firstMonth.plusMonths(random.nextLong(1, 4)) else plan.firstMonth)
            val start = now.creditStart(history, until, creating = false)
            assertEquals("początek, seed $seed", history.first { it.id in installments }.date, start)
            val loan = now.copy(credit = Credit(credit, start, rate))
            val divided = loan.due(until, history, divide = Divide.UNDIVIDED).divided
            val after = history.map { old -> divided.find { it.id == old.id } ?: old }
            assertEquals("kwoty i daty, seed $seed", history.map { Triple(it.id, it.date, it.amountGr) }, after.map { Triple(it.id, it.date, it.amountGr) })

            var left = credit
            var interest = 0L
            for (entry in history.sortedWith(entryOrder)) {
                val part = if (entry.id in installments && left > 0) Math.round(left * (rate / 1e9)).coerceAtMost(entry.amountGr) else 0
                interest += part
                left = maxOf(0, left - (entry.amountGr - part))
            }
            val paidMonths = history.filter { it.id in installments }.map { YearMonth.from(it.date) }.toSet()
            val again = Loan(1, amount, plan.firstMonth.plusMonths(random.nextLong(0, 6)), plan.day, count).due(until, history, creating = true).entries.map { YearMonth.from(it.date) }
            assertEquals("raty założone od nowa nie dublują miesiąca, seed $seed", emptySet<YearMonth>(), again.toSet() intersect paidMonths)
            assertEquals("rachunek obok, seed $seed", Repaid(credit - left, interest, left), loan.repaid(after))
        }
    }
}
