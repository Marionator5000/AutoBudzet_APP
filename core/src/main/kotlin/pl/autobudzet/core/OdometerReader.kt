package pl.autobudzet.core

/** Szuka przebiegu wśród liczb z deski rozdzielczej. [last] to ostatni znany przebieg, który odsiewa godzinę, zasięg i licznik dzienny. */
class OdometerReader(private val last: Int?) {
    private var seen: Int? = null
    private var times = 0

    /** Kolejna klatka z aparatu. Zwraca przebieg dopiero wtedy, gdy powtórzył się kilka razy z rzędu; pusta klatka nie przerywa liczenia. */
    fun add(lines: List<ScannedLine>): Int? {
        val km = read(lines)
        if (km != null) {
            times = if (km == seen) times + 1 else 1
            seen = km
        }
        return seen.takeIf { times >= REPEATS }
    }

    /** Największa z pasujących liczb, bo przebieg jest w ramce na środku; null, gdy żadna nie pasuje. */
    fun read(lines: List<ScannedLine>): Int? = lines.flatMap { line -> numbers(line.text).map { it to line.height } }
        .filter { (km, _) -> if (last == null) km >= SMALLEST else km in last..last + LONGEST_TRIP }
        .maxWithOrNull(compareBy({ it.second }, { -it.first }))?.first

    private fun numbers(text: String): List<Int> = NUMBER.findAll(digits(text)).map { it.value.filter(Char::isDigit).toInt() }.toList()

    /** Wyświetlacz bywa czytany jak litery: „9O28” to 9028. Poprawia tylko słowa, w których cyfr jest większość. */
    private fun digits(text: String): String = text.split(' ').joinToString(" ") { word ->
        val fixed = word.map { LOOKALIKE[it] ?: it }.joinToString("")
        if (word.count(Char::isDigit) * 2 > word.length && fixed.all { it.isDigit() || it == '.' }) fixed else word
    }

    private companion object {
        const val REPEATS = 3
        const val SMALLEST = 1000
        const val LONGEST_TRIP = 5000

        /** Cała liczba, także zapisana „84 320” albo „84.320”; nie fragment godziny, daty ani liczby z przecinkiem. */
        val NUMBER = Regex("""(?<![\d:,.\-])(?:\d{1,3}(?:[ .]\d{3})|\d{4,6})(?![\d:,\-]|\.\d)""")
        val LOOKALIKE = mapOf('O' to '0', 'o' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')
    }
}
