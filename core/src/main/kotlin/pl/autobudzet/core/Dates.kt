package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Zapis dat po polsku, niezależny od języka telefonu. */
object Dates {
    private val months = listOf(
        "Styczeń", "Luty", "Marzec", "Kwiecień", "Maj", "Czerwiec",
        "Lipiec", "Sierpień", "Wrzesień", "Październik", "Listopad", "Grudzień",
    )
    private val short = DateTimeFormatter.ofPattern("dd.MM")
    private val full = DateTimeFormatter.ofPattern("d.MM.yyyy")

    fun month(month: YearMonth): String = "${months[month.monthValue - 1]} ${month.year}"

    fun short(date: LocalDate): String = date.format(short)

    fun full(date: LocalDate): String = date.format(full)
}
