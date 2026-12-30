package pl.autobudzet.core

/** Liczba na zdjęciu licznika, w jego pikselach. */
data class SeenNumber(val km: Int, val left: Int, val top: Int, val width: Int, val height: Int) {
    val center: Int get() = left + width / 2
    val middle: Int get() = top + height / 2
}

/** [best] to przebieg; jest puste, gdy nie wiadomo, która z [numbers] nim jest. */
data class PhotoReading(val best: SeenNumber?, val numbers: List<SeenNumber>)

/** Szuka przebiegu wśród liczb z deski rozdzielczej. [last] to ostatni znany przebieg, który odsiewa godzinę, zasięg i licznik dzienny. */
class OdometerReader(private val last: Int?) {
    private val fitting = Repeated()
    private val others = Repeated()

    /** Liczba, która wygląda na przebieg, ale nie pasuje do ostatniego; ekran mówi wtedy, dlaczego jej nie bierze. */
    val strange: Int? get() = others.value

    /** Kolejna klatka z aparatu. Zwraca przebieg dopiero wtedy, gdy powtórzył się kilka razy z rzędu; pusta klatka nie przerywa liczenia. */
    fun add(lines: List<ScannedLine>): Int? {
        val km = read(lines)
        if (km != null) fitting.add(km) else biggest(lines) { it >= SMALLEST }?.let(others::add)
        return fitting.value
    }

    /** Największa z pasujących liczb, bo przebieg jest w ramce na środku; null, gdy żadna nie pasuje. */
    fun read(lines: List<ScannedLine>): Int? = biggest(lines) { if (last == null) it >= SMALLEST else it in last..last + LONGEST_TRIP }

    /**
     * Zdjęcie, czytane kilka razy w różnym powiększeniu ([passes], zawsze w pikselach całego zdjęcia). Ta sama liczba w tym samym miejscu liczy się raz,
     * a gdy odczyty się różnią, wygrywa pasująca do ostatniego przebiegu, a potem częstsza. Gdy dwie są tak samo dobre, przebieg wskazuje właściciel.
     */
    fun photo(passes: List<List<ScannedLine>>): PhotoReading {
        val seen = passes.flatten().flatMap(::seen)
        fun lostPoint(km: Int) = last == null && seen.any { !it.trip && it.number.km >= SMALLEST && it.number.km == km / 10 }
        fun fits(one: Seen) = !one.trip && one.whole && !lostPoint(one.number.km) && if (last == null) one.number.km >= SMALLEST else one.number.km in last..last + LONGEST_TRIP
        val places = mutableListOf<MutableList<Seen>>()
        seen.sortedByDescending { it.number.width }.forEach { one -> places.find { it[0].number.overlaps(one.number) }?.add(one) ?: places.add(mutableListOf(one)) }
        val doubtful = mutableSetOf<Seen>()
        val chosen = places.map { place ->
            val votes = place.groupingBy { it.number.km }.eachCount()
            place.maxWith(compareBy({ fits(it) }, { votes.getValue(it.number.km) }, { it.whole }, { it.number.km }, { -it.letters })).also { best ->
                // „84320” i „84820” to spór o cyfrę, a „4320” obok „84320” to ta sama liczba ucięta na brzegu
                if (place.any { fits(it) && votes[it.number.km] == votes[best.number.km] && "${it.number.km}" !in "${best.number.km}" }) doubtful += best
            }
        }
        val fitting = chosen.filter(::fits)
        // Bez ostatniego przebiegu każda duża liczba może nim być, więc przy kilku różnych decyduje właściciel
        val best = if (last == null && fitting.distinctBy { it.number.km }.size > 1) null else fitting.maxWithOrNull(compareBy({ it.number.height }, { -it.number.km }))?.takeIf { it !in doubtful }
        return PhotoReading(best?.number, chosen.map { it.number }.sortedWith(compareBy({ it.middle }, { it.left })))
    }

    /** [whole]: cała liczba, a nie początek ułamka albo daty; [trip]: licznik dzienny; [letters]: długość wiersza, bo w krótszym miejsce liczby jest dokładniejsze. */
    private class Seen(val number: SeenNumber, val whole: Boolean, val trip: Boolean, val letters: Int)

    private fun seen(line: ScannedLine): List<Seen> {
        val text = digits(line.text)
        val trips = TRIP.findAll(line.text).map { it.range }.toList()
        val whole = NUMBER.findAll(text).map { it.range }.toList()
        return ANY_NUMBER.findAll(text).mapNotNull { found ->
            val km = found.value.filter(Char::isDigit).toInt().takeIf { it >= SMALLEST_SHOWN } ?: return@mapNotNull null
            val left = line.width * found.range.first / text.length
            val right = line.width * (found.range.last + 1) / text.length
            // Przekrzywiony wiersz: liczba z jego końca leży niżej albo wyżej niż środek
            val top = line.top + (line.slope * ((left + right) / 2 - line.width / 2)).toInt()
            Seen(SeenNumber(km, line.left + left, top, right - left, line.height), found.range in whole, trips.any { found.range.first in it }, text.length)
        }.toList()
    }

    /** Środek jednej leży w drugiej. */
    private fun SeenNumber.overlaps(other: SeenNumber): Boolean {
        fun SeenNumber.holds(one: SeenNumber) = one.center in left..left + width && one.middle in top..top + height
        return holds(other) || other.holds(this)
    }

    private fun biggest(lines: List<ScannedLine>, fits: (Int) -> Boolean): Int? {
        val found = lines.flatMap { line -> numbers(line.text.replace(TRIP, " ")).map { it to line.height } }
        // Licznik dzienny, którego nikt nie kasował: „9140.6” ze zgubioną kropką to 91406, dziesięć razy więcej niż przebieg obok.
        // Gdy jest ostatni przebieg, taka liczba i tak do niego nie pasuje
        fun lostPoint(km: Int) = last == null && found.any { it.first >= SMALLEST && it.first == km / 10 }
        return found.filter { (km, _) -> fits(km) && !lostPoint(km) }.maxWithOrNull(compareBy({ it.second }, { -it.first }))?.first
    }

    private fun numbers(text: String): List<Int> = NUMBER.findAll(digits(text)).map { it.value.filter(Char::isDigit).toInt() }.toList()

    /** Wyświetlacz bywa czytany jak litery: „8O15” to 8015. Poprawia tylko słowa, w których cyfr jest większość. */
    private fun digits(text: String): String = text.split(' ').joinToString(" ") { word ->
        val fixed = word.map { LOOKALIKE[it] ?: it }.joinToString("")
        if (word.count(Char::isDigit) * 2 > word.length && fixed.all { it.isDigit() || it == '.' }) fixed else word
    }

    private class Repeated {
        private var seen: Int? = null
        private var times = 0
        val value: Int? get() = seen.takeIf { times >= REPEATS }

        fun add(km: Int) {
            times = if (km == seen) times + 1 else 1
            seen = km
        }
    }

    private companion object {
        const val REPEATS = 3
        const val SMALLEST = 1000
        const val LONGEST_TRIP = 5000

        /** Licznik dzienny z podpisem; mała kropka w „trip 941.2” często ginie i zostaje liczba podobna do przebiegu. */
        val TRIP = Regex("""\bt(?:r[i1l]|n)p\b\W*(?:[ab12]\b\W+)?(?:\d+[.,]\d+|\d+(?: \d\b(?! ?\d{3}))?)""", RegexOption.IGNORE_CASE)

        /** Cała liczba, także zapisana „84 320” albo „84.320”; nie fragment godziny, daty ani liczby z przecinkiem, także zlanym z następną cyfrą w „A”. */
        val NUMBER = Regex("""(?<![\d:,.\-])(?:\d{1,3}(?:[ .]\d{3})|\d{4,6})(?![\d:,\-A]|\.\d)""")

        /** Wszystko, co można pokazać na zdjęciu do wyboru, także licznik dzienny. Najwyżej sześć cyfr, bo skala prędkościomierza „100 120 140 160” to nie jedna liczba. */
        val ANY_NUMBER = Regex("""(?<![\d.,])(?:\d{1,3}[ .]\d{3}|\d{3,6})(?!\d)""")
        const val SMALLEST_SHOWN = 100
        val LOOKALIKE = mapOf('O' to '0', 'o' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')
    }
}
