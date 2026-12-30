package pl.autobudzet.core

/** Kawałek wypowiedzi: słowo, liczba albo przerwa; [text] tak, jak usłyszał telefon. */
internal sealed interface Spoken {
    val text: String
}

/** [plain] jest małymi literami i bez polskich znaków. */
internal data class SpokenWord(override val text: String, val plain: String) : Spoken

/** Przecinek albo koniec zdania: liczby po obu stronach na pewno są osobne. */
internal data object SpokenBreak : Spoken {
    override val text get() = ","
}

/** Liczba. [fraction] to cyfry po przecinku; pusty tekst, gdy ich nie było. [thousands] znaczy, że na końcu padło „tysiące”, więc może być jeszcze reszta. */
internal data class SpokenNumber(val whole: Long, val fraction: String = "", override val text: String = "", val thousands: Boolean = false) : Spoken {
    /** Cyfry po przecinku, gdy ta liczba stoi zaraz za nim: „05” to nie to samo co „5”. */
    val digits: String get() = if (text.length == 2 && text[0] == '0' && whole < 10) text else "$whole"

    /** W tysięcznych. */
    val milli: Long get() = whole * 1000 + fraction.padEnd(3, '0').take(3).toLong()

    /** „84.320 km” to osiemdziesiąt cztery tysiące, a nie ułamek. */
    fun grouped(): SpokenNumber = if (fraction.length == 3) SpokenNumber(whole * 1000 + fraction.toLong()) else this

    /** W groszach; trzy cyfry po kropce to tysiące złotych. */
    val gr: Long get() = grouped().run { whole * 100 + fraction.padEnd(2, '0').take(2).toLong() }
}

/**
 * Zamienia zdanie na słowa i liczby. Telefon raz pisze „6,08”, raz „6 zł 8 gr”, a czasem „sześć zero osiem”. Dwie liczby obok siebie mogą być jedną
 * („84 320”) albo dwiema („268 44 litry”); tego tu nie wiadomo, więc [variants] oddaje wszystkie możliwości.
 */
internal object SpokenNumbers {
    fun read(text: String): List<Spoken> = certain(counted(tokens(text)))

    /** Ten sam tekst ze wszystkimi sposobami sklejenia sąsiednich liczb i oceną: im zwyklejszy zapis, tym wyższa. */
    fun variants(tokens: List<Spoken>): List<Pair<List<Spoken>, Double>> {
        var done = listOf(emptyList<Spoken>() to 0.0)
        var i = 0
        while (i < tokens.size) {
            val run = run(tokens, i)
            done = if (run.size == 1) done.map { it.first + run[0] to it.second } else {
                val ways = splits(run)
                done.flatMap { (before, score) -> ways.map { (way, more) -> before + way to score + more } }.sortedByDescending { it.second }.take(MAX_VARIANTS)
            }
            i += run.size
        }
        return done
    }

    /** Jedno, najzwyklejsze sklejenie, gdy nie ma czego porównywać. Bardzo duży jest tylko przebieg („74 480 zł” przy akumulatorze to nie 74 tysiące) i nigdy nie jest mały. */
    fun joined(tokens: List<Spoken>): List<Spoken> = variants(tokens).maxBy { (list, score) ->
        score - 3 * list.indices.count { i ->
            val number = list[i] as? SpokenNumber ?: return@count false
            val mileage = (list.getOrNull(i + 1) as? SpokenWord)?.let { isKilometre(it.plain) || it.plain == "przebiegu" } == true || (list.getOrNull(i - 1) as? SpokenWord)?.let { SpokenKinds.isMileage(it.plain) } == true
            if (mileage) number.whole < 1000 else number.whole >= 20_000 && !number.thousands
        }
    }.first

    /** Liczby stojące obok siebie, ewentualnie ze słowem „złotych” w środku: „6 złotych 15”. */
    private fun run(tokens: List<Spoken>, from: Int): List<Spoken> {
        var to = from + 1
        if (tokens[from] !is SpokenNumber) return listOf(tokens[from])
        while (tokens.getOrNull(to) is SpokenNumber || isZlotyAt(tokens, to) && (tokens.getOrNull(to + 1) as? SpokenNumber)?.let { it.fraction.isEmpty() && it.whole in 10..99 } == true) to++
        return tokens.subList(from, to)
    }

    private fun isZlotyAt(tokens: List<Spoken>, at: Int) = (tokens.getOrNull(at) as? SpokenWord)?.let { isZloty(it.plain) } == true

    private fun splits(run: List<Spoken>): List<Pair<List<Spoken>, Double>> {
        if (run.isEmpty()) return listOf(emptyList<Spoken>() to 0.0)
        val apart = splits(run.drop(1)).map { (rest, score) -> listOf(run[0]) + rest to score }
        val a = run[0] as? SpokenNumber ?: return apart
        val money = (run.getOrNull(1) as? SpokenWord)
        val b = run.getOrNull(if (money == null) 1 else 2) as? SpokenNumber ?: return apart
        val (one, score) = together(a, b, money != null) ?: return apart
        val text = listOfNotNull(a, money, b).joinToString(" ") { it.text }
        val whole = one.copy(text = text)
        // „6 złotych 15 za litr”: słowo „złotych” nadal mówi, że to pieniądze
        val ways = if (money == null) splits(listOf(whole) + run.drop(2)) else splits(run.drop(3)).map { (list, more) -> listOf(whole, money) + list to more }
        return apart + ways.map { (list, more) -> list to more + score }
    }

    /** Dwie sąsiednie liczby jako jedna, jeśli tak się mówi. */
    private fun together(a: SpokenNumber, b: SpokenNumber, money: Boolean): Pair<SpokenNumber, Double>? = when {
        a.fraction.isNotEmpty() -> null
        // „84 tysiące 320”
        a.thousands && !money && b.whole in 1..999 && !b.thousands -> SpokenNumber(a.whole + b.whole, b.fraction) to 2.0
        // „84 320”, a w „26 037” zero z przodu
        !money && a.whole in 1..999 && !a.thousands && b.fraction.length != 3 && (b.whole in 100..999 || THREE_DIGITS.matches(b.text)) -> SpokenNumber(a.whole * 1000 + b.whole, b.fraction) to 1.5
        // „6 08”, „268 13”
        b.fraction.isEmpty() && !b.thousands && b.digits.length == 2 && a.whole < 10_000 -> a.copy(fraction = b.digits, thousands = false) to if (money) 1.0 else 2.0
        else -> null
    }

    private fun tokens(text: String): List<Spoken> {
        val clean = PHRASES.fold(text.replace('\u00a0', ' ')) { all, (pattern, by) -> pattern.replace(all, by) }
        return TOKEN.findAll(clean).flatMap { match ->
            val (digits, unit) = match.destructured
            when {
                digits.isNotEmpty() -> listOfNotNull(number(digits), unit.ifEmpty { null }?.let(::word))
                match.value[0].isLetterOrDigit() -> listOf(word(match.value))
                else -> listOf(SpokenBreak)
            }
        }.toList()
    }

    private fun word(text: String) = SpokenWord(text, plainWord(text))

    /** „4:56” to też cena: telefon bierze ją czasem za godzinę. */
    private fun number(digits: String): SpokenNumber {
        val parts = digits.split(',', '.', ':')
        if (parts.size == 1) return SpokenNumber(parts[0].take(MAX_DIGITS).toLong(), text = digits)
        // W „1.640,00” ostatnia część to grosze, a wcześniejsze to tysiące
        return SpokenNumber(parts.dropLast(1).joinToString("").take(MAX_DIGITS).toLong(), parts.last(), digits)
    }

    /** Składa liczebniki: „osiemdziesiąt cztery”, a z „tysiące” mnoży. */
    private fun counted(tokens: List<Spoken>): List<Spoken> {
        val out = mutableListOf<Spoken>()
        var i = 0
        while (i < tokens.size) {
            val (number, next) = small(tokens, i) ?: if (isThousand(tokens[i])) SpokenNumber(1) to i else null to i
            if (number == null) { out += tokens[i++]; continue }
            // „5,58 tysiąc dwieście” to cena i przebieg, bo nikt nie mówi „5,58 tysiąca”
            val thousand = number.fraction.length <= 1 && isThousand(tokens.getOrNull(next))
            // „Dwa i pół tysiąca”
            val half = number.fraction.isEmpty() && isWord(tokens.getOrNull(next), "i") && isWord(tokens.getOrNull(next + 1), "pol") && isThousand(tokens.getOrNull(next + 2))
            val hundreds = number.fraction.isEmpty() && number.whole < 10 && (tokens.getOrNull(next) as? SpokenWord)?.plain in HUNDREDS
            val end = if (half) next + 3 else if (thousand || hundreds) next + 1 else next
            val text = tokens.subList(i, end).joinToString(" ") { it.text }
            // „Półtora tysiąca” to 1500, tak samo jak „1,5 tysiąca”
            out += if (half) SpokenNumber(number.whole * 1000 + 500, text = text) else if (hundreds) SpokenNumber(number.whole * 100, text = text) else if (thousand) SpokenNumber(number.milli, text = text, thousands = true) else number.copy(text = text)
            i = end
        }
        return out
    }

    private fun isWord(token: Spoken?, plain: String) = token is SpokenWord && token.plain == plain

    private fun isThousand(token: Spoken?) = token is SpokenWord && token.plain in THOUSAND

    /** Liczba mniejsza od tysiąca słowami albo dowolna cyframi, i miejsce za nią. */
    private fun small(tokens: List<Spoken>, from: Int): Pair<SpokenNumber, Int>? {
        (tokens[from] as? SpokenNumber)?.let { return it to from + 1 }
        if ((tokens[from] as? SpokenWord)?.plain == "poltora") return SpokenNumber(1, "5") to from + 1
        var sum = -1L
        var rank = 4
        var i = from
        while (i < tokens.size) {
            val value = (tokens[i] as? SpokenWord)?.plain?.let(NUMERALS::get) ?: break
            // „cztery pięćdziesiąt sześć” to dwie liczby: 4 i 56
            val next = if (value >= 100) 3 else if (value >= 10) 2 else 1
            if (next >= rank || value == 0L && sum >= 0) break
            sum = maxOf(sum, 0) + value
            // Po „naście” nie ma już jedności, a „zero” stoi samo
            rank = if (value in 10..19 || value == 0L) 0 else next
            i++
        }
        return if (sum < 0) null else SpokenNumber(sum) to i
    }

    /** Skleja to, co na pewno jest jedną liczbą: „6 przecinek 08”, „6 złotych 8 groszy”, „44 i pół”, „sześć zero osiem”. */
    private fun certain(tokens: List<Spoken>): List<Spoken> {
        val out = mutableListOf<Spoken>()
        var i = 0
        while (i < tokens.size) {
            val number = tokens[i] as? SpokenNumber
            // „50 groszy”
            if (number != null && number.fraction.isEmpty() && number.whole < 100 && (tokens.getOrNull(i + 1) as? SpokenWord)?.let { isGrosz(it.plain) } == true) {
                out += SpokenNumber(0, "${number.whole}".padStart(2, '0'), number.text)
                out += SpokenWord("zł", "zl")
                i += 2
                continue
            }
            val found = number?.takeIf { it.fraction.isEmpty() }?.let { longer(it, tokens, i + 1, (tokens.getOrNull(i - 1) as? SpokenWord)?.plain in setOf("po", "cena", "cene", "litr")) }
            if (number == null || found == null) { out += tokens[i++]; continue }
            val end = i + 1 + found.used
            out += number.copy(fraction = found.fraction, text = tokens.subList(i, end).joinToString(" ") { it.text }, thousands = false)
            found.money?.let { out += it }
            i = end
        }
        return out
    }

    private class Longer(val fraction: String, val used: Int, val money: Spoken? = null)

    /** [price]: słowo przed liczbą mówi, że to cena za litr. */
    private fun longer(number: SpokenNumber, tokens: List<Spoken>, at: Int, price: Boolean): Longer? {
        val a = tokens.getOrNull(at)
        val b = tokens.getOrNull(at + 1)
        val c = tokens.getOrNull(at + 2)
        fun Spoken?.digit() = (this as? SpokenNumber)?.takeIf { it.whole in 1..9 && it.fraction.isEmpty() }?.whole
        if (a is SpokenNumber) return if (a.whole == 0L && a.fraction.isEmpty() && a.text.length != 2 && b.digit() != null) Longer("0${b.digit()}", 2) else null
        val word = (a as? SpokenWord)?.plain ?: return null
        val groszy = (c as? SpokenWord)?.plain?.let(::isGrosz) == true
        // „6 złotych 8 za litr” i „po 6 złotych 8”, ale nie „po 6 złotych 8 litrów”
        val unit = c is SpokenWord && (isZloty(c.plain) || isLitre(c.plain) || isKilometre(c.plain))
        val perLitre = price && !unit || isWord(c, "za") && isWord(tokens.getOrNull(at + 3), "litr")
        val cents = b as? SpokenNumber
        return when {
            word == "i" && (b as? SpokenWord)?.plain == "pol" -> Longer("5", 2)
            // „44 i 1 dziesiąta litra”, a w skrócie „44 i 1 litra”
            word == "i" && b.digit() != null && c is SpokenWord && c.plain.startsWith("dziesiat") -> Longer("${b.digit()}", 3)
            word == "i" && b.digit() != null && c is SpokenWord && isLitre(c.plain) -> Longer("${b.digit()}", 2)
            cents == null || cents.fraction.isNotEmpty() -> null
            word == "i" && cents.whole in 1..99 && groszy -> Longer("${cents.whole}".padStart(2, '0'), 3)
            number.whole < 20 && isZloty(word) && b.digit() != null && perLitre -> Longer("0${b.digit()}", 2, a)
            word in COMMA -> if (cents.whole == 0L && c.digit() != null) Longer("0${c.digit()}", 3) else Longer(cents.digits, 2)
            isZloty(word) && cents.whole in 1..99 && groszy -> Longer("${cents.whole}".padStart(2, '0'), 3, a)
            else -> null
        }
    }

    /** „2 bilety po 15 zł” i „4 razy 30” to kwota za wszystko: „bilety 30 zł”. */
    fun multiplied(tokens: List<Spoken>): List<Spoken> {
        val out = mutableListOf<Spoken>()
        var i = 0
        while (i < tokens.size) {
            val pieces = pieces(tokens, i)
            if (pieces == null) { out += tokens[i++]; continue }
            val words = tokens.drop(i + 1).takeWhile { it is SpokenWord }.map { it as SpokenWord }
            val at = i + 1 + words.size
            val price = tokens.getOrNull(at) as? SpokenNumber
            if (price == null || tokens.getOrNull(at + 1) is SpokenNumber || words.size > 4 || words.lastOrNull()?.plain !in EACH || words.any { SpokenKinds.isTotal(it.plain) || SpokenKinds.isAmount(it.plain) || SpokenKinds.isMileage(it.plain) || isKilometre(it.plain) || isZloty(it.plain) }) {
                out += tokens[i++]
                continue
            }
            out += words.dropLast(1).filterNot { SpokenKinds.isQuantity(it.plain) || isLitre(it.plain) }
            val gr = price.gr * pieces
            out += SpokenNumber(gr / 100, "${gr % 100}".padStart(2, '0'), price.text)
            i = at + 1
        }
        return out
    }

    /** Liczba sztuk w miejscu [at]: mała, całkowita i nie druga część poprzedniej liczby. */
    fun pieces(tokens: List<Spoken>, at: Int): Long? =
        (tokens[at] as? SpokenNumber)?.takeIf { it.whole in 1..MAX_PIECES && it.fraction.isEmpty() && !it.thousands && (tokens.getOrNull(at - 1) !is SpokenNumber || it.whole < 10) }?.whole

    private fun isGrosz(plain: String) = plain == "gr" || plain.startsWith("grosz")
    fun isZloty(plain: String) = plain == "zl" || plain.startsWith("zlot") || plain == "pln"
    fun isLitre(plain: String) = plain == "l" || plain.startsWith("litr")
    fun isKilometre(plain: String) = plain == "km" || plain.startsWith("kilometr")

    private const val MAX_DIGITS = 12

    /** Więcej sztuk jednej rzeczy naraz się nie zdarza, a rzecz tańsza niż 20 zł tak. */
    private const val MAX_PIECES = 20L
    private val EACH = setOf("po", "razy", "x")
    private const val MAX_VARIANTS = 24

    /** Granica słowa. Zwykłe „\b” nie wszędzie uważa „ł” za literę, a wtedy „weszło 14.10” wygląda jak „o 14:10”. */
    private const val EDGE = """(?:(?<![\p{L}\d])(?=[\p{L}\d])|(?<=[\p{L}\d])(?![\p{L}\d]))"""

    private const val MONTHS = "stycznia|lutego|marca|kwietnia|maja|czerwca|lipca|sierpnia|września|października|listopada|grudnia"
    val JOINED_DATE = Regex("""(\d{1,2})($MONTHS)""", RegexOption.IGNORE_CASE)

    /** Zwroty, które zapisane po swojemu tylko by przeszkadzały. Rodzaj benzyny nie jest liczbą do wpisania. */
    private val PHRASES: List<Pair<Regex, String>> = listOf(
        """\b(benzyn\p{L}*|bezo[łl]owiow\p{L}*|etylin\p{L}*)[\s-]*(95|98|(?:5|10)(?!\s+(?:przecinek|zł|zl|za\s|litr|\d{2}\b)))(?![\d,.:])""" to " ",
        """\b(pb|e)[\s-]*(95|98|5|10)(?![\d,.:])""" to " ",
        """(zł|zl|złotych|zlotych)?\s*/\s*(litr|l)\b""" to " za litr ",
        """\bul\.""" to "ul ",
        // „Ulica 3 Maja” to nazwa, a nie dzień
        """\b(ulic[aeyę]|ul|plac|placu|alei|aleja|aleje|rondo|rondzie|osiedle|osiedlu)\s+(\d{1,2})\s+($MONTHS)\b""" to "$1 $2$3",
        // Dzień i godzina nie są liczbami do wpisania
        """\b\d{1,2}\s+($MONTHS)(\s+20\d\d)?(\s+roku)?\b""" to " , ",
        """\b(o\s+(?:[01]?\d|2[0-3])[:.][0-5]\d|godz(ina|inie|\.)\s+\d{1,2}([:.]\d{2})?)(?![\d,])""" to " , ",
        // „Dystrybutor 4”
        """\b(dystrybutor\p{L}*|stanowisk\p{L}*|numer|nr)\s+(numer\s+|nr\s+)?\d{1,2}\b(?![.,]\d)""" to " , ",
        // „268, a nie 286”
        """\ba\s+nie\s+\d[\d\s.,:]*""" to " , ",
        // „74 Ah” i „205/55 R16” opisują rzecz, więc zostają jednym słowem
        """\b(\d+)\s*(ah|mm|cm|ml|amper\p{L}*|cal|cale|cali)\b""" to "$1$2",
        """\b([1-3]\d5)\s*[/ ]\s*(\d{2})\s*/?\s*r\s*(\d{2})\b""" to "$1/$2R$3",
        """\bza\s+(jeden|1)\s+(litr\p{L}*|l)\b""" to " za litr ",
        """\bza\s+litra\b""" to " za litr ",
        """\bcen(a|ę|e|y)\s+(za\s+)?(jednego\s+|1\s+)?(litra|litr|paliwa|benzyny|ropy|gazu)\b""" to " cena ",
        """\blitr\s+po\b""" to " po ",
        """\bdo\s+pe[łl]na\b""" to " ",
        """\btys\.""" to "tys ",
        """\b(0|5|10|15|20)\s*w[\s-]*([2-6]0)\b""" to "$1W$2",
        """(zł\p{L}*|zl\p{L}*)\s+i\s+(?=\S+(\s+\S+)?\s+gr)""" to "$1 ",
    ).map { (pattern, by) -> Regex(pattern.replace("""\b""", EDGE), RegexOption.IGNORE_CASE) to by }

    /** Liczba, ewentualnie z jednostką napisaną razem („46l”), słowo albo przecinek; „5W30” to słowo. */
    private val TOKEN = Regex("""(?<![\p{L}\d])(\d+(?:[.,:]\d+)*)(km|zł|zl|gr|l)?(?![\p{L}\d]|/\d)|[\p{L}\d][\p{L}\d\-/]*|[,;.](?=\s|$)|\n""", RegexOption.IGNORE_CASE)

    /** „037” z „26 037”. */
    private val THREE_DIGITS = Regex("""\d{3}(?:[.,]\d+)?""")
    private val COMMA = setOf("przecinek", "kropka")
    private val THOUSAND = setOf("tysiac", "tysiaca", "tysiace", "tysiecy", "tysiacach", "tys")

    /** „Dwie stówy”. */
    private val HUNDREDS = setOf("stowy", "stow", "stowki", "stowek")
    private val NUMERALS: Map<String, Long> = buildMap {
        listOf("zero", "jeden", "dwa", "trzy", "cztery", "piec", "szesc", "siedem", "osiem", "dziewiec", "dziesiec", "jedenascie", "dwanascie", "trzynascie", "czternascie", "pietnascie", "szesnascie", "siedemnascie", "osiemnascie", "dziewietnascie")
            .forEachIndexed { i, name -> put(name, i.toLong()) }
        put("jedna", 1); put("jedno", 1); put("dwie", 2)
        listOf("stowa", "stowe", "stowka", "stowke").forEach { put(it, 100) }
        listOf("dwadziescia", "trzydziesci", "czterdziesci", "piecdziesiat", "szescdziesiat", "siedemdziesiat", "osiemdziesiat", "dziewiecdziesiat").forEachIndexed { i, name -> put(name, (i + 2) * 10L) }
        listOf("sto", "dwiescie", "trzysta", "czterysta", "piecset", "szescset", "siedemset", "osiemset", "dziewiecset").forEachIndexed { i, name -> put(name, (i + 1) * 100L) }
    }
}

private val MARKS = Regex("""\p{M}""")

internal fun plainWord(text: String): String = java.text.Normalizer.normalize(text.lowercase().replace('ł', 'l'), java.text.Normalizer.Form.NFD).replace(MARKS, "")
