package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import pl.autobudzet.core.PrintedText.plain

/** Tankowanie odczytane z paragonu. Litry razy cena zawsze zgadza się z pozycją, a [amountGr] to tyle, ile zapłacono za paliwo. */
data class Receipt(val volumeMl: Long, val priceMilli: Long, val amountGr: Long, val date: LocalDate?, val time: LocalTime?, val station: String?) {
    val discounted: Boolean get() = RefuelCalculator.differentAmount(priceMilli, amountGr, volumeMl) != null
}

/** Woli nie odczytać nic, niż podać złą kwotę. [stations] to nazwy wpisane już wcześniej, patrz [StationReader]. */
class ReceiptReader(private val today: LocalDate, stations: List<String>) {
    private val station = StationReader(stations)
    private val places = mutableMapOf<String, Int>()
    private var seen: Receipt? = null
    private val moments = mutableMapOf<Pair<LocalDate, LocalTime?>, Int>()

    /** Kolejna klatka z aparatu. Liczby za paliwo i datę podaje dopiero wtedy, gdy powtórzyły się w dwóch. */
    fun add(lines: List<ScannedLine>): Receipt? {
        val receipt = read(lines) ?: return null
        val before = seen?.takeIf { it.volumeMl == receipt.volumeMl && it.priceMilli == receipt.priceMilli && it.amountGr == receipt.amountGr }
        if (before == null) {
            moments.clear()
            places.clear()
        }
        receipt.station?.let { places.merge(it, 1, Int::plus) }
        if (receipt.date != null) moments.merge(receipt.date to receipt.time, 1, Int::plus)
        seen = receipt.copy(station = place())
        if (before == null) return null
        val moment = moments.filterValues { it >= 2 }.maxByOrNull { it.value }?.key
        return seen!!.copy(date = moment?.first, time = moment?.second)
    }

    /** Adres bywa w jednej klatce źle odczytany, więc liczy się najczęstszy i co najmniej dwa razy taki sam. Samo „Orlen” tylko wtedy, gdy adresu nie widać. */
    private fun place(): String? {
        val repeated = places.filterValues { it >= 2 }
        return (repeated.filterKeys { ", " in it }.ifEmpty { repeated }).maxByOrNull { it.value }?.key
    }

    fun read(lines: List<ScannedLine>): Receipt? {
        val rows = rows(lines)
        val fuel = fuel(rows) ?: return null
        val paid = paid(rows, repeated(rows, fuel)) ?: return null
        val (date, time) = moment(rows)
        return Receipt(fuel.volumeMl, fuel.priceMilli, paid, date, time, station.read(rows))
    }

    private class Fuel(val volumeMl: Long, val priceMilli: Long, val amountGr: Long, val score: Int)

    /** Trójka „litry, cena, wartość”, która się mnoży. Litry i cena muszą stać obok siebie, bo przypadkowe liczby też czasem pasują. */
    private fun fuel(rows: List<String>): Fuel? {
        // „19*6,04” i „16 21*5 89” to też litry razy cena, ale tylko przy nazwie paliwa: „3*8,50” to raczej kawa
        val numbers = rows.map { row -> (decimals(row) + if (isSurelyFuel(row)) faint(row) else emptyList()).sortedBy { it.at } }
        val found = mutableListOf<Fuel>()
        rows.indices.forEach { i ->
            // Dwie kawy po 8,50 też się mnożą, więc sama zgodność nie wystarczy: obok musi stać nazwa paliwa albo litry
            val named = isFuel(rows[i]) || i > 0 && isFuel(rows[i - 1])
            // Liczby płynu bywają w wierszu pod nim; gdy stoją przy nim, w następnym może być już paliwo
            if (OTHER_LIQUIDS.containsMatchIn(plain(rows[i])) || i > 0 && OTHER_LIQUIDS.containsMatchIn(plain(rows[i - 1])) && (!isFuel(rows[i]) || numbers[i - 1].isEmpty())) return@forEach
            val here = numbers[i]
            for (v in here.indices) for (p in here.indices) {
                val volume = here[v].value
                val price = here[p].value
                if (p == v || volume !in LITRES || price !in PRICES || !named && !here[v].litres) continue
                for (near in i..minOf(i + 1, rows.lastIndex)) for (amount in numbers[near].flatMap { listOfNotNull(it.value, withoutLetter(it.value)) }) {
                    if (near == i && (amount == volume || amount == price) || amount % 10 != 0L) continue
                    val amountGr = amount / 10
                    if (abs(volume * price - amountGr * 10_000) > TOLERANCE_GR * 10_000) continue
                    found += Fuel(volume, price, amountGr, (if (named) 8 else 0) + (if (here[v].litres) 4 else 0) + (if (v < p) 2 else 0) + if (near == i) 1 else 0)
                }
            }
        }
        return found.maxWithOrNull(compareBy({ it.score }, { it.amountGr }))
    }

    /** Samo „95” to za mało, żeby poprawiać liczby: „BATON 95 G” też je ma. */
    private fun isSurelyFuel(row: String) = plain(row).let { SURE_FUEL.containsMatchIn(it) && !ADDITIVE.containsMatchIn(it) }

    /** Ostatnia cyfra kwoty bywa źle odczytana, a grosz różnicy mieści się w zaokrągleniu. Ta sama kwota stoi na paragonie kilka razy, więc liczy się najczęstsza. */
    private fun repeated(rows: List<String>, fuel: Fuel): Long {
        val exact = fuel.volumeMl * fuel.priceMilli
        val close = rows.flatMap(::decimals).filter { it.value % 10 == 0L }.map { it.value / 10 }.filter { abs(exact - it * 10_000) <= TOLERANCE_GR * 10_000 } + fuel.amountGr
        return close.groupingBy { it }.eachCount().maxWith(compareBy({ it.value }, { -abs(exact - it.key * 10_000) })).key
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
        val time = PrintedText.times(row).lastOrNull() ?: rows.map(PrintedText::times).lastOrNull { it.size == 1 }?.single()
        return date to time
    }

    private fun date(row: String): LocalDate? = PrintedText.date(row) { it <= today && it >= today.minusYears(1) }

    /** W tysięcznych. [at] to miejsce w wierszu, a [litres] oznacza literę „l” tuż za liczbą. */
    private class Decimal(val value: Long, val at: Int, val litres: Boolean)

    private companion object {
        const val TOLERANCE_GR = 2L

        /** W tysięcznych: od 3 do 150 litrów i od 2 do 10 zł za litr. Mniej niż 3 to raczej hot-dog. */
        val LITRES = 3_000L..150_000L
        val PRICES = 2_000L..<10_000L

        val FUEL = Regex("""\b(pb ?9[58]|e ?(5|10)|95|98|benzyna|on|diesel|lpg|olej nap\w*|verva|efecta|ultimate|paliwo|etylina|b7)\b""")
        /** CN27… to kod paliw, który na paragonie zostaje czytelny częściej niż nazwa. */
        val SURE_FUEL = Regex("""\b(cn ?27\d*|pb ?9[58]|benzyna|on|diesel|lpg|olej nap\w*|verva|efecta|ultimate|etylina)\b""")
        val ADDITIVE = Regex("""\b(dodatek|do|uszlachetniacz)\b""")
        val OTHER_LIQUIDS = Regex("""\b(ad ?blue|plyn)\b""")
        val DISCOUNT = Regex("""\b(opust|rabat|upust|obnizka|znizka)""")
        val TOTAL = Regex("""\bsuma\b(?! ptu)""")

        /** Liczba z dwoma albo trzema miejscami po przecinku; aparat czasem dokłada przy nim odstęp. */
        val DECIMAL = Regex("""(?<![\d,.\-])(\d{1,4}) ?[,.] ?(\d{2,3})(?![\d\-]|[,.]\d)""")
        /** Litry bez grosza po przecinku, a potem litry i cena, z których zniknął przecinek. */
        val WHOLE_LITRES = Regex("""(?<![\d,.\-*])(\d{1,3}) ?[*xX×] ?(?=\d{1,2} ?[,. ] ?\d{2})""")
        val FAINT_LITRES = Regex("""(?<![\d,.\-*])(\d{1,3}) (\d{2,3}) ?[*xX×]""")
        val FAINT_PRICE = Regex("""[*xX×] ?(\d) (\d{2})(?!\d)""")
        val AFTER_LITRES = Regex("""^ ?[lL](?![a-zA-Z])""")

        /** Kwota rabatu, także z minusem z przodu albo z tyłu. */
        val AMOUNT = Regex("""(?<![\d,.])(\d{1,4}) ?[,.] ?(\d{2})(?!\d)""")

        fun decimals(row: String): List<Decimal> = DECIMAL.findAll(row).map {
            Decimal(it.groupValues[1].toLong() * 1000 + it.groupValues[2].padEnd(3, '0').toLong(), it.range.first, AFTER_LITRES.containsMatchIn(row.substring(it.range.last + 1)))
        }.toList()

        fun faint(row: String): List<Decimal> = WHOLE_LITRES.findAll(row).map { Decimal(it.groupValues[1].toLong() * 1000, it.range.first, litres = false) }.toList() +
            (FAINT_LITRES.findAll(row) + FAINT_PRICE.findAll(row)).map { Decimal(it.groupValues[1].toLong() * 1000 + it.groupValues[2].padEnd(3, '0').toLong(), it.range.first, litres = false) }

        /** „95.48B” bywa odczytane jako „95.488”, a „95.48A” jako „95.484”. */
        fun withoutLetter(value: Long): Long? = (value - value % 10).takeIf { value % 10 == 8L || value % 10 == 4L }

        fun amounts(row: String): List<Long> = AMOUNT.findAll(row).map { it.groupValues[1].toLong() * 100 + it.groupValues[2].toLong() }.toList()
    }
}
