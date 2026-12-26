package pl.autobudzet.core

/** Kawałek wypowiedzi: słowo albo liczba; [text] tak, jak usłyszał telefon. */
internal sealed interface Spoken {
    val text: String
}

/** [plain] jest małymi literami i bez polskich znaków. */
internal data class SpokenWord(override val text: String, val plain: String) : Spoken

/** Liczba po złożeniu z kilku słów. [fraction] to cyfry po przecinku; pusty tekst, gdy ich nie było. */
internal data class SpokenNumber(val whole: Long, val fraction: String = "", override val text: String = "") : Spoken {
    /** Cyfry po przecinku, gdy ta liczba stoi zaraz za nim: „05” to nie to samo co „5”. */
    val digits: String get() = if (text.length == 2 && text[0] == '0' && whole < 10) text else "$whole"

    /** W tysięcznych. */
    val milli: Long get() = whole * 1000 + fraction.padEnd(3, '0').take(3).toLong()

    /** „84.320 km” to osiemdziesiąt cztery tysiące, a nie ułamek. */
    fun grouped(): SpokenNumber = if (fraction.length == 3) SpokenNumber(whole * 1000 + fraction.toLong()) else this

    /** W groszach; trzy cyfry po kropce to tysiące złotych. */
    val gr: Long get() = grouped().run { whole * 100 + fraction.padEnd(2, '0').take(2).toLong() }
}

/** Zamienia zdanie na słowa i liczby. Telefon raz pisze „6,08”, raz „6 zł 8 gr”, a czasem „sześć zero osiem”. */
internal object SpokenNumbers {
    fun read(text: String): List<Spoken> = joined(counted(tokens(text)))

    private fun tokens(text: String): List<Spoken> {
        val clean = PER_LITRE.replace(text, " za litr ").replace('\u00a0', ' ')
        return TOKEN.findAll(clean).flatMap { match ->
            val (digits, unit) = match.destructured
            if (digits.isEmpty()) listOf(word(match.value)) else listOfNotNull(number(digits), unit.ifEmpty { null }?.let(::word))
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

    /** Składa liczebniki: „osiemdziesiąt cztery tysiące trzysta dwadzieścia”. */
    private fun counted(tokens: List<Spoken>): List<Spoken> {
        val out = mutableListOf<Spoken>()
        var i = 0
        while (i < tokens.size) {
            val (number, next) = count(tokens, i) ?: (null to i)
            if (number == null) out += tokens[i++] else { out += number.copy(text = tokens.subList(i, next).joinToString(" ") { it.text }); i = next }
        }
        return out
    }

    /** Liczba od miejsca [from] i miejsce za nią; null, gdy nie zaczyna się tam liczba. */
    private fun count(tokens: List<Spoken>, from: Int): Pair<SpokenNumber, Int>? {
        val (first, afterFirst) = small(tokens, from) ?: return (if (isThousand(tokens.getOrNull(from))) SpokenNumber(1) to from else null)?.let { thousands(tokens, it.first, from) }
        return if (first.fraction.isEmpty() && isThousand(tokens.getOrNull(afterFirst))) thousands(tokens, first, afterFirst) else first to afterFirst
    }

    /** [at] wskazuje na słowo „tysiące”; za nim może być jeszcze reszta mniejsza od tysiąca, ale nie litry. */
    private fun thousands(tokens: List<Spoken>, count: SpokenNumber, at: Int): Pair<SpokenNumber, Int> {
        val rest = small(tokens, at + 1)?.takeIf { (number, next) -> number.whole in 1..999 && !((tokens.getOrNull(next) as? SpokenWord)?.plain ?: "").let(::isLitre) }
        return if (rest == null) SpokenNumber(count.whole * 1000) to at + 1 else SpokenNumber(count.whole * 1000 + rest.first.whole, rest.first.fraction) to rest.second
    }

    private fun isThousand(token: Spoken?) = token is SpokenWord && token.plain in THOUSAND

    /** Liczba mniejsza od tysiąca słowami albo dowolna cyframi. */
    private fun small(tokens: List<Spoken>, from: Int): Pair<SpokenNumber, Int>? {
        (tokens.getOrNull(from) as? SpokenNumber)?.let { return it to from + 1 }
        var sum = -1L
        var rank = 4
        var i = from
        while (i < tokens.size) {
            val value = (tokens[i] as? SpokenWord)?.plain?.let(NUMERALS::get) ?: break
            // „cztery pięćdziesiąt sześć” to dwie liczby: 4 i 56
            val next = if (value >= 100) 3 else if (value in 20..99) 2 else if (value >= 10) 2 else 1
            if (next >= rank || value == 0L && sum >= 0) break
            sum = maxOf(sum, 0) + value
            // Po „naście” nie ma już jedności, a „zero” stoi samo
            rank = if (value in 10..19 || value == 0L) 0 else next
            i++
        }
        return if (sum < 0) null else SpokenNumber(sum) to i
    }

    /** Skleja to, co jest jedną liczbą, choć padło w kilku częściach. */
    private fun joined(tokens: List<Spoken>): List<Spoken> {
        val out = mutableListOf<Spoken>()
        var i = 0
        while (i < tokens.size) {
            val first = tokens[i]
            if (first !is SpokenNumber) { out += first; i++; continue }
            var number: SpokenNumber = first
            var zlotys: Spoken? = null
            var next = i + 1
            while (number.fraction.isEmpty()) {
                val (joined, used, money) = longer(number, tokens, next) ?: break
                number = joined
                next += used
                zlotys = money
            }
            out += number.copy(text = tokens.subList(i, next).joinToString(" ") { it.text })
            // „6 złotych 8 groszy za litr”: słowo „złotych” nadal mówi, że to pieniądze
            zlotys?.let { out += it }
            i = next
        }
        return out
    }

    /** Liczba [number] przedłużona o to, co stoi od miejsca [at], ile słów to zajęło i słowo „złotych”, jeśli wśród nich było. */
    private fun longer(number: SpokenNumber, tokens: List<Spoken>, at: Int): Triple<SpokenNumber, Int, Spoken?>? {
        val a = tokens.getOrNull(at) ?: return null
        val b = tokens.getOrNull(at + 1)
        val c = tokens.getOrNull(at + 2)
        fun with(fraction: String, used: Int, money: Spoken? = null) = Triple(number.copy(fraction = fraction), used, money)
        if (a is SpokenNumber) return when {
            // „84 320”; tak samo wyglądałoby „46 245”, ale przy litrach i kwocie padają jednostki
            (a.whole in 100..999 || THREE_DIGITS.matches(a.text)) && number.whole in 1..999 && a.fraction.length != 3 -> Triple(SpokenNumber(number.whole * 1000 + a.whole, a.fraction), 1, null)
            a.fraction.isNotEmpty() || number.whole >= 10_000 -> null
            // „6 08”, a słowami „sześć zero osiem”
            a.digits.length == 2 -> with(a.digits, 1)
            a.whole == 0L && b is SpokenNumber && b.whole in 1..9 && b.fraction.isEmpty() -> with("0${b.whole}", 2)
            else -> null
        }
        val word = (a as SpokenWord).plain
        if (b is SpokenNumber && b.fraction.isEmpty()) {
            if (word in COMMA) return if (b.whole == 0L && c is SpokenNumber && c.whole in 1..9) with("0${c.whole}", 3) else with(b.digits, 2)
            if (isZloty(word) && b.whole in 1..99) {
                if (c is SpokenWord && (c.plain == "gr" || c.plain.startsWith("grosz"))) return with("${b.whole}".padStart(2, '0'), 3, a)
                // Bez słowa „groszy” tylko wtedy, gdy liczba na tym się kończy i nie ma innej jednostki
                val goesOn = c is SpokenNumber || c is SpokenWord && (isUnit(c.plain) || c.plain in COMMA || c.plain == "i" && (tokens.getOrNull(at + 3) as? SpokenWord)?.plain == "pol")
                if (b.whole >= 10 && !goesOn) return with("${b.whole}", 2, a)
            }
        }
        return if (word == "i" && b is SpokenWord && b.plain == "pol") with("5", 2) else null
    }

    fun isZloty(plain: String) = plain == "zl" || plain.startsWith("zlot") || plain == "pln"
    fun isLitre(plain: String) = plain == "l" || plain.startsWith("litr")
    fun isKilometre(plain: String) = plain == "km" || plain.startsWith("kilometr")
    private fun isUnit(plain: String) = isZloty(plain) || isLitre(plain) || isKilometre(plain) || plain == "za"

    private const val MAX_DIGITS = 12
    private val PER_LITRE = Regex("""\s*(zł|zl|złotych)?\s*/\s*(litr|l)\b""", RegexOption.IGNORE_CASE)

    /** Liczba, ewentualnie z jednostką napisaną razem („46l”), albo słowo; „5W30” to słowo. */
    private val TOKEN = Regex("""(?<![\p{L}\d])(\d+(?:[.,:]\d+)*)(km|zł|zl|gr|l)?(?![\p{L}\d])|[\p{L}\d][\p{L}\d\-]*""", RegexOption.IGNORE_CASE)
    /** „037” z „26 037”. */
    private val THREE_DIGITS = Regex("""\d{3}(?:[.,]\d+)?""")
    private val COMMA = setOf("przecinek", "kropka")
    private val THOUSAND = setOf("tysiac", "tysiace", "tysiecy", "tys")
    private val NUMERALS: Map<String, Long> = buildMap {
        listOf("zero", "jeden", "dwa", "trzy", "cztery", "piec", "szesc", "siedem", "osiem", "dziewiec", "dziesiec", "jedenascie", "dwanascie", "trzynascie", "czternascie", "pietnascie", "szesnascie", "siedemnascie", "osiemnascie", "dziewietnascie")
            .forEachIndexed { i, name -> put(name, i.toLong()) }
        put("jedna", 1); put("jedno", 1); put("dwie", 2)
        listOf("dwadziescia", "trzydziesci", "czterdziesci", "piecdziesiat", "szescdziesiat", "siedemdziesiat", "osiemdziesiat", "dziewiecdziesiat").forEachIndexed { i, name -> put(name, (i + 2) * 10L) }
        listOf("sto", "dwiescie", "trzysta", "czterysta", "piecset", "szescset", "siedemset", "osiemset", "dziewiecset").forEachIndexed { i, name -> put(name, (i + 1) * 100L) }
    }
}

private val MARKS = Regex("""\p{M}""")

internal fun plainWord(text: String): String = java.text.Normalizer.normalize(text.lowercase().replace('ł', 'l'), java.text.Normalizer.Form.NFD).replace(MARKS, "")
