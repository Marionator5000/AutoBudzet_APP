package pl.autobudzet.core

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/** Tankowanie odczytane z paragonu. Litry razy cena zawsze zgadza się z pozycją, a [amountGr] to tyle, ile zapłacono za paliwo. */
data class Receipt(val volumeMl: Long, val priceMilli: Long, val amountGr: Long, val date: LocalDate?, val time: LocalTime?, val station: String?) {
    val discounted: Boolean get() = RefuelCalculator.differentAmount(priceMilli, amountGr, volumeMl) != null
}

/** Woli nie odczytać nic, niż podać złą kwotę. [stations] to nazwy wpisane już wcześniej; innych nie zgaduje. */
class ReceiptReader(private val today: LocalDate, private val stations: List<String>) {
    private var seen: Receipt? = null
    private val moments = mutableMapOf<Pair<LocalDate, LocalTime?>, Int>()

    /** Kolejna klatka z aparatu. Liczby za paliwo i datę podaje dopiero wtedy, gdy powtórzyły się w dwóch. */
    fun add(lines: List<ScannedLine>): Receipt? {
        val receipt = read(lines) ?: return null
        val before = seen?.takeIf { it.volumeMl == receipt.volumeMl && it.priceMilli == receipt.priceMilli && it.amountGr == receipt.amountGr }
        if (before == null) moments.clear()
        if (receipt.date != null) moments.merge(receipt.date to receipt.time, 1, Int::plus)
        seen = receipt.copy(station = receipt.station ?: before?.station)
        if (before == null) return null
        val moment = moments.filterValues { it >= 2 }.maxByOrNull { it.value }?.key
        return seen!!.copy(date = moment?.first, time = moment?.second)
    }

    fun read(lines: List<ScannedLine>): Receipt? {
        val rows = rows(lines)
        val fuel = fuel(rows) ?: return null
        val paid = paid(rows, fuel.amountGr) ?: return null
        val (date, time) = moment(rows)
        return Receipt(fuel.volumeMl, fuel.priceMilli, paid, date, time, station(rows))
    }

    private class Fuel(val volumeMl: Long, val priceMilli: Long, val amountGr: Long, val score: Int)

    /** Trójka „litry, cena, wartość”, która się mnoży. Litry i cena muszą stać obok siebie, bo przypadkowe liczby też czasem pasują. */
    private fun fuel(rows: List<String>): Fuel? {
        val numbers = rows.map(::decimals)
        val found = mutableListOf<Fuel>()
        rows.indices.forEach { i ->
            // Dwie kawy po 8,50 też się mnożą, więc sama zgodność nie wystarczy: obok musi stać nazwa paliwa albo litry
            val named = isFuel(rows[i]) || i > 0 && isFuel(rows[i - 1])
            if (OTHER_LIQUIDS.containsMatchIn(plain(rows[i])) || i > 0 && OTHER_LIQUIDS.containsMatchIn(plain(rows[i - 1]))) return@forEach
            val here = numbers[i]
            for (v in here.indices) for (p in here.indices) {
                val volume = here[v].value
                val price = here[p].value
                if (p == v || volume !in LITRES || price !in PRICES || !named && !here[v].litres) continue
                for (near in i..minOf(i + 1, rows.lastIndex)) for (amount in numbers[near].map { it.value }) {
                    if (near == i && (amount == volume || amount == price) || amount % 10 != 0L) continue
                    val amountGr = amount / 10
                    if (abs(volume * price - amountGr * 10_000) > TOLERANCE_GR * 10_000) continue
                    found += Fuel(volume, price, amountGr, (if (named) 8 else 0) + (if (here[v].litres) 4 else 0) + (if (v < p) 2 else 0) + if (near == i) 1 else 0)
                }
            }
        }
        return found.maxWithOrNull(compareBy({ it.score }, { it.amountGr }))
    }

    /** Bez liczb, bo „12,95” to nie benzyna 95. */
    private fun isFuel(row: String) = FUEL.containsMatchIn(plain(row.replace(DECIMAL, " ")))

    /**
     * Ile zapłacono za paliwo za [item]; null, gdy reszta paragonu tego nie potwierdza.
     * Suma wyższa od pozycji oznacza inne zakupy. Rabat liczy się tylko wtedy, gdy jego wydrukowana kwota tłumaczy całą różnicę.
     */
    private fun paid(rows: List<String>, item: Long): Long? {
        val discounts = rows.filter { DISCOUNT.containsMatchIn(plain(it)) }
        val total = rows.filter { TOTAL.containsMatchIn(plain(it)) }.flatMap(::decimals).filter { it.value % 10 == 0L }.maxOfOrNull { it.value / 10 }
        val net = rows.any { "netto" in plain(it) }
        return when {
            total == item && discounts.isEmpty() -> item
            // Na fakturze cena i wartość bywają bez podatku
            net -> null
            discounts.isNotEmpty() -> total?.takeIf { it < item && discounts.any { row -> item - it in amounts(row) } }
            total != null -> item.takeIf { total > it }
            // Sumy nie widać; wystarczy, że wartość powtarza się jeszcze gdzieś, na przykład przy karcie
            else -> item.takeIf { rows.flatMap(::decimals).count { number -> number.value == it * 10 } > 1 }
        }
    }

    /** Godzina tylko razem z datą: sama mogłaby być godziną otwarcia stacji. */
    private fun moment(rows: List<String>): Pair<LocalDate?, LocalTime?> {
        val (row, date) = rows.firstNotNullOfOrNull { row -> date(row)?.let { row to it } } ?: return null to null
        val time = times(row).lastOrNull() ?: rows.map(::times).lastOrNull { it.size == 1 }?.single()
        return date to time
    }

    private fun date(row: String): LocalDate? {
        val full = DATES.firstNotNullOfOrNull { (pattern, order) -> pattern.find(row)?.let { match -> order.map { match.groupValues[it].toInt() } } }
        if (full != null) return recent(full[0], full[1], full[2])
        // „21-12-26” i „26-12-21”: pasuje tylko ten zapis, który daje dzień z ostatniego roku
        val (a, b, c) = SHORT_DATE.find(row)?.destructured?.toList()?.map { it.toInt() } ?: return null
        return listOfNotNull(recent(2000 + c, b, a), recent(2000 + a, b, c)).distinct().singleOrNull()
    }

    private fun recent(year: Int, month: Int, day: Int): LocalDate? = try {
        LocalDate.of(year, month, day).takeIf { it <= today && it >= today.minusYears(1) }
    } catch (_: DateTimeException) {
        null
    }

    private fun times(row: String): List<LocalTime> = TIME.findAll(row).map { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.toList()

    private fun station(rows: List<String>): String? {
        val text = " " + rows.joinToString(" ", transform = ::plain) + " "
        return stations.filter { plain(it).length >= 2 && " ${plain(it)} " in text }.maxByOrNull { it.length }
    }

    /** W tysięcznych. [litres] oznacza literę „l” tuż za liczbą. */
    private class Decimal(val value: Long, val litres: Boolean)

    private companion object {
        const val TOLERANCE_GR = 2L

        /** W tysięcznych: od 3 do 150 litrów i od 2 do 10 zł za litr. Mniej niż 3 to raczej hot-dog. */
        val LITRES = 3_000L..150_000L
        val PRICES = 2_000L..<10_000L

        val FUEL = Regex("""\b(pb ?9[58]|e ?(5|10)|95|98|benzyna|on|diesel|lpg|olej nap\w*|verva|efecta|ultimate|paliwo|etylina|b7)\b""")
        val OTHER_LIQUIDS = Regex("""\b(ad ?blue|plyn)\b""")
        val DISCOUNT = Regex("""\b(opust|rabat|upust|obnizka|znizka)""")
        val TOTAL = Regex("""\bsuma\b(?! ptu)""")
        val DATES = listOf(
            Regex("""(?<!\d)(20\d\d)[-./ ](\d\d)[-./ ](\d\d)(?!\d)""") to listOf(1, 2, 3),
            Regex("""(?<!\d)(\d\d)[-./ ](\d\d)[-./ ](20\d\d)(?!\d)""") to listOf(3, 2, 1),
        )
        val SHORT_DATE = Regex("""(?<![\d\-./])(\d\d)[-./](\d\d)[-./](\d\d)(?![\d\-./])""")
        val TIME = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")

        /** Liczba z dwoma albo trzema miejscami po przecinku; aparat czasem dokłada przy nim odstęp. */
        val DECIMAL = Regex("""(?<![\d,.\-])(\d{1,4}) ?[,.] ?(\d{2,3})(?![\d\-]|[,.]\d)""")
        val AFTER_LITRES = Regex("""^ ?[lL](?![a-zA-Z])""")

        /** Kwota rabatu, także z minusem z przodu albo z tyłu. */
        val AMOUNT = Regex("""(?<![\d,.])(\d{1,4}) ?[,.] ?(\d{2})(?!\d)""")

        fun decimals(row: String): List<Decimal> = DECIMAL.findAll(row).map {
            Decimal(it.groupValues[1].toLong() * 1000 + it.groupValues[2].padEnd(3, '0').toLong(), AFTER_LITRES.containsMatchIn(row.substring(it.range.last + 1)))
        }.toList()

        fun amounts(row: String): List<Long> = AMOUNT.findAll(row).map { it.groupValues[1].toLong() * 100 + it.groupValues[2].toLong() }.toList()

        fun plain(text: String): String =
            Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace(Regex("[^a-z0-9]+"), " ").trim()
    }
}
