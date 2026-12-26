package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs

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

    companion object {
        private val DESCRIPTION = Regex("""Postój (?:do )?\d.*""")

        /** Czy opis pochodzi z biletu, a nie od kogoś, kto wpisał „Postój na lotnisku”. */
        fun isDescription(text: String): Boolean = DESCRIPTION.matches(text)
    }
}

/**
 * Czyta wydruki z parkomatów, kas i szlabanów. Każde miasto drukuje je inaczej, więc szuka słów, które mówią, czym jest liczba obok.
 * Kwoty, co do której są wątpliwości, nie podaje. [places] to miejsca wpisane już wcześniej.
 */
class TicketReader(private val today: LocalDate, private val places: List<String> = emptyList()) {
    private val frames = ArrayDeque<ParkingTicket>()

    private var last: ParkingTicket? = null

    /** Kolejna klatka z aparatu. Podaje tylko to, co powtórzyło się w kilku ostatnich, bo pojedyncza bywa przekłamana. */
    fun add(lines: List<ScannedLine>): ParkingTicket? {
        frames += read(lines) ?: return null
        if (frames.size > REMEMBERED) frames.removeFirst()
        val amount = frames.agreed { it.amountGr }
        // Kwota mogła być jeszcze poza kadrem, więc na jej brak trzeba popatrzeć dłużej, a raz odczytana nie znika
        if (amount == null && (last?.amountGr != null || frames.any { it.amountGr != null } || frames.size < if (frames.all { it.entry }) ENTRY_FRAMES else REMEMBERED)) return null
        // Po zmianie biletu klatki z poprzednim już się nie liczą
        val same = frames.filter { it.amountGr == null || it.amountGr == amount }
        val date = same.agreed { it.date }
        val end = same.agreed { it.end }
        return ParkingTicket(
            amount, date, if (date == null) null else same.agreed { it.start }, if (end == null) null else same.agreed { it.endDate }, end, same.agreed { it.place }, entry = amount == null && same.all { it.entry },
        ).also { last = it }
    }

    /** To, co widać w co najmniej dwóch klatkach i dwa razy częściej niż cokolwiek innego. */
    private fun <T : Any> List<ParkingTicket>.agreed(value: (ParkingTicket) -> T?): T? {
        val counts = mapNotNull(value).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val best = counts.firstOrNull()?.takeIf { it.value >= 2 } ?: return null
        return best.key.takeIf { best.value >= 2 * (counts.getOrNull(1)?.value ?: 0) }
    }

    fun read(lines: List<ScannedLine>): ParkingTicket? {
        val rows = rows(lines)
        val flat = rows.map { flat(it).replace(DOTTED, "$1$2:$3").replace(DOTTED_AFTER_DATE, "$1$2:$3") }
        val amount = amount(flat)
        val times = moments(flat)
        val ticket = ParkingTicket(amount, times.date, times.start, times.endDate, times.end, place(rows, flat))
        if (amount != null) return ticket
        if (flat.none(PARKING::containsMatchIn) || times.date == null && times.end == null) return null
        // Kwota za zgubienie biletu nie znaczy, że za ten już zapłacono
        return ticket.copy(entry = flat.any(ENTRY::containsMatchIn) && flat.indices.none { i -> !NOT_PAID.containsMatchIn(flat[i]) && !isPenalty(flat, i) && (money(flat[i]).isNotEmpty() || LABELS.any { it.containsMatchIn(flat[i]) }) })
    }

    // --- kwota

    /** Kwota przy najmocniejszym ze słów; null, gdy przy nim stoją dwie różne. */
    private fun amount(rows: List<String>): Long? {
        val change = rows.indices.any { i -> CHANGE.containsMatchIn(rows[i]) && amounts(rows[i]).ifEmpty { nextAmount(rows, i) }.any { it > 0 } }
        // Na bilecie wjazdowym stoi najwyżej cennik albo kara, chyba że napisano, że to już zapłacone
        val labels = if (rows.any(ENTRY_TICKET::containsMatchIn)) listOf(LABELS[0], PAID_ALREADY) else LABELS
        labels.forEach { label ->
            val found = rows.indices.flatMap { i ->
                val row = rows[i]
                val at = label.find(row)
                // „Zapłacono 20,00, reszta 8,00”: to gotówka włożona do automatu
                if (at == null || NOT_PAID.containsMatchIn(row) || isPenalty(rows, i) || change && GIVEN.containsMatchIn(row)) return@flatMap emptyList()
                val after = amounts(row.substring(at.range.last + 1))
                after.ifEmpty { amounts(row) }.ifEmpty { nextAmount(rows, i) }
            }.distinct()
            // „Do zapłaty 0,00”: postój okazał się darmowy, choćby wyżej była pełna cena
            if (0L in found) return null
            found.filter { it in PAID }.let { if (it.isNotEmpty()) return it.singleOrNull() }
        }
        if (change) return null
        // Bez żadnego słowa: jedyna kwota ze znakiem waluty na wydruku z parkingu
        if (rows.none(PARKING::containsMatchIn) || rows.any(ENTRY::containsMatchIn)) return null
        return rows.filterNot(NOT_PAID::containsMatchIn).flatMap(::money).filter { it in PAID }.distinct().singleOrNull()
    }

    private fun amounts(row: String): List<Long> = money(row).ifEmpty { AMOUNT.findAll(row).map(::gr).toList() }

    /** „W przypadku zgubienia biletu”, a w następnym wierszu „opłata wynosi 100 zł”. */
    private fun isPenalty(rows: List<String>, at: Int) = at > 0 && PENALTY.containsMatchIn(rows[at - 1]) && amounts(rows[at - 1]).isEmpty()

    private fun nextAmount(rows: List<String>, at: Int) = rows.getOrNull(at + 1)?.takeIf(::isOnlyAmount)?.let(::amounts).orEmpty()

    /** Kwoty ze znakiem waluty, także bez groszy; „450 zł” to jednak częściej zgubiony przecinek niż tak drogi parking. */
    private fun money(row: String): List<Long> =
        (BEFORE_CURRENCY.findAll(row) + AFTER_CURRENCY.findAll(row)).filter { it.groupValues[2].isNotEmpty() || it.groupValues[1].toInt() < WITHOUT_CENTS }.map(::gr).toList()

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
        rows.forEachIndexed { at, row ->
            val dates = dates(row)
            // „1:45” pod „Czas postoju” to nie godzina
            val length = row.none(Char::isLetter) && dates.isEmpty() && at > 0 && LENGTH.containsMatchIn(rows[at - 1])
            if (length || NOT_STAY.containsMatchIn(row) || dates.isEmpty() && HOURS.containsMatchIn(row)) return@forEachIndexed
            val range = RANGE.find(row)
            if (range != null) {
                found += Moment(Mark.START, dates.firstOrNull()?.second, time(range.groupValues[1], range.groupValues[2]))
                found += Moment(Mark.END, dates.getOrNull(1)?.second, time(range.groupValues[3], range.groupValues[4]))
                waiting = emptyList()
                return@forEachIndexed
            }
            val marks = MARKS.flatMap { (pattern, mark) -> pattern.findAll(row).map { it.range.first to mark } }.sortedBy { it.first }
            val times = TIMES.findAll(row).map { it.range.first to time(it.groupValues[1], it.groupValues[2]) }.toList()
            // Liczby pod podpisami z poprzedniego wiersza albo za słowem w tym samym
            fun mark(at: Int, all: List<Int>): Mark? {
                val own = marks.lastOrNull { it.first < at && all.none { other -> other in it.first..<at } }?.second
                return own ?: if (marks.isNotEmpty()) null else if (waiting.size == all.size) waiting[all.indexOf(at)] else waiting.lastOrNull()?.takeIf { all.size == 1 }
            }
            if (times.isEmpty()) {
                dates.forEach { (at, date) -> found += Moment(mark(at, dates.map { it.first }), date, null) }
                // Podpisy bywają w jednym wierszu, a godziny pod nimi
                if (marks.isNotEmpty()) waiting = marks.map { it.second } else if (dates.isEmpty()) waiting = emptyList()
                return@forEachIndexed
            }
            times.forEachIndexed { i, (at, time) ->
                val date = if (dates.size == times.size) dates[i] else dates.minByOrNull { abs(it.first - at) }
                found += Moment(mark(at, times.map { it.first }), date?.second, time)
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

    private fun dates(row: String): List<Pair<Int, LocalDate>> = PrintedText.dates(row, ::isNear).ifEmpty { NAMED_DATE.findAll(row).mapNotNull { named(row, it) }.toList() }.ifEmpty {
        DAY_MONTH.findAll(row).mapNotNull { match -> thisYear(match.groupValues[2].toInt(), match.groupValues[1].toInt())?.let { match.range.first to it } }.toList()
    }

    /** „21 grudnia 2026”. Bez pełnego roku tylko wtedy, gdy obok nie ma innych słów, bo „3 Maja 5” to ulica. */
    private fun named(row: String, match: MatchResult): Pair<Int, LocalDate>? {
        val (day, name, year) = match.destructured
        val month = MONTHS.indexOf(name) + 1
        if (year.length < 4 && WORD.findAll(row.removeRange(match.range)).any { it.value !in DATE_WORDS }) return null
        val date = if (year.isEmpty()) thisYear(month, day.toInt()) else PrintedText.of(year.toInt() % 100 + 2000, month, day.toInt(), ::isNear)
        return date?.let { match.range.first to it }
    }

    /** Dzień bez roku: ten najbliższy dzisiejszemu. */
    private fun thisYear(month: Int, day: Int): LocalDate? =
        (today.year - 1..today.year + 1).mapNotNull { PrintedText.of(it, month, day, ::isNear) }.minByOrNull { abs(it.toEpochDay() - today.toEpochDay()) }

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
        val street = if (receipt) null else rows.indices.firstNotNullOfOrNull { i ->
            // „Dla os. niepełnosprawnych” to nie osiedle, a adres strony to nie plac
            STREET.find(flat[i])?.takeIf { WEB !in flat[i] && rows[i][it.groups[1]!!.range.first].let { first -> first.isUpperCase() || first.isDigit() } }?.let { rows[i].substring(it.range).trim(' ', ',', '.', '-') }
        }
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
        /** Bez groszy najwyżej tyle złotych. */
        const val WITHOUT_CENTS = 100

        /** Początek liczby: „l2,00”, „1 2,00” i „1O,00” to źle odczytane 12,00 i 10,00, a nie 2,00 i 1,00. */
        const val NUMBER = """(?<![\d,.:\-/a-z])(?<!(?<![\d,.:])\d )(?<!(?<![\d,.:])\d\d )"""
        const val WITH_CENTS = """(\d{1,4}) ?[,.] ?(\d{2})"""
        const val AFTER_CENTS = """(?![\d%:\-/]|[.,]\d| ?%)"""

        /** „12,00 zł” i „12 zł”, a potem „PLN 12,00”. */
        val BEFORE_CURRENCY = Regex("""$NUMBER(\d{1,4})(?: ?[,.] ?(\d{2}))? ?(?:$CURRENCIES)(?![a-z0-9])""")
        val AFTER_CURRENCY = Regex("""(?<![a-z])(?:$CURRENCIES):? ?(\d{1,4})(?: ?[,.] ?(\d{2})$AFTER_CENTS|(?! ?[\d,.:]|[a-z%]))""")

        /** Sama liczba z groszami; nie data, godzina ani procent. */
        val AMOUNT = Regex("""$NUMBER$WITH_CENTS$AFTER_CENTS""")

        /** Od słów, przy których kwota jest na pewno ta do zapłaty. */
        val LABELS = listOf(
            Regex("""\b(suma|do zaplaty|naleznosc|total)\b"""), Regex("""\b(op[lt1i]at[ay]|op[lt1i]acono|zap[lt1i]acono|kwota|zap[lt1i]ata|razem)\b"""), Regex("""\b(sprzedaz\w*|cena|koszt|wartosc)\b"""),
        )
        val PAID_ALREADY = Regex("""\b(op[lt1i]acono|zap[lt1i]acono)\b""")
        val NOT_PAID = Regex(
            """\b(p[til1]u|vat|podat\w*|netto|reszt[aey]|stawk\w*|taryf\w*|cennik\w*|dodatkow\w*|kar[aey]|karn\w*|mandat\w*|kaucj\w*|saldo|limit|blokad\w*|jedn|jednostk\w*|z?a?gub\w*|brak\w*|kazd\w*|nastepn\w*|kolejn\w*|dob[aey]|za (?:1|pierwsz\w*|rozpocz\w*|godzin\w*))\b""" +
                """|/ ?(?:h|godz|dob)|w wysokosci""",
        )
        val PENALTY = Regex("""\b(z?a?gub\w*|brak\w*|dodatkow\w*|karn\w*)\b""")
        val CHANGE = Regex("""\b(reszt[aey]|wydano)\b""")
        val GIVEN = Regex("""\b(zap[lt1i]acono|wplacono|gotowk\w*)\b""")
        val PARKING = Regex("""park|postoj|parkomat|\bspp|wjazd|szlaban""")
        val ENTRY = Regex("""wjazd|pobran""")
        val ENTRY_TICKET = Regex("""wjazdow""")

        /** Godziny działania i numery, a nie ten postój. */
        val NOT_STAY = Regex("""\b(czynn\w*|obowiazuj\w*|pobieran\w*|pn|pon|sob|nd|robocz\w*|poniedzial\w*|piat\w*|sobot\w*|niedziel\w*|codzien\w*|swiat\w*|infolini\w*|tel|regulamin\w*|otwart\w*)\b|czas (?:postoju|parkowania|oplacony|trwania):? ?\d|czas na wyjazd""")
        val LENGTH = Regex("""czas (?:postoju|parkowania|oplacony|trwania):?$""")

        /** Godziny strefy, a nie postoju, gdy w wierszu nie ma daty. */
        val HOURS = Regex("""\b(stref\w*|platn\w*|godziny)\b""")
        const val HOUR = """([01]?\d|2[0-3])"""
        val RANGE = Regex("""(?<![\d:.])$HOUR[:.]([0-5]\d)(?::[0-5]\d)? ?[-–—] ?$HOUR[:.]([0-5]\d)(?![\d.])""")

        val TIMES = Regex("""(?<![\d:.,])$HOUR:([0-5]\d)(?!\d)""")

        /** „Do 16.20”: z kropką tylko tam, gdzie słowo mówi, że to godzina, a nie kwota. */
        val DOTTED = Regex("""\b((?:do|od|godz\.?|godzin[ay]):? ?)$HOUR\.([0-5]\d)(?!\d|\.\d| ?(?:$CURRENCIES)\b| +\d{1,2}:\d)""")
        val DOTTED_AFTER_DATE = Regex("""((?<!\d)\d\d[-./]\d\d[-./]20\d\d,? )$HOUR\.([0-5]\d)(?!\d|\.\d| ?(?:$CURRENCIES)\b)""")

        /** Po „do” i „od” ma zaraz stać data albo godzina: „zachować do kontroli” i „opłać przed wyjazdem” niczego nie kończą. */
        const val THEN = """:?(?= ?(?:$|\d|godz|dnia|dn\b|do\b))"""
        val MARKS = listOf(
            Regex("""(?<!przed )(?<!do )wjazd|wjechan|pobran""") to Mark.ENTRY,
            Regex("""poczat|\bod\b$THEN|start|rozpocz|zakup|wydruk|wydan|wystaw""") to Mark.START,
            Regex("""waznosc|koniec|zakoncz|\bdo\b$THEN|\bstop\b|(?<!przed )(?<!do )wyjazd|wyjechan|valid|expir|uplywa""") to Mark.END,
        )
        val MONTHS = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paz", "lis", "gru")
        val NAMED_DATE = Regex("""(?<!\d)(\d{1,2})[ .\-](${MONTHS.joinToString("|")})[a-z]*\.?[ .\-]?(20\d\d|\d\d(?![\d:]))?""")

        val DAY_MONTH = Regex("""(?<![\d.,])(\d\d)\.(\d\d)(?=\.? +$HOUR:[0-5]\d)""")
        val WORD = Regex("[a-z]+")
        val DATE_WORDS = setOf("data", "dnia", "dzien", "z", "od", "do", "godz", "godzina", "wazny", "wazna", "start", "stop", "poczatek", "koniec", "wjazd", "wyjazd", "czas", "zakupu", "postoju", "parkowania")

        const val WEB = "www"
        val SMALL = setOf("przy", "na", "w", "we", "pod", "nad", "i", "do")
        val STREETS = setOf("ul", "al", "pl", "os")
        val STREET = Regex("""(?<![.@a-z0-9])(?:ul|al|pl|os)(?:\. ?| )((?:\d{1,2} )?[a-z][a-z .\-]*[a-z])(?: ?\d+[a-z]?(?:/\d+)?)?""")
        val NAMED = Regex("""^\W*(parking|galeria|centrum|lotnisko|dworzec|garaz|szpital|hotel|stadion)\b""")
        val GENERIC = setOf("podziemny", "naziemny", "platny", "strzezony", "niestrzezony", "publiczny", "miejski", "bilet", "wjazdowy", "strefa", "handlowe", "handlowa", "miejsce", "nr", "numer")

        /** Małe litery bez polskich znaków; ta sama długość co na wydruku, więc miejsca w tekście się zgadzają. */
        fun flat(text: String): String = String(CharArray(text.length) { i -> text[i].lowercaseChar().let { POLISH[it] ?: it } })
    }
}
