package pl.autobudzet.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Dzień z wypowiedzi: „wczoraj”, „w sobotę”, „26 grudnia”. Wydatki wpisuje się po fakcie, więc to zawsze dzień, który już był. Tak jak przy liczbach
 * liczy się ostatni, więc pomyłkę poprawia się, mówiąc jeszcze raz.
 */
object SpokenDay {
    /** Null, gdy o dniu nie było mowy albo był to dzisiejszy. */
    fun read(text: String, today: LocalDate): LocalDate? {
        val plain = plainWord(text)
        return DAY.findAll(plain).mapNotNull { day(it, plain.take(it.range.first).split(' ').filter(String::isNotEmpty), today) }.lastOrNull()?.takeIf { it != today }
    }

    /** [before] to słowa, które stoją wcześniej. */
    private fun day(found: MatchResult, before: List<String>, today: LocalDate): LocalDate? {
        val (word, weekday, day, month, year) = found.destructured
        val last = before.lastOrNull().orEmpty()
        return when {
            // „W niedzielę, a nie w sobotę”
            last == "nie" && before.getOrNull(before.size - 2) == "a" -> null
            word == "przedwczoraj" -> today.minusDays(2)
            word == "wczoraj" -> today.minusDays(1)
            // „Wczoraj zatankowałem, dzisiaj mam 8450” to nadal wczoraj
            word.isNotEmpty() -> today.takeIf { SpokenKinds.isCorrection(last) }
            weekday.isNotEmpty() -> today.with(TemporalAdjusters.previous(WEEKDAYS.getValue(weekday)))
            // „Ważny do 30 listopada” i „na ulicy 3 Maja”
            before.lastOrNull { it != "dnia" } in NOT_DAY -> null
            else -> date(day.toInt(), MONTHS.indexOf(month) + 1, year.toIntOrNull(), today)
        }
    }

    private fun date(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
        val date = listOf(year ?: today.year, year ?: (today.year - 1)).firstNotNullOfOrNull { y ->
            val first = LocalDate.of(y, month, 1)
            day.takeIf { it in 1..first.lengthOfMonth() }?.let(first::withDayOfMonth)?.takeIf { it <= today }
        }
        // „Orlen 11 listopada”: dawne święto bez roku to raczej ulica
        return date?.takeIf { year != null || (day to month) !in STREETS || it >= today.minusDays(30) }
    }

    /** Dni tygodnia tak, jak stoją po „w”, bez polskich znaków. */
    internal val WEEKDAYS = mapOf(
        "poniedzialek" to DayOfWeek.MONDAY, "wtorek" to DayOfWeek.TUESDAY, "srode" to DayOfWeek.WEDNESDAY, "czwartek" to DayOfWeek.THURSDAY, "piatek" to DayOfWeek.FRIDAY,
        "sobote" to DayOfWeek.SATURDAY, "niedziele" to DayOfWeek.SUNDAY,
    )
    private val MONTHS = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "wrzesnia", "pazdziernika", "listopada", "grudnia")
    private val DAY = Regex("""\b(?:(przedwczoraj|wczoraj|dzisiaj|dzis\b)|we?\s+(${WEEKDAYS.keys.joinToString("|")})\b|(\d{1,2})\s+(${MONTHS.joinToString("|")})(?:\s+(20\d\d))?\b)""")
    private val NOT_DAY = setOf("od", "do", "na", "ul", "ul.", "ulica", "ulicy", "ulice", "pl", "pl.", "plac", "placu", "al", "al.", "aleja", "alei", "aleje", "rondo", "rondzie", "osiedle", "osiedlu", "przy")
    private val STREETS = setOf(1 to 5, 3 to 5, 11 to 11, 29 to 11)
}
