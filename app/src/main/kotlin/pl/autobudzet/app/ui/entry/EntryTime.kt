package pl.autobudzet.app.ui.entry

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Godzina w formularzu to GG:MM albo pusty tekst, gdy jej nie znamy. */
object EntryTime {
    fun suggested(now: LocalDateTime): String = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString()

    /** Godzina podpowiedziana na dziś nie pasuje do innego dnia, więc wtedy znika; wpisana przez użytkownika zostaje. */
    fun after(date: LocalDate, today: LocalDate, time: String, suggested: String): String = when {
        date == today && time.isEmpty() -> suggested
        date != today && time == suggested -> ""
        else -> time
    }
}
