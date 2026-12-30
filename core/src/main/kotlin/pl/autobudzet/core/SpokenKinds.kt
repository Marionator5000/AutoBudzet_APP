package pl.autobudzet.core

/** Co może znaczyć powiedziana liczba. */
internal enum class Kind { KM, PRICE, VOLUME, AMOUNT, NONE }

/** Liczba z jej znaczeniem. [named]: wynika ono ze słowa obok, a nie tylko z samej liczby. [afterLitres]: stoi za litrami, a pomiędzy jest najwyżej paliwo, dzień albo miejsce. */
internal data class Meant(val number: SpokenNumber, val kind: Kind, val named: Boolean, val afterLitres: Boolean = false)

/**
 * Zgaduje, co znaczy każda liczba w wypowiedzi. Słowo między dwiema liczbami może należeć do każdej z nich („84320 przebieg 6,08” albo „przebieg 84320”),
 * więc sprawdza wszystkie możliwości, daje punkty za pasujące słowa, odejmuje za sprzeczne i wybiera całość, która ma najwięcej sensu.
 */
internal class SpokenKinds(private val kinds: List<Kind>, private val sense: (List<Meant>) -> Double?) {
    fun read(tokens: List<Spoken>): List<Meant> =
        SpokenNumbers.variants(tokens).mapNotNull { (variant, score) -> best(variant.filter { it !is SpokenBreak })?.let { (meant, more) -> meant to score + more } }.maxByOrNull { it.second }?.first.orEmpty()

    /** Słowo, które coś mówi o liczbie: punkty, gdy stoi przed nią i gdy stoi za nią; [clash] odejmuje, gdy liczba znaczy co innego, a [alone], gdy nie należy do żadnej. [unknown] to punkty przy liczbie, której się nie wpisuje, a [unknownBefore], gdy taka liczba stoi przed słowem. */
    private class Cue(val before: Map<Kind, Double>, val after: Map<Kind, Double>, val clash: Double, val alone: Double = if (clash > 1) 1.0 else 0.0, val unknown: Double = -alone, val unknownBefore: Double = unknown)

    private class Part(val score: Double, val left: Double, val right: Double) {
        /** „Cena 6,80, nie 6,08”: druga liczba znaczy to samo co pierwsza. */
        fun corrected() = Part(score + 3, left + 1, right + 2)
    }

    private fun isPieces(number: SpokenNumber) = number.whole in 1..20 && number.fraction.isEmpty() && !number.thousands

    private class Path(val score: Double, val kinds: List<Kind>, val support: List<Double>)

    private fun best(tokens: List<Spoken>): Pair<List<Meant>, Double>? {
        val numbers = tokens.filterIsInstance<SpokenNumber>()
        val gaps = mutableListOf(mutableListOf<String>())
        tokens.forEach { if (it is SpokenWord) gaps.last() += it.plain else gaps += mutableListOf<String>() }
        val hints = hints(numbers, gaps)
        val cues = gaps.mapIndexed { i, words -> cues(words, afterPieces = i > 0 && isPieces(numbers[i - 1]), hints[i]) }
        // Słowa po „nie” i „poprawka” mówią już o następnej liczbie; [borders] to liczba tych, które są przed nimi
        val borders = gaps.mapIndexed { i, words -> if (words.none(::isCorrection)) null else cues[i].size - cues(words.takeLastWhile { !isCorrection(it) }, false, hints[i]).size }
        var paths = listOf(Path(0.0, emptyList(), emptyList()))
        numbers.indices.forEach { i ->
            val parts = HashMap<Pair<Kind?, Kind>, Part>()
            paths = paths.flatMap { path ->
                kinds.map { kind ->
                    val before = path.kinds.lastOrNull()
                    val part = parts.getOrPut(before to kind) { divide(cues[i], before, kind, borders[i]) }
                    Path(path.score + part.score, path.kinds + kind, path.support.withLast(part.left) + part.right)
                }
            }.sortedByDescending { it.score }.take(MAX_PATHS)
        }
        return paths.mapNotNull { path ->
            val part = divide(cues.last(), path.kinds.lastOrNull(), null, null)
            val support = path.support.withLast(part.left)
            val meant = numbers.mapIndexed { i, number -> Meant(number, path.kinds[i], support[i] > 0, i > 0 && onlyAroundFuel(gaps[i])) }
            sense(meant)?.let { meant to path.score + part.score + it }
        }.maxByOrNull { it.second }
    }

    /** „Litrów benzyny wczoraj na Orlenie”: słowa, po których może stać już tylko cena litra. „Litrów i jeszcze coś tam” już nie. */
    private fun onlyAroundFuel(words: List<String>): Boolean {
        val rest = words.dropWhile { !SpokenNumbers.isLitre(it) }.drop(1).ifEmpty { return words.any(SpokenNumbers::isLitre) }
        val place = rest.indexOfFirst { it in PLACES }.let { if (it < 0) rest.size else it }
        return rest.take(place).all { isAroundFuel(it) }
    }

    private fun isAroundFuel(word: String) = word in EDGES || word in DAYS || FUELS.any(word::startsWith)

    /** Co o słowach w danym miejscu mówią liczby: [mileage], gdy następna może być przebiegiem, [twoMileages], gdy takich jest więcej, a [trip], gdy ta obok „przejechane” to trasa. */
    private class Hint(val mileage: Boolean = false, val twoMileages: Boolean = false, val trip: Boolean = false)

    private fun hints(numbers: List<SpokenNumber>, gaps: List<List<String>>): List<Hint> {
        fun unit(i: Int) = gaps[i + 1].firstOrNull().orEmpty()
        fun otherUnit(i: Int) = SpokenNumbers.isZloty(unit(i)) || SpokenNumbers.isLitre(unit(i))
        // Tysiąca litrów nikt nie tankuje, więc w „miałem 84320 litrów 40” litry należą już do następnej liczby
        val mileages = numbers.indices.filter { i -> numbers[i].grouped().run { fraction.isEmpty() && whole >= 1000 } && !SpokenNumbers.isZloty(unit(i)) }.associateWith { numbers[it].grouped().whole }
        fun trip(i: Int): Boolean {
            val number = numbers.getOrNull(i)?.grouped() ?: return false
            if (number.fraction.isNotEmpty() || otherUnit(i)) return false
            return if (number.whole < 1000) number.whole >= 100 || SpokenNumbers.isKilometre(unit(i)) else mileages.values.any { it > number.whole }
        }
        return gaps.indices.map { Hint(it in mileages, mileages.size > 1, trip(it) || trip(it - 1)) }
    }

    private fun List<Double>.withLast(more: Double) = if (isEmpty()) this else dropLast(1) + (last() + more)

    /** Słowa między dwiema liczbami: początek należy do lewej, koniec do prawej, a środek do żadnej; bierze najlepszy podział. */
    private fun divide(cues: List<Cue>, left: Kind?, right: Kind?, border: Int?): Part {
        var best = Part(-cues.sumOf { it.alone }, 0.0, 0.0)
        for (a in 0..(if (left == null) 0 else border ?: cues.size)) for (b in (if (right == null) cues.size else maxOf(a, border ?: 0))..cues.size) {
            val leftScore = (0 until a).sumOf { points(cues[it].after, cues[it], left!!, cues[it].unknownBefore) }
            val rightScore = (b until cues.size).sumOf { points(cues[it].before, cues[it], right!!, cues[it].unknown) }
            val score = leftScore + rightScore - (a until b).sumOf { cues[it].alone }
            if (score > best.score) best = Part(score, leftScore, rightScore)
        }
        // „Poprawka cena 6,08” mówi, o co chodzi, a samo „poprawka 286” nie
        return if (border == cues.size && left == right && left != null && left != Kind.NONE) best.corrected() else best
    }

    private fun points(table: Map<Kind, Double>, cue: Cue, kind: Kind, unknown: Double): Double = if (kind == Kind.NONE) unknown else table[kind] ?: -cue.clash

    private fun cues(words: List<String>, afterPieces: Boolean, hint: Hint = Hint()): List<Cue> {
        val out = mutableListOf<Cue>()
        // „2 wycieraczki”: po małej liczbie stoi słowo, które nic o niej nie mówi
        if (afterPieces && words.isNotEmpty() && words[0] !in EDGES && words[0].length > 2 && cues(words.take(2), false).isEmpty()) out += PIECES
        var i = 0
        while (i < words.size) {
            val word = words[i++]
            val next = words.getOrNull(i)
            when {
                word == "za" && next == "litr" || SpokenNumbers.isZloty(word) && next == "litr" -> { if (word != "za") out += MONEY; out += PER_LITRE; i++ }
                SpokenNumbers.isZloty(word) -> out += MONEY
                // Przy wydatku „5 litrów płynu” to ilość, a nie kwota
                SpokenNumbers.isLitre(word) -> out += if (Kind.VOLUME !in kinds) QUANTITY else if (word == "litr") ONE_LITRE else if (words.drop(i).any { !isAroundFuel(it) && cues(listOf(it), false).isEmpty() }) LITRES_SAID else LITRES
                SpokenNumbers.isKilometre(word) -> out += KILOMETRES
                word == "przebiegu" -> out += OF_MILEAGE
                isMileage(word) -> out += MILEAGE
                word.startsWith("cen") && word.length in 4..5 -> out += PRICE
                word == "po" -> out += AT
                word == "za" -> out += FOR
                isTotal(word) || isAmount(word) -> out += TOTAL
                word.startsWith("koszt") || word.startsWith("wysz") || word.startsWith("wynios") || word == "dalem" || word == "dalam" || word.startsWith("wydal") -> out += COST
                word in VOLUME_NAMES -> out += VOLUME
                word.startsWith("zatank") || word.startsWith("tankow") -> out += REFUELLED
                isQuantity(word) || word == "razy" -> out += QUANTITY
                // „Mam przejechane 8450” to stan licznika, a „przejechałem 540” i „przejechane 540” to trasa
                word.startsWith("przejechan") -> out += if (hint.trip) TRIP else DRIVEN
                word.startsWith("przejech") || word.startsWith("zrobil") -> out += TRIP
                word == "mam" || word == "ma" || word == "teraz" || word == "obecnie" || word == "aktualnie" -> if (hint.mileage) out += NOW
                word.startsWith("poprzedni") -> out += BEFORE
                // „Wczoraj miałem 8450” to przebieg z tamtego dnia, a „miałem 8200, teraz 8450” już nie
                word == "ostatnio" || word == "wczesniej" || word == "mialem" || word == "mialam" -> out += if (hint.twoMileages || !hint.mileage) BEFORE else NOW
                Kind.VOLUME in kinds && (word.startsWith("zosta") || word.startsWith("brak")) -> out += REMAINING
                isDiscount(word) || Kind.VOLUME in kinds && EXTRAS.any(word::startsWith) -> out += OTHER
            }
        }
        return out
    }

    companion object {
        private const val MAX_PATHS = 40

        private val MONEY = Cue(mapOf(Kind.AMOUNT to 0.2, Kind.PRICE to 0.1), mapOf(Kind.AMOUNT to 3.0, Kind.PRICE to 2.0), 4.0)
        private val PER_LITRE = Cue(mapOf(Kind.PRICE to 2.5), mapOf(Kind.PRICE to 4.0), 4.0)
        private val ONE_LITRE = Cue(mapOf(Kind.PRICE to 2.5), mapOf(Kind.PRICE to 1.5, Kind.VOLUME to 1.5), 4.0)
        private val LITRES = Cue(mapOf(Kind.VOLUME to 1.5), mapOf(Kind.VOLUME to 3.0), 4.0)

        /** „40 litrów na Orlenie 6,08”: dalej jest już o czym innym, więc litry to liczba przed tym słowem. */
        private val LITRES_SAID = Cue(emptyMap(), mapOf(Kind.VOLUME to 3.0), 4.0)
        private val KILOMETRES = Cue(mapOf(Kind.KM to 1.5), mapOf(Kind.KM to 3.0), 4.0)
        private val MILEAGE = Cue(mapOf(Kind.KM to 3.0), mapOf(Kind.KM to 1.0), 4.0)
        private val OF_MILEAGE = Cue(mapOf(Kind.KM to 1.5), mapOf(Kind.KM to 2.0), 4.0)
        private val PRICE = Cue(mapOf(Kind.PRICE to 3.0, Kind.AMOUNT to 0.5), mapOf(Kind.PRICE to 0.5), 3.0)
        private val AT = Cue(mapOf(Kind.PRICE to 3.0), emptyMap(), 0.5)
        private val FOR = Cue(mapOf(Kind.AMOUNT to 2.0, Kind.PRICE to 0.3), emptyMap(), 0.5)
        private val TOTAL = Cue(mapOf(Kind.AMOUNT to 3.0), mapOf(Kind.AMOUNT to 0.7), 3.0)
        private val COST = Cue(mapOf(Kind.AMOUNT to 2.0, Kind.PRICE to 1.5), emptyMap(), 0.5)
        private val VOLUME = Cue(mapOf(Kind.VOLUME to 3.0), mapOf(Kind.VOLUME to 0.5), 3.0)
        private val REFUELLED = Cue(mapOf(Kind.VOLUME to 1.0, Kind.AMOUNT to 0.3), emptyMap(), 0.0)

        /** „2 godziny”: liczba przed takim słowem nie jest żadną z tych, które się wpisuje. */
        private val QUANTITY = Cue(emptyMap(), emptyMap(), 4.0, alone = 3.0, unknown = 2.0)

        /** „Przejechałem 540 km” to nie stan licznika. */
        private val TRIP = Cue(emptyMap(), emptyMap(), 2.5, unknown = 2.0, alone = 2.5)

        private val DRIVEN = Cue(mapOf(Kind.KM to 2.0), mapOf(Kind.KM to 1.0), 2.5, unknown = 0.5, alone = 0.0)

        /** „Teraz mam 8450”: słowo, które pasuje do przebiegu, ale przy innych liczbach nie przeszkadza. */
        private val NOW = Cue(mapOf(Kind.KM to 1.0), emptyMap(), 0.0)

        /** „Poprzednio miałem 8200, teraz 8450”: liczy się druga liczba. */
        private val BEFORE = Cue(emptyMap(), emptyMap(), 1.0, unknown = 1.5, alone = 0.0)

        /** „Zostały 2 litry” to nie tyle, ile zatankowano. */
        private val REMAINING = Cue(emptyMap(), emptyMap(), 4.0, unknown = 4.0, alone = 2.5, unknownBefore = 1.0)

        /** „Rabat 12 zł” i „kawa 12 zł” nie mają pola w formularzu tankowania. */
        private val OTHER = Cue(emptyMap(), emptyMap(), 4.0, unknown = 4.0, alone = 1.5)
        private val EXTRAS = listOf("kaw", "hot", "myjni", "plyn", "napoj", "wode", "woda", "przekask", "papieros", "lody", "batonik", "zakup", "spal", "zuzy", "zasieg", "srednio", "parking", "autostrad")
        private val FUELS = listOf("benzyn", "bezolow", "etylin", "paliw", "dies", "rop", "gaz", "lpg", "naped", "verva")
        private val PLACES = setOf("na", "w", "we", "przy", "kolo", "obok", "stacja", "stacji")
        private val DAYS = SpokenDay.WEEKDAYS.keys + setOf("wczoraj", "przedwczoraj", "dzisiaj", "dzis", "rano", "wieczorem", "poludniu")

        private val PIECES = Cue(emptyMap(), emptyMap(), 2.0, alone = 2.0, unknown = 1.0)

        private val VOLUME_NAMES = setOf("ilosc", "litraz", "objetosc")
        private val QUANTITIES = listOf("godzin", "minut", "sztuk", "szt", "dni", "dzien", "dob", "miesiac", "miesiec", "tygodni", "tydzien", "komplet", "osob", "raz", "procent", "lat", "rok")
        private val CORRECTIONS = setOf("nie", "przepraszam", "znaczy", "raczej", "jednak", "tylko", "sorry")
        private val TOTALS = setOf("razem", "suma", "sumie", "sume", "lacznie", "calosc", "calosci", "ogolem", "zaplaty", "rachunek")

        fun isMileage(plain: String) = plain.startsWith("przebieg") || plain.startsWith("licznik")
        fun isTotal(plain: String) = plain in TOTALS
        /** Słowo o pieniądzach, które może stać i przy sumie, i przy jednej rzeczy. */
        fun isAmount(plain: String) = plain.startsWith("kwot") || plain.startsWith("zaplac") || plain.startsWith("faktur")
        /** Ale „z rabatem 256 zł” to już kwota. */
        fun isDiscount(plain: String) = plain == "rabat" || plain == "rabatu" || plain == "znizka" || plain == "znizki"
        fun isCorrection(plain: String) = plain in CORRECTIONS || plain.startsWith("pomyl") || plain.startsWith("popraw")
        fun isQuantity(plain: String) = QUANTITIES.any { if (it.length <= 3) plain == it else plain.startsWith(it) }
    }
}
