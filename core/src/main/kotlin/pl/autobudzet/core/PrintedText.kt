package pl.autobudzet.core

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

/** Daty, godziny i słowa na wydrukach: paragonach i biletach. */
internal object PrintedText {
    private val DATES = listOf(
        Regex("""(?<!\d)(20\d\d)[-./ ](\d\d)[-./ ](\d\d)(?!\d)""") to listOf(1, 2, 3),
        Regex("""(?<!\d)(\d\d)[-./ ](\d\d)[-./ ](20\d\d)(?!\d)""") to listOf(3, 2, 1),
    )
    private val SHORT_DATE = Regex("""(?<![\d\-./])(\d\d)[-./](\d\d)[-./](\d\d)(?![\d\-./])""")
    private val TIME = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")
    private val MARKS = Regex("\\p{M}")
    private val OTHERS = Regex("[^a-z0-9]+")

    /** Data z wiersza; [fits] odrzuca te, które na takim wydruku być nie mogą. */
    fun date(row: String, fits: (LocalDate) -> Boolean): LocalDate? {
        fun of(year: Int, month: Int, day: Int): LocalDate? = try {
            LocalDate.of(year, month, day).takeIf(fits)
        } catch (_: DateTimeException) {
            null
        }
        val full = DATES.firstNotNullOfOrNull { (pattern, order) -> pattern.find(row)?.let { match -> order.map { match.groupValues[it].toInt() } } }
        if (full != null) return of(full[0], full[1], full[2])
        // „21-12-26” i „26-12-21”: pasuje tylko ten zapis, który daje dzień z ostatniego roku
        val (a, b, c) = SHORT_DATE.find(row)?.destructured?.toList()?.map { it.toInt() } ?: return null
        return listOfNotNull(of(2000 + c, b, a), of(2000 + a, b, c)).distinct().singleOrNull()
    }

    fun times(row: String): List<LocalTime> = TIME.findAll(row).map { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.toList()

    /** Małe litery bez polskich znaków, a zamiast reszty pojedyncze odstępy. */
    fun plain(text: String): String = Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(MARKS, "").replace(OTHERS, " ").trim()
}
