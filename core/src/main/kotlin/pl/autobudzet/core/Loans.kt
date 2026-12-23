package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth

/**
 * Raty za auto, najwyżej jedne na auto. [day] jest osobno, bo rata z 31. w krótszym miesiącu wpada ostatniego dnia, a potem wraca do swojego.
 * [added] to liczba rat dodanych już do historii; usunięcie wpisu jej nie zmniejsza, więc usunięta rata nie wraca.
 */
data class Loan(val carId: Long, val amountGr: Long, val firstMonth: YearMonth, val day: Int, val count: Int, val added: Int = 0) {
    val lastDate: LocalDate get() = dateOf(count)
    val nextDate: LocalDate? get() = if (added < count) dateOf(added + 1) else null
    val leftGr: Long get() = amountGr * (count - added)

    fun dateOf(number: Int): LocalDate = firstMonth.plusMonths(number - 1L).let { it.atDay(minOf(day, it.lengthOfMonth())) }
}

/** Raty do dodania i nowy stan licznika [Loan.added]. */
data class DueInstallments(val entries: List<Expense>, val added: Int)

/**
 * Raty, których dzień nadszedł. Pomija tylko te, które na pewno już są: z tą samą datą i kwotą. Przy zakładaniu ([creating]) wystarczy
 * ta sama data albo ten sam miesiąc i kwota, bo zaległe raty mogły być wpisane ręcznie, a formularz mówi wtedy, ile ich pominie.
 */
fun Loan.due(today: LocalDate, entries: List<Entry>, creating: Boolean = false): DueInstallments {
    val numbers = (added + 1..count).takeWhile { dateOf(it) <= today }
    val known = entries.filterIsInstance<Expense>().mapNotNull { entry ->
        val installments = entry.items.filter { it.categoryId == BuiltInCategories.INSTALLMENT }
        if (installments.isEmpty()) null else entry.date to installments.sumOf { it.amountGr }
    }
    val missing = numbers.filter { number ->
        val date = dateOf(number)
        known.none { (day, amount) ->
            if (creating) day == date || YearMonth.from(day) == YearMonth.from(date) && amount == amountGr else day == date && amount == amountGr
        }
    }
    return DueInstallments(missing.map { Expense(0, carId, dateOf(it), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, amountGr, "$it z $count"))) }, numbers.lastOrNull() ?: added)
}

private val NUMBER = Regex("""\d+ z \d+""")

/** „Rata 13 z 60” dla raty dodanej automatycznie. */
fun ExpenseItem.installment(): String? = if (categoryId == BuiltInCategories.INSTALLMENT && description != null && NUMBER.matches(description)) "Rata $description" else null

/** [amountGr] to tylko ta część wpisu, która należy do zakupu auta. */
data class Payment(val entry: Expense, val title: String, val amountGr: Long)

/** [payments] to wpłaty poza ratami, od najnowszych. */
data class Purchase(val paidGr: Long, val payments: List<Payment>, val installments: Int, val installmentsGr: Long)

fun purchase(entries: List<Entry>, categories: List<Category>): Purchase {
    val byId = categories.associateBy { it.id }
    val expenses = entries.filterIsInstance<Expense>().sortedWith(entryOrder.reversed())
    val items = expenses.flatMap { it.items }.filter { mainId(it.categoryId, categories) == BuiltInCategories.PURCHASE }
    val installments = items.filter { it.categoryId == BuiltInCategories.INSTALLMENT }
    val payments = expenses.mapNotNull { entry ->
        val part = entry.copy(items = entry.items.filter { mainId(it.categoryId, categories) == BuiltInCategories.PURCHASE && it.categoryId != BuiltInCategories.INSTALLMENT })
        if (part.items.isEmpty()) null else Payment(entry, History.title(part, byId), part.amountGr)
    }
    return Purchase(items.sumOf { it.amountGr }, payments, installments.size, installments.sumOf { it.amountGr })
}
