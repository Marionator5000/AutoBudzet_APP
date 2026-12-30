package pl.autobudzet.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Dzień z wypowiedzi: „wczoraj”, „w sobotę”, „26 grudnia”. Wydatki wpisuje się po fakcie, więc to zawsze dzień, który już był. */
object SpokenDay {
    /** Null, gdy o dniu nie było mowy albo był to dzisiejszy. */
    fun read(text: String, today: LocalDate): LocalDate? {
        val plain = plainWord(text)
        val day = when {
            BEFORE_YESTERDAY.containsMatchIn(plain) -> today.minusDays(2)
            YESTERDAY.containsMatchIn(plain) -> today.minusDays(1)
            else -> date(plain, today) ?: WEEKDAYS.entries.find { it.key.containsMatchIn(plain) }?.let { today.with(TemporalAdjusters.previous(it.value)) }
        }
        return day?.takeIf { it != today }
    }

    private fun date(plain: String, today: LocalDate): LocalDate? {
        val (day, month, year) = DATE.find(plain)?.destructured ?: return null
        val known = year.toIntOrNull()
        return listOf(known ?: today.year, known ?: (today.year - 1)).firstNotNullOfOrNull { y ->
            val first = LocalDate.of(y, MONTHS.indexOf(month) + 1, 1)
            day.toInt().takeIf { it in 1..first.lengthOfMonth() }?.let(first::withDayOfMonth)?.takeIf { it <= today }
        }
    }

    private val YESTERDAY = Regex("""\bwczoraj""")
    private val BEFORE_YESTERDAY = Regex("""\bprzedwczoraj""")
    private val MONTHS = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "wrzesnia", "pazdziernika", "listopada", "grudnia")
    private val DATE = Regex("""\b(\d{1,2})\s+(${MONTHS.joinToString("|")})(?:\s+(20\d\d))?\b""")
    private val WEEKDAYS = mapOf(
        Regex("""\bw poniedzialek\b""") to DayOfWeek.MONDAY, Regex("""\bwe wtorek\b""") to DayOfWeek.TUESDAY, Regex("""\bw srode\b""") to DayOfWeek.WEDNESDAY, Regex("""\bw czwartek\b""") to DayOfWeek.THURSDAY,
        Regex("""\bw piatek\b""") to DayOfWeek.FRIDAY, Regex("""\bw sobote\b""") to DayOfWeek.SATURDAY, Regex("""\bw niedziele\b""") to DayOfWeek.SUNDAY,
    )
}
