package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Zapis dat po polsku, niezależny od języka telefonu. */
object Dates {
    private val months = listOf(
        "Styczeń", "Luty", "Marzec", "Kwiecień", "Maj", "Czerwiec",
        "Lipiec", "Sierpień", "Wrzesień", "Październik", "Listopad", "Grudzień",
    )
    private val locative = listOf(
        "styczniu", "lutym", "marcu", "kwietniu", "maju", "czerwcu", "lipcu", "sierpniu", "wrześniu", "październiku", "listopadzie", "grudniu",
    )
    private val genitive = listOf(
        "stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia",
    )
    private val short = DateTimeFormatter.ofPattern("dd.MM")
    private val full = DateTimeFormatter.ofPattern("d.MM.yyyy")
    private val time = DateTimeFormatter.ofPattern("H:mm")

    fun month(month: YearMonth): String = "${months[month.monthValue - 1]} ${month.year}"

    /** „w listopadzie”, „we wrześniu”. */
    fun monthIn(month: YearMonth): String = (if (month.monthValue == 9) "we " else "w ") + locative[month.monthValue - 1]

    /** „sty”, „paź”: trzy litery pod słupkiem wykresu. */
    fun monthShort(month: YearMonth): String = months[month.monthValue - 1].take(3).lowercase()

    /** „21 gru” */
    fun day(date: LocalDate): String = "${date.dayOfMonth} ${monthShort(YearMonth.from(date))}"

    /** „21 grudnia 2026” */
    fun long(date: LocalDate): String = "${date.dayOfMonth} ${genitive[date.monthValue - 1]} ${date.year}"

    /** „21 grudnia” */
    fun dayMonth(date: LocalDate): String = "${date.dayOfMonth} ${genitive[date.monthValue - 1]}"

    fun short(date: LocalDate): String = date.format(short)

    /** „7:40” */
    fun time(time: LocalTime): String = time.format(this.time)

    fun full(date: LocalDate): String = date.format(full)

    /** „dziś, 7:40”, „wczoraj, 18:05” albo pełna data z godziną. */
    fun moment(moment: LocalDateTime, today: LocalDate): String {
        val day = when (moment.toLocalDate()) {
            today -> "dziś"
            today.minusDays(1) -> "wczoraj"
            else -> full(moment.toLocalDate())
        }
        return "$day, ${moment.format(time)}"
    }
}
