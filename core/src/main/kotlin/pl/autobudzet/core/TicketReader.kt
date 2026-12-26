package pl.autobudzet.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * Opłata za parking z biletu, paragonu albo potwierdzenia. Puste jest to, czego nie widać. [start] i [end] to postój,
 * a na samym paragonie [start] to chwila zapłaty. [entry]: bilet wjazdowy, na którym kwoty jeszcze nie ma.
 */
data class ParkingTicket(
    val amountGr: Long?, val date: LocalDate? = null, val start: LocalTime? = null, val endDate: LocalDate? = null, val end: LocalTime? = null, val place: String? = null, val entry: Boolean = false,
) {
    /** „Postój 14:20–16:20” do opisu wydatku; null, gdy nie wiadomo, do kiedy. */
    val description: String? get() = when {
        end == null -> null
        endDate != null && date != null && endDate != date -> "Postój do ${Dates.short(endDate)}, ${Dates.time(end)}"
        start == null -> "Postój do ${Dates.time(end)}"
        else -> "Postój ${Dates.time(start)}–${Dates.time(end)}"
    }
}

/**
 * Czyta wydruki z parkomatów, kas i szlabanów. Każde miasto drukuje je inaczej, więc szuka słów, które mówią, czym jest liczba obok.
 * Kwoty, co do której są wątpliwości, nie podaje. [places] to miejsca wpisane już wcześniej.
 */
class TicketReader(private val today: LocalDate, private val places: List<String> = emptyList()) {
    private val frames = ArrayDeque<ParkingTicket>()

    /** Kolejna klatka z aparatu. Podaje tylko to, co powtórzyło się w kilku ostatnich, bo pojedyncza bywa przekłamana. */
    fun add(lines: List<ScannedLine>): ParkingTicket? {
        frames += read(lines) ?: return null
        if (frames.size > REMEMBERED) frames.removeFirst()
        val amount = agreed { it.amountGr }
        // Kwota mogła być jeszcze poza kadrem, więc na jej brak trzeba popatrzeć dłużej
        if (amount == null && (frames.any { it.amountGr != null } || frames.size < if (frames.all { it.entry }) ENTRY_FRAMES else REMEMBERED)) return null
        val start = agreed { ticket -> ticket.date?.let { it to ticket.start } }
        val end = agreed { ticket -> ticket.end?.let { ticket.endDate to it } }
        return ParkingTicket(amount, start?.first, start?.second, end?.first, end?.second, agreed { it.place }, entry = amount == null && frames.all { it.entry })
    }

    /** To, co widać w co najmniej dwóch klatkach i dwa razy częściej niż cokolwiek innego. */
    private fun <T : Any> agreed(value: (ParkingTicket) -> T?): T? {
        val counts = frames.mapNotNull(value).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val best = counts.firstOrNull()?.takeIf { it.value >= 2 } ?: return null
        return best.key.takeIf { best.value >= 2 * (counts.getOrNull(1)?.value ?: 0) }
    }

    fun read(lines: List<ScannedLine>): ParkingTicket? {
        val rows = rows(lines)
        val flat = rows.map { flat(it).replace(DOTTED, "$1$2:$3") }
        val amount = amount(flat)
        val times = moments(flat)
        val ticket = ParkingTicket(amount, times.date, times.start, times.endDate, times.end, place(rows, flat))
        if (amount != null) return ticket
        if (flat.none(PARKING::containsMatchIn) || times.date == null && times.end == null) return null
        return ticket.copy(entry = flat.any(ENTRY::containsMatchIn) && flat.none { row -> money(row).isNotEmpty() || LABELS.any { it.containsMatchIn(row) } })
    }

    // --- kwota

    /** Kwota przy najmocniejszym ze słów; null, gdy przy nim stoją dwie różne. */
    private fun amount(rows: List<String>): Long? {
        val change = rows.filter { CHANGE.containsMatchIn(it) }.flatMap(::amounts).any { it > 0 }
        LABELS.forEach { label ->
            val found = rows.indices.flatMap { i ->
                val row = rows[i]
                val at = label.find(row)
                // „Zapłacono 20,00, reszta 8,00”: to gotówka włożona do automatu
                if (at == null || NOT_PAID.containsMatchIn(row) || change && GIVEN.containsMatchIn(row)) return@flatMap emptyList()
                val after = amounts(row.substring(at.range.last + 1))
                after.ifEmpty { amounts(row) }.ifEmpty { rows.getOrNull(i + 1)?.takeIf(::isOnlyAmount)?.let(::amounts).orEmpty() }
            }.filter { it in PAID }.distinct()
            if (found.isNotEmpty()) return found.singleOrNull()
        }
        if (change) return null
        // Bez żadnego słowa: jedyna kwota ze znakiem waluty na wydruku z parkingu
        if (rows.none(PARKING::containsMatchIn)) return null
        return rows.filterNot(NOT_PAID::containsMatchIn).flatMap(::money).filter { it in PAID }.distinct().singleOrNull()
    }

    private fun amounts(row: String): List<Long> = money(row).ifEmpty { AMOUNT.findAll(row).map(::gr).toList() }

    /** Kwoty ze znakiem waluty, także bez groszy. */
    private fun money(row: String): List<Long> = (BEFORE_CURRENCY.findAll(row) + AFTER_CURRENCY.findAll(row)).map(::gr).toList()

    private fun gr(match: MatchResult): Long = match.groupValues[1].toLong() * 100 + match.groupValues[2].ifEmpty { "0" }.toLong()

    private fun isOnlyAmount(row: String) = row.replace(CURRENCY, "").none { it.isLetter() } && PrintedText.times(row).isEmpty()

    // --- postój

    private class Moments(val date: LocalDate?, val start: LocalTime?, val endDate: LocalDate?, val end: LocalTime?)

    private enum class Mark { ENTRY, START, END }

    private class Moment(val mark: Mark?, val date: LocalDate?, val time: LocalTime?)

    /** Każda godzina i data dostaje znaczenie ze słowa przed nią, także z poprzedniego wiersza. */
    private fun moments(rows: List<String>): Moments {
        val found = mutableListOf<Moment>()
        var waiting = emptyList<Mark>()
        rows.filterNot(NOT_STAY::containsMatchIn).forEach { row ->
            val range = RANGE.find(row)
            if (range != null) {
                found += Moment(Mark.START, date(row), time(range.groupValues[1], range.groupValues[2]))
                found += Moment(Mark.END, null, time(range.groupValues[3], range.groupValues[4]))
                waiting = emptyList()
                return@forEach
            }
            val marks = MARKS.flatMap { (pattern, mark) -> pattern.findAll(row).map { it.range.first to mark } }.sortedBy { it.first }
            val times = TIMES.findAll(row).map { it.range.first to time(it.groupValues[1], it.groupValues[2]) }.toList()
            val date = date(row)
            if (times.isEmpty()) {
                if (date != null) found += Moment((marks.map { it.second }.ifEmpty { waiting }).lastOrNull(), date, null)
                // Podpisy bywają w jednym wierszu, a godziny pod nimi
                if (marks.isNotEmpty()) waiting = marks.map { it.second } else if (date == null) waiting = emptyList()
                return@forEach
            }
            times.forEachIndexed { i, (at, time) ->
                val own = marks.lastOrNull { it.first < at && times.none { other -> other.first in it.first..<at } }?.second
                val mark = own ?: if (marks.isNotEmpty()) null else if (waiting.size == times.size) waiting[i] else waiting.lastOrNull()?.takeIf { times.size == 1 }
                found += Moment(mark, date, time)
            }
            waiting = emptyList()
        }
        return stay(found)
    }

    private fun stay(found: List<Moment>): Moments {
        val ends = found.filter { it.mark == Mark.END }
        val end = ends.firstOrNull { it.time != null }
        val others = found.filter { it.mark != Mark.END }
        val starts = others.filter { it.time != null }
        val start = starts.firstOrNull { it.mark == Mark.ENTRY } ?: starts.firstOrNull { it.mark == Mark.START } ?: starts.distinctBy { it.time }.singleOrNull()
        val endDate = end?.date ?: ends.firstNotNullOfOrNull { it.date }
        val date = (start?.date ?: others.firstNotNullOfOrNull { it.date?.takeIf { date -> date <= today } } ?: endDate)?.takeIf { it <= today }
        val from = start?.time?.takeIf { date != null }
        val to = end?.time?.takeIf { it != from || endDate != null && endDate != date }
        // Bilet ważny do 1:00 kupiony wieczorem kończy się następnego dnia
        val until = if (to == null) null else endDate ?: date?.let { if (from != null && to < from) it.plusDays(1) else it }
        return if (until != null && date != null && until < date) Moments(date, from, null, null) else Moments(date, from, until, to)
    }

    private fun date(row: String): LocalDate? = PrintedText.date(row, ::isNear) ?: NAMED_DATE.find(row)?.let { match ->
        val (day, month, year) = match.destructured
        val inYear = if (year.isEmpty()) today.year else year.toInt() % 100 + 2000
        try {
            LocalDate.of(inYear, MONTHS.indexOf(month) + 1, day.toInt()).takeIf(::isNear)
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun isNear(date: LocalDate) = date >= today.minusYears(1) && date <= today.plusYears(1)

    private fun time(hour: String, minute: String) = LocalTime.of(hour.toInt(), minute.toInt())

    // --- miejsce

    /** Miejsce znane z wcześniejszych wpisów, nazwa parkingu albo ulica. Na paragonie ulica to często siedziba firmy, więc jej nie bierze. */
    private fun place(rows: List<String>, flat: List<String>): String? {
        val text = " " + rows.joinToString(" ", transform = PrintedText::plain) + " "
        places.filter { PrintedText.plain(it).length >= 3 && " ${PrintedText.plain(it)} " in text }.maxByOrNull { it.length }?.let { return it }
        val receipt = flat.any { "nip" in it || "fiskaln" in it }
        val named = rows.indices.firstOrNull { i ->
            val kind = NAMED.find(flat[i])?.groupValues?.get(1) ?: return@firstOrNull false
            // „Parking podziemny” mówi, jaki to parking, a nie który
            rows[i].none(Char::isDigit) && PrintedText.plain(rows[i]).split(' ').any { it.length > 2 && it != kind && !it.startsWith("park") && it !in GENERIC }
        }
        val street = if (receipt) null else rows.indices.firstNotNullOfOrNull { i -> STREET.find(flat[i])?.let { rows[i].substring(it.range).trim(' ', ',', '.', '-') } }
        return (street ?: named?.let { rows[it].trim() })?.takeIf { it.length <= MAX_PLACE }?.let(::readable)
    }

    /** „UL. PRZYKŁADOWA 12” jako „ul. Przykładowa 12”. */
    private fun readable(text: String): String = text.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { word ->
        when {
            flat(word).trimEnd('.') in STREETS -> word.lowercase().trimEnd('.') + "."
            flat(word) in SMALL -> word.lowercase()
            word.length > 2 && word.none { it.isLowerCase() } -> word.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> word
        }
    }

    private companion object {
        val POLISH = "ąćęłńóśźż".zip("acelnoszz").toMap()
        const val REMEMBERED = 8
        const val ENTRY_FRAMES = 4
        const val MAX_PLACE = 40

        /** Od 10 groszy do 2000 zł. */
        val PAID = 10L..200_000L

        const val CURRENCIES = "zl|zt|z1|pln"
        val CURRENCY = Regex("""\b($CURRENCIES)\b""")
        const val WHOLE_CENTS = """(\d{1,4})(?: ?[,.] ?(\d{2}))?"""

        /** „12,00 zł” i „12 zł”, a potem „PLN 12,00”. */
        val BEFORE_CURRENCY = Regex("""(?<![\d,.:\-/])$WHOLE_CENTS ?(?:$CURRENCIES)(?![a-z0-9])""")
        val AFTER_CURRENCY = Regex("""(?<![a-z])(?:$CURRENCIES):? ?$WHOLE_CENTS(?![\d%:\-/]|[.,]\d| ?%)""")

        /** Sama liczba z groszami; nie data, godzina ani procent. */
        val AMOUNT = Regex("""(?<![\d,.:\-/])(\d{1,4}) ?[,.] ?(\d{2})(?![\d%:\-/]|[.,]\d| ?%)""")

        /** Od słów, przy których kwota jest na pewno ta do zapłaty. */
        val LABELS = listOf(
            Regex("""\b(suma|do zaplaty|naleznosc|total)\b"""), Regex("""\b(op[lt1i]at[ay]|op[lt1i]acono|zap[lt1i]acono|kwota|zap[lt1i]ata|razem)\b"""), Regex("""\b(sprzedaz\w*|cena|koszt|wartosc)\b"""),
        )
        val NOT_PAID = Regex("""\b(ptu|vat|podat\w*|netto|reszta|stawk\w*|taryf\w*|cennik\w*|dodatkow\w*|kara|kar[ey]|kaucj\w*|saldo|limit|za (?:1|pierwsz\w*|kazd\w*|kolejn\w*|rozpocz\w*|godzin\w*))\b|/ ?(?:h|godz|dob)""")
        val CHANGE = Regex("""\breszta\b""")
        val GIVEN = Regex("""\b(zap[lt1i]acono|wplacono|gotowk\w*)\b""")
        val PARKING = Regex("""park|postoj|parkomat|\bspp|wjazd|szlaban""")
        val ENTRY = Regex("""wjazd|pobran""")

        /** Godziny działania i numery, a nie ten postój. */
        val NOT_STAY = Regex("""\b(czynn\w*|obowiazuj\w*|pobieran\w*|pn|pon|sob|nd|robocz\w*|infolini\w*|tel|regulamin\w*|otwart\w*)\b|czas (?:postoju|parkowania):? ?\d""")
        const val HOUR = """([01]?\d|2[0-3])"""
        val RANGE = Regex("""(?<![\d:.])$HOUR[:.]([0-5]\d)(?::[0-5]\d)? ?[-–—] ?$HOUR[:.]([0-5]\d)(?![\d.])""")

        val TIMES = Regex("""(?<![\d:.,])$HOUR:([0-5]\d)(?!\d)""")

        /** „Do 16.20”: z kropką tylko tam, gdzie słowo mówi, że to godzina, a nie kwota. */
        val DOTTED = Regex("""\b((?:do|od|godz\.?|godzin[ay]):? ?)$HOUR\.([0-5]\d)(?!\d|\.\d| ?(?:$CURRENCIES)\b)""")
        val MARKS = listOf(
            Regex("""wjazd|wjechan|pobran""") to Mark.ENTRY,
            Regex("""poczat|\bod\b|start|rozpocz|zakup|wydruk|wydan|wystaw""") to Mark.START,
            Regex("""wazn\w* (?:bilet\w* )?do\b|waznosc|koniec|zakoncz|\bdo\b(?! zaplaty)|\bstop\b|wyjazd|wyjechan|valid|expir|uplywa""") to Mark.END,
        )
        val MONTHS = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paz", "lis", "gru")
        val NAMED_DATE = Regex("""(?<!\d)(\d{1,2})[ .\-](${MONTHS.joinToString("|")})[a-z]*\.?[ .\-]?(20\d\d|\d\d(?![\d:]))?""")

        val SMALL = setOf("przy", "na", "w", "we", "pod", "nad", "i", "do")
        val STREETS = setOf("ul", "al", "pl", "os")
        val STREET = Regex("""\b(?:ul|al|pl|os)\b\.? ?[a-z][a-z .\-]*[a-z](?: ?\d+[a-z]?(?:/\d+)?)?""")
        val NAMED = Regex("""^\W*(parking|galeria|centrum|lotnisko|dworzec|garaz|szpital|hotel|stadion)\b""")
        val GENERIC = setOf("podziemny", "naziemny", "platny", "strzezony", "niestrzezony", "publiczny", "miejski", "bilet", "wjazdowy", "strefa", "handlowe", "handlowa", "miejsce", "nr", "numer")

        /** Małe litery bez polskich znaków; ta sama długość co na wydruku, więc miejsca w tekście się zgadzają. */
        fun flat(text: String): String = text.lowercase(Locale.ROOT).map { POLISH[it] ?: it }.joinToString("")
    }
}
