package pl.autobudzet.app.ui.history

import pl.autobudzet.core.BackupNotice
import pl.autobudzet.core.HistoryMonth
import java.time.LocalDate
import java.time.YearMonth

/** Bieżący miesiąc jest zawsze na górze, nawet pusty; [earlier] to pozostałe miesiące z wpisami. */
data class HistoryState(
    val current: HistoryMonth,
    val earlier: List<HistoryMonth>,
    val notice: BackupNotice = BackupNotice.NONE,
    /** Ile wpisów ma propozycję dokładniejszej kategorii. */
    val toReview: Int = 0,
) {
    val isEmpty get() = current.rows.isEmpty() && earlier.isEmpty()
}

fun historyState(months: List<HistoryMonth>, today: LocalDate): HistoryState {
    val now = YearMonth.from(today)
    val (current, earlier) = months.partition { it.month == now }
    return HistoryState(current.firstOrNull() ?: HistoryMonth(now, 0, emptyList()), earlier)
}
