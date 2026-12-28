package pl.autobudzet.core

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

/** Daty, godziny i słowa na wydrukach: paragonach i biletach. */
internal object PrintedText {
    // Kreska, kropka albo odstęp, ale taki sam w całej dacie: w „21.12.2026 09.05” to drugie jest godziną
    private val DATES = listOf(
        Regex("""(?<!\d)(20\d\d)([-./ ])(\d\d)\2(\d\d)(?!\d)""") to listOf(1, 3, 4),
        Regex("""(?<!\d)(\d\d)([-./ ])(\d\d)\2(20\d\d)(?!\d)""") to listOf(4, 3, 1),
        // Jedna z dwóch kresek była zbyt blada
        Regex("""(?<!\d)(\d\d)([- ])(\d\d)(?!\2)[- ](20\d\d)(?!\d)""") to listOf(4, 3, 1),
    )
    private val SHORT_DATE = Regex("""(?<![\d\-./])(\d\d)[-./](\d\d)[-./](\d\d)(?![\d\-./])""")
    private val TIME = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")
    private val MARKS = Regex("\\p{M}")
    private val OTHERS = Regex("[^a-z0-9]+")

    /** Data z wiersza; [fits] odrzuca te, które na takim wydruku być nie mogą. */
    fun date(row: String, fits: (LocalDate) -> Boolean): LocalDate? {
        val full = DATES.firstNotNullOfOrNull { (pattern, order) -> pattern.find(row)?.let { it to order } }
        return if (full != null) of(full.first, full.second, fits) else SHORT_DATE.find(row)?.let { short(it, fits) }
    }

    /** Wszystkie daty z wiersza razem z miejscem, w którym stoją. */
    fun dates(row: String, fits: (LocalDate) -> Boolean): List<Pair<Int, LocalDate>> =
        (DATES.flatMap { (pattern, order) -> pattern.findAll(row).map { it.range.first to of(it, order, fits) } } + SHORT_DATE.findAll(row).map { it.range.first to short(it, fits) })
            .mapNotNull { (at, date) -> date?.let { at to it } }.sortedBy { it.first }

    private fun of(match: MatchResult, order: List<Int>, fits: (LocalDate) -> Boolean): LocalDate? = order.map { match.groupValues[it].toInt() }.let { (year, month, day) -> of(year, month, day, fits) }

    /** „21-12-26” i „26-12-21”: pasuje tylko ten zapis, który daje dzień z ostatniego roku. */
    private fun short(match: MatchResult, fits: (LocalDate) -> Boolean): LocalDate? {
        val (a, b, c) = match.destructured.toList().map { it.toInt() }
        return listOfNotNull(of(2000 + c, b, a, fits), of(2000 + a, b, c, fits)).distinct().singleOrNull()
    }

    fun of(year: Int, month: Int, day: Int, fits: (LocalDate) -> Boolean): LocalDate? = try {
        LocalDate.of(year, month, day).takeIf(fits)
    } catch (_: DateTimeException) {
        null
    }

    fun times(row: String): List<LocalTime> = TIME.findAll(row).map { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.toList()

    /** Małe litery bez polskich znaków, a zamiast reszty pojedyncze odstępy. */
    fun plain(text: String): String = Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(MARKS, "").replace(OTHERS, " ").trim()
}
