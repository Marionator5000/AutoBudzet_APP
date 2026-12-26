package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth

/**
 * Raty za auto, najwyżej jedne na auto. [day] jest osobno, bo rata z 31. w krótszym miesiącu wpada ostatniego dnia, a potem wraca do swojego.
 * [added] to liczba rat dodanych już do historii; usunięcie wpisu jej nie zmniejsza, więc usunięta rata nie wraca.
 * Z podanym [credit] każda rata dzieli się na kredyt i odsetki.
 */
data class Loan(val carId: Long, val amountGr: Long, val firstMonth: YearMonth, val day: Int, val count: Int, val added: Int = 0, val credit: Credit? = null) {
    val lastDate: LocalDate get() = dateOf(count)
    val nextDate: LocalDate? get() = if (added < count) dateOf(added + 1) else null
    val leftGr: Long get() = amountGr * (count - added)

    fun dateOf(number: Int): LocalDate = firstMonth.plusMonths(number - 1L).let { it.atDay(minOf(day, it.lengthOfMonth())) }
}

/** Raty do dodania i nowy stan licznika [Loan.added]; [divided] to raty z historii po podziale na kredyt i odsetki albo po poprawieniu liczby rat. */
data class DueInstallments(val entries: List<Expense>, val added: Int, val divided: List<Expense> = emptyList())

/**
 * Raty, których dzień nadszedł. Pomija tylko te, które na pewno już są: z tą samą datą i kwotą. Przy zakładaniu ([creating]) wystarczy
 * ta sama data albo ten sam miesiąc i kwota, bo zaległe raty mogły być wpisane ręcznie, a formularz mówi wtedy, ile ich pominie.
 * Z [after] podział zmienia się tylko w ratach późniejszych niż ten dzień. O ratach z [reviewed] zdecydował już właściciel, a późniejsze liczą się jak zwykle.
 * [corrected] znaczy, że liczba rat była pomylona: raty z historii dostają obecną razem z nowym podziałem.
 * Podziału rat o numerach wpisów z [keep] nie zmienia, chyba że wymaga tego kwota z banku; odsetki w racie [typed] zostają także wtedy.
 * Po spłacie całego kredytu następne raty nie dochodzą, ale wrócą, gdyby nadpłata okazała się pomyłką.
 */
fun Loan.due(today: LocalDate, entries: List<Entry>, creating: Boolean = false, divide: Divide = Divide.NONE, after: LocalDate? = null, reviewed: Reviewed? = null, corrected: Boolean = false, keep: Set<Long> = emptySet(), typed: Long? = null): DueInstallments {
    val numbers = (added + 1..count).takeWhile { dateOf(it) <= today }
    val recounted = if (corrected) recounted(entries).associateBy { it.id } else emptyMap()
    val expenses = entries.filterIsInstance<Expense>().map { recounted[it.id] ?: it }
    val present = if (creating && reviewed == null) present(expenses, today).keys else emptySet()
    val paid = reviewed?.paid.orEmpty()
    val missing = numbers.filter { n -> n !in present && n !in reviewed?.known.orEmpty() && (n !in paid || paid[n] != null) && (creating || expenses.none { it.date == dateOf(n) && it.installmentGr == amountGr && !it.isEarly }) }
    val new = missing.associateWith { Expense(0, carId, dateOf(it), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, paid[it] ?: amountGr, "$it z $count"))) }
    val settled = settle(expenses, new, if (corrected) Divide.ALL else divide, after, today, creating, reviewed, keep, typed)
    val last = settled.firstSkipped?.let { it - 1 } ?: numbers.lastOrNull() ?: added
    val stored = entries.associateBy { it.id }
    return DueInstallments(settled.new, maxOf(last, added), (recounted + settled.divided.associateBy { it.id }).values.filter { it != stored[it.id] })
}

private val NUMBER = Regex("""\d+ z \d+""")

/** „Rata 13 z 60” dla raty dodanej automatycznie. */
fun ExpenseItem.installment(): String? = if (categoryId == BuiltInCategories.INSTALLMENT && description != null && NUMBER.matches(description)) "Rata $description" else null

/** To samo dla całego wpisu, także podzielonego na kredyt i odsetki, oraz „Nadpłata kredytu” i „Spłata kredytu”. */
fun Expense.installment(): String? = when {
    !items.all { it.isInstallment } -> null
    isPayOff -> "Spłata kredytu"
    isEarly -> "Nadpłata kredytu"
    else -> items.firstNotNullOfOrNull { it.installment() }
}

/** Raty tego planu z obecną liczbą rat w opisie, po numerach wpisów. W historii zostaje ta, która wtedy obowiązywała, bo od niej zależą odsetki. */
fun Loan.withCurrentCount(entries: List<Entry>): Map<Long, Expense> =
    matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).values.associate { it.id to it.withCount(count) }

/** [amountGr] to tylko ta część wpisu, która należy do zakupu auta. */
data class Payment(val entry: Expense, val title: String, val amountGr: Long)

/** [payments] to wpłaty poza ratami, od najnowszych. */
data class Purchase(val paidGr: Long, val payments: List<Payment>, val installments: Int, val installmentsGr: Long)

fun purchase(entries: List<Entry>, categories: List<Category>): Purchase {
    val byId = categories.associateBy { it.id }
    val expenses = entries.filterIsInstance<Expense>().sortedWith(entryOrder.reversed())
    val items = expenses.flatMap { it.items }.filter { mainId(it.categoryId, categories) == BuiltInCategories.PURCHASE }
    val installments = items.filter { it.isInstallment }
    val payments = expenses.mapNotNull { entry ->
        val part = entry.copy(items = entry.items.filter { mainId(it.categoryId, categories) == BuiltInCategories.PURCHASE && !it.isInstallment })
        if (part.items.isEmpty()) null else Payment(entry, History.title(part, byId), part.amountGr)
    }
    return Purchase(items.sumOf { it.amountGr }, payments, expenses.count { entry -> entry.items.any { it.isInstallment } }, installments.sumOf { it.amountGr })
}
