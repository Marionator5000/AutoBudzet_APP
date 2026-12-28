package pl.autobudzet.core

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

    private fun biggest(lines: List<ScannedLine>, fits: (Int) -> Boolean): Int? {
        val found = lines.flatMap { line -> numbers(line.text.replace(TRIP, " ")).map { it to line.height } }
        // Licznik dzienny, którego nikt nie kasował: „9140.6” ze zgubioną kropką to 91406, dziesięć razy więcej niż przebieg obok.
        // Gdy jest ostatni przebieg, taka liczba i tak do niego nie pasuje
        fun lostPoint(km: Int) = last == null && found.any { it.first >= SMALLEST && it.first == km / 10 }
        return found.filter { (km, _) -> fits(km) && !lostPoint(km) }.maxWithOrNull(compareBy({ it.second }, { -it.first }))?.first
    }

    private fun numbers(text: String): List<Int> = NUMBER.findAll(digits(text)).map { it.value.filter(Char::isDigit).toInt() }.toList()

    /** Wyświetlacz bywa czytany jak litery: „9O28” to 9028. Poprawia tylko słowa, w których cyfr jest większość. */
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
        val LOOKALIKE = mapOf('O' to '0', 'o' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')
    }
}
