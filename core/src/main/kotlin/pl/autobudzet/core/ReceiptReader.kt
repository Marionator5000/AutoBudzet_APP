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

/** [stations] to nazwy wpisane już wcześniej; innych nie zgaduje. */
class ReceiptReader(private val today: LocalDate, private val stations: List<String>) {
    private var seen: Receipt? = null

    /** Kolejna klatka z aparatu. Mnożenie samo potwierdza liczby, więc wystarczą dwie takie same z rzędu. */
    fun add(lines: List<ScannedLine>): Receipt? {
        val receipt = read(lines) ?: return null
        val before = seen
        // Data i stacja bywają nieczytelne w pojedynczej klatce, więc zostaje to, co już było widać
        val merged = if (before != null && before.sameFuel(receipt)) receipt.copy(date = receipt.date ?: before.date, time = receipt.time ?: before.time, station = receipt.station ?: before.station) else receipt
        seen = merged
        return merged.takeIf { before != null && before.sameFuel(receipt) }
    }

    fun read(lines: List<ScannedLine>): Receipt? {
        val rows = rows(lines)
        val fuel = fuel(rows) ?: return null
        val (date, time) = moment(rows)
        return Receipt(fuel.volumeMl, fuel.priceMilli, paid(rows, fuel.amountGr), date, time, station(rows))
    }

    private fun Receipt.sameFuel(other: Receipt) = volumeMl == other.volumeMl && priceMilli == other.priceMilli && amountGr == other.amountGr

    private class Fuel(val volumeMl: Long, val priceMilli: Long, val amountGr: Long, val score: Int)

    /** Trójka „litry, cena, wartość”, która się mnoży. Litry i cena muszą stać obok siebie, bo przypadkowe liczby też czasem pasują. */
    private fun fuel(rows: List<String>): Fuel? {
        val numbers = rows.map(::numbers)
        val found = mutableListOf<Fuel>()
        rows.indices.forEach { i ->
            val here = numbers[i]
            for (v in here.indices) for (p in here.indices) {
                if (p == v || here[v] !in LITRES || here[p] !in PRICES) continue
                for (near in i..minOf(i + 1, rows.lastIndex)) for (amount in numbers[near]) {
                    if (near == i && (amount == here[v] || amount == here[p]) || amount % 10 != 0L) continue
                    val amountGr = amount / 10
                    if (abs(here[v] * here[p] - amountGr * 10_000) > TOLERANCE_GR * 10_000) continue
                    val named = isFuel(rows[i]) || i > 0 && isFuel(rows[i - 1])
                    // Dwie kawy po 8,50 też się mnożą, więc sama zgodność nie wystarczy
                    if (!named && !LITRE.containsMatchIn(rows[i])) continue
                    found += Fuel(here[v], here[p], amountGr, (if (named) 4 else 0) + (if (v < p) 2 else 0) + if (near == i) 1 else 0)
                }
            }
        }
        return found.maxWithOrNull(compareBy({ it.score }, { it.amountGr }))
    }

    /** Bez liczb, bo „12,95” to nie benzyna 95. */
    private fun isFuel(row: String) = FUEL.containsMatchIn(plain(row.replace(DECIMAL, " ")))

    /** Suma niższa od pozycji to rabat. Wyższa oznacza, że na paragonie jest coś jeszcze, więc liczy się sama pozycja. */
    private fun paid(rows: List<String>, amountGr: Long): Long {
        val total = rows.filter { "suma" in plain(it) && "ptu" !in plain(it) }.flatMap(::numbers).filter { it % 10 == 0L }.maxOfOrNull { it / 10 } ?: return amountGr
        return if (total < amountGr && total * 100 >= amountGr * (100 - LARGEST_DISCOUNT)) total else amountGr
    }

    private fun moment(rows: List<String>): Pair<LocalDate?, LocalTime?> {
        val dated = rows.firstNotNullOfOrNull { row -> date(row)?.let { row to it } }
        val time = dated?.let { time(it.first) } ?: rows.firstNotNullOfOrNull(::time)
        return dated?.second to time
    }

    private fun date(row: String): LocalDate? = DATES.firstNotNullOfOrNull { (pattern, order) ->
        pattern.find(row)?.let { match ->
            val (year, month, day) = order.map { match.groupValues[it].toInt() }
            try {
                LocalDate.of(year, month, day).takeIf { it <= today && it >= today.minusYears(1) }
            } catch (_: DateTimeException) {
                null
            }
        }
    }

    private fun time(row: String): LocalTime? = TIME.find(row)?.let { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }

    private fun station(rows: List<String>): String? {
        val text = " " + rows.joinToString(" ", transform = ::plain) + " "
        return stations.filter { plain(it).length >= 3 && " ${plain(it)} " in text }.maxByOrNull { it.length }
    }

    private companion object {
        const val TOLERANCE_GR = 2L
        const val LARGEST_DISCOUNT = 20

        /** W tysięcznych: od 3 do 150 litrów i od 2 do 15 zł za litr. Mniej niż 3 to raczej hot-dog. */
        val LITRES = 3_000L..150_000L
        val PRICES = 2_000L..15_000L

        val FUEL = Regex("""\b(pb ?9[58]|e ?(5|10)|95|98|benzyna|on|diesel|lpg|olej|verva|efecta|ultimate|paliwo|etylina|b7)\b""")
        val LITRE = Regex("""\d ?[lL](?![a-zA-Z])""")
        val DATES = listOf(
            Regex("""(?<!\d)(20\d\d)[-./ ](\d\d)[-./ ](\d\d)(?!\d)""") to listOf(1, 2, 3),
            Regex("""(?<!\d)(\d\d)[-./ ](\d\d)[-./ ](20\d\d)(?!\d)""") to listOf(3, 2, 1),
        )
        val TIME = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")

        /** Liczba z dwoma albo trzema miejscami po przecinku; aparat czasem dokłada przy nim odstęp. */
        val DECIMAL = Regex("""(?<![\d,.\-])(\d{1,4}) ?[,.] ?(\d{2,3})(?![\d\-]|[,.]\d)""")

        /** W tysięcznych. */
        fun numbers(row: String): List<Long> = DECIMAL.findAll(row).map { it.groupValues[1].toLong() * 1000 + it.groupValues[2].padEnd(3, '0').toLong() }.toList()

        fun plain(text: String): String =
            Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace(Regex("[^a-z0-9]+"), " ").trim()
    }
}
