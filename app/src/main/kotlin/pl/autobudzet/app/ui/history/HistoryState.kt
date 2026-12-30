package pl.autobudzet.app.ui.history

import java.time.LocalDate
import java.time.YearMonth
import pl.autobudzet.core.BackupNotice
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.History
import pl.autobudzet.core.HistoryMonth
import pl.autobudzet.core.HistoryRow
import pl.autobudzet.core.HistoryYear
import pl.autobudzet.core.Loan

/** Bieżący miesiąc jest zawsze na górze, nawet pusty; [earlier] to pozostałe miesiące z wpisami. */
data class HistoryState(
    val current: HistoryMonth,
    val earlier: List<HistoryMonth>,
    val notice: BackupNotice = BackupNotice.NONE,
    /** Ile wpisów ma propozycję dokładniejszej kategorii. */
    val toReview: Int = 0,
    val years: List<HistoryYear> = emptyList(),
    /** Czyja to historia. */
    val carId: Long? = null,
) {
    val isEmpty get() = current.rows.isEmpty() && earlier.isEmpty()
    val currentYear get() = years.find { it.year == current.month.year }

    /** Wszystko, przez co przechodzi linia: wpisy, a między nimi karty miesięcy i zakończonych lat. */
    val nodes: List<HistoryNode> = buildList {
        addAll(current.rows.map(HistoryNode::Row))
        var year = current.month.year
        earlier.forEach { month ->
            if (month.month.year != year) {
                year = month.month.year
                years.find { it.year == year }?.let { add(HistoryNode.Year(it)) }
            }
            add(HistoryNode.Month(month))
            addAll(month.rows.map(HistoryNode::Row))
        }
    }
}

sealed interface HistoryNode {
    val key: String

    data class Row(val row: HistoryRow) : HistoryNode {
        override val key get() = "wpis ${row.entry.id}"
    }

    data class Month(val month: HistoryMonth) : HistoryNode {
        override val key get() = "miesiąc ${month.month}"
    }

    data class Year(val year: HistoryYear) : HistoryNode {
        override val key get() = "rok ${year.year}"
    }
}

fun historyState(entries: List<Entry>, categories: List<Category>, today: LocalDate, loan: Loan? = null): HistoryState {
    val months = History.build(entries, categories, loan)
    val now = YearMonth.from(today)
    val (current, earlier) = months.partition { it.month == now }
    return HistoryState(current.firstOrNull() ?: HistoryMonth(now, 0, emptyList()), earlier, years = History.years(entries, categories))
}
