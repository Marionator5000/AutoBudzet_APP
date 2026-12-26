package pl.autobudzet.core

import java.util.Locale

/** Tankowanie z wypowiedzi; puste jest to, o czym nie było mowy. */
data class SpokenRefuel(val km: Int? = null, val priceMilli: Long? = null, val volumeMl: Long? = null, val amountGr: Long? = null, val station: String? = null) {
    val found: Int get() = listOfNotNull(km, priceMilli, volumeMl, amountGr, station).size

    /** Cena razy litry daje podaną kwotę. */
    val agrees: Boolean get() = priceMilli != null && volumeMl != null && amountGr != null && RefuelCalculator.differentAmount(priceMilli, amountGr, volumeMl) == null
}

data class SpokenExpense(val km: Int? = null, val amountGr: Long? = null, val place: String? = null, val description: String? = null) {
    val found: Int get() = listOfNotNull(km, amountGr, place, description).size
}

/** Pozycja faktury. [job] to znana praca, do której kategorii trafia koszt; [name] mówi czasem więcej: „Klocki przednie”. [amountGr] jest puste, gdy nie podano ceny. */
data class SpokenItem(val name: String, val job: ServiceJob?, val amountGr: Long?)

/** [plainGr] to kwota bez żadnej nazwy, gdy żadna pozycja nie ma ceny. */
data class SpokenInvoice(val km: Int? = null, val place: String? = null, val totalGr: Long? = null, val items: List<SpokenItem> = emptyList(), val plainGr: Long? = null) {
    val found: Int get() = items.size + listOfNotNull(km, place, totalGr, plainGr).size
}

/**
 * Rozumie zdania typu „2345 kilometrów przebiegu, 4,56 za litr, 46 litrów, 245 zł” w dowolnej kolejności. Gdy coś padło dwa razy, liczy się ostatnie,
 * więc pomyłkę poprawia się, mówiąc jeszcze raz.
 */
object VoiceReader {
    /** Z kilku wersji tego samego zdania bierze tę, z której wynika najwięcej, a przy remisie pierwszą, bo jest najpewniejsza. */
    fun best(versions: List<String>, score: (String) -> Int): String = versions.maxBy(score)

    fun refuel(text: String, stations: List<String> = emptyList()): SpokenRefuel {
        val tokens = SpokenNumbers.read(text)
        return values(REFUEL.read(tokens)).copy(station = station(tokens, stations))
    }

    fun expense(text: String): SpokenExpense {
        val named = named(SpokenNumbers.read(text))
        val meant = EXPENSE.read(SpokenNumbers.multiplied(named.rest))
        return SpokenExpense(meant.last(Kind.KM)?.let(::km), meant.last(Kind.AMOUNT)?.gr?.takeIf { it > 0 }, named.place, named.description)
    }

    /** [known] to nazwy pozycji, które już są w formularzu. */
    fun invoice(text: String, known: List<String> = emptyList()): SpokenInvoice {
        val named = named(SpokenNumbers.read(text), invoice = true)
        return InvoiceReader(known).read(SpokenNumbers.joined(SpokenNumbers.multiplied(named.rest))).copy(place = named.place)
    }

    /** Ostatnia liczba o tym znaczeniu; ta bez żadnego słowa obok nie poprawia tej, przy której ono padło. */
    private fun List<Meant>.last(kind: Kind): SpokenNumber? = (lastOrNull { it.kind == kind && it.named } ?: lastOrNull { it.kind == kind })?.number

    private fun values(meant: List<Meant>) = SpokenRefuel(meant.last(Kind.KM)?.let(::km), meant.last(Kind.PRICE)?.let(::price), meant.last(Kind.VOLUME)?.let(::volume), meant.last(Kind.AMOUNT)?.gr?.takeIf { it > 0 })

    private val REFUEL = SpokenKinds(Kind.entries, ::refuelSense)
    private val EXPENSE = SpokenKinds(listOf(Kind.KM, Kind.AMOUNT, Kind.NONE), ::expenseSense)

    /** Czy takie tankowanie jest możliwe; null, gdy na pewno nie. */
    private fun refuelSense(meant: List<Meant>): Double? {
        var score = repeated(meant)
        meant.forEach { (number, kind, _) ->
            score -= when (kind) {
                Kind.KM -> unlikely(number)
                Kind.PRICE -> { val milli = price(number) ?: return null; (if (milli !in 2_000..12_000) 1.0 else 0.0) + (if (milli % 1000 == 0L) 0.5 else 0.0) + if (milli != number.milli) 3 else 0 }
                Kind.VOLUME -> { val ml = volume(number) ?: return null; (if (ml !in 1_000..90_000) 1.5 else 0.0) + (if (ml != number.milli) 2 else 0) + if (isFuel(number)) 4 else 0 }
                // „Taniej o 20 groszy” to nie kwota za tankowanie
                Kind.AMOUNT -> if (number.gr < 100) return null else if (number.gr > 300_000) 3.0 else if (number.gr < 500) 1.0 else 0.0
                Kind.NONE -> 2.0
            }
        }
        val (_, price, volume, amount) = values(meant)
        val agrees = values(meant).agrees
        // Liczba bez żadnego słowa obok trafia tylko tam, gdzie pasuje bez wątpliwości: do iloczynu ceny i litrów albo, gdy jest duża, do przebiegu
        val unnamed = meant.filter { !it.named && it.kind != Kind.NONE }
        if (unnamed.any { if (it.kind == Kind.KM) it.number.whole < 1000 || it.number.fraction.isNotEmpty() else !agrees }) return null
        score -= unnamed.size * 0.5
        val litre = if (volume != null && amount != null) amount * 10_000.0 / volume else null
        return score + when {
            // Mniej niż za słowo obok: iloczyn czasem zgadza się przypadkiem
            agrees -> 1.0
            price != null && litre != null -> if (litre / price in 0.6..1.7) 0.0 else -2.5
            litre != null && litre !in 2_000.0..15_000.0 -> -3.0
            price != null && amount != null && amount * 10.0 / price !in 0.5..200.0 -> -3.0
            else -> 0.0
        }
    }

    private fun expenseSense(meant: List<Meant>): Double {
        val unnamed = meant.count { !it.named && it.kind != Kind.NONE }
        val nothing = if (meant.isNotEmpty() && meant.none { it.kind == Kind.AMOUNT }) 3.0 else 0.0
        return repeated(meant) - nothing - unnamed * 0.5 - meant.sumOf { (number, kind, named) -> when (kind) { Kind.KM -> unlikely(number) + if (named) 0 else 3; Kind.NONE -> 2.0; else -> 0.0 } }
    }

    private fun repeated(meant: List<Meant>) = -2.0 * meant.filter { it.kind != Kind.NONE }.run { size - distinctBy { it.kind }.size }

    /** „Zatankowałem 95 40 litrów”: 95 to rodzaj benzyny, a nie początek litrów. */
    private fun isFuel(number: SpokenNumber) = number.whole in setOf(95L, 98L, 100L) && ' ' in number.text

    /** Przebieg z groszami albo poniżej tysiąca to zwykle inna liczba. */
    private fun unlikely(number: SpokenNumber) = if (number.grouped().fraction.isNotEmpty()) 4.0 else if (number.grouped().whole < 1000) 2.0 else 0.0

    internal fun km(number: SpokenNumber): Int? = number.grouped().whole.takeIf { it in 1..9_999_999 }?.toInt()

    /** „456 za litr” to 4,56: telefon gubi czasem przecinek. */
    private fun price(number: SpokenNumber): Long? = number.milli.let { if (number.fraction.isEmpty() && number.whole in 100..1999) it / 100 else it }.takeIf { it in 1_000..20_000 }

    private fun volume(number: SpokenNumber): Long? = number.milli.let { if (number.fraction.isEmpty() && number.whole in 500..20_000) it / 100 else it }.takeIf { it in 100..<500_000 }

    private class Named(val rest: List<Spoken>, val place: String?, val description: String?)

    /**
     * Wyjmuje to, co stoi po słowach „gdzie” i „opis”, aż do przecinka, następnego hasła albo liczby z jednostką. Na fakturze ([invoice]) miejsce kończy się
     * też tam, gdzie zaczyna się znana praca, a opis jest po prostu nazwą pozycji.
     */
    private fun named(tokens: List<Spoken>, invoice: Boolean = false): Named {
        val rest = mutableListOf<Spoken>()
        var place: String? = null
        var description: String? = null
        var i = 0
        while (i < tokens.size) {
            val plain = (tokens[i] as? SpokenWord)?.plain
            if (plain !in PLACE && (invoice || plain !in DESCRIPTION)) { rest += tokens[i++]; continue }
            val words = mutableListOf<SpokenWord>()
            i++
            while (i < tokens.size) {
                val word = when (val token = tokens[i]) {
                    is SpokenWord -> if (isKeyword(token.plain) || invoice && token.plain.startsWith("wymieni") || invoice && words.isNotEmpty() && ServiceJobs.at(tokens.drop(i).takeWhile { it is SpokenWord }.map { it as SpokenWord }, 0) != null) null else token
                    // „Dwie godziny” to nadal opis, a „12 zł” już nie
                    is SpokenNumber -> if (isPartOfName(tokens, i, words.isNotEmpty())) SpokenWord(token.text, plainWord(token.text)) else null
                    SpokenBreak -> if (words.isEmpty()) { i++; continue } else null
                } ?: break
                words += word
                i++
            }
            val text = sentence(words).ifEmpty { null } ?: continue
            if (plain in PLACE) place = text else description = text
        }
        return Named(rest, place, description)
    }

    /** Czy liczba w miejscu [at] należy do opisu albo adresu: „Lipowa 12”, „dwie godziny”. */
    private fun isPartOfName(tokens: List<Spoken>, at: Int, afterName: Boolean): Boolean {
        val number = tokens[at] as SpokenNumber
        val run = tokens.drop(at).takeWhile { it is SpokenNumber }.map { it as SpokenNumber }
        val next = tokens.getOrNull(at + run.size)
        val unit = next is SpokenWord && (SpokenNumbers.isZloty(next.plain) || SpokenNumbers.isKilometre(next.plain))
        if (next is SpokenWord && !unit && !isKeyword(next.plain)) return true
        if (!afterName || number.fraction.isNotEmpty() || number.whole > 300) return false
        // „Lipowa 12 160 zł” to nie 12 tysięcy
        if (unit) return run.size == 2 && SpokenNumbers.isZloty((next as SpokenWord).plain) && number.whole >= 10 && run[1].whole in 100..999
        // Ostatnia liczba jest numerem domu, gdy kwota padła gdzie indziej
        return run.size == 1 && tokens.indices.any { i -> i != at && tokens[i] is SpokenNumber && isMoney(tokens, i) }
    }

    private fun isMoney(tokens: List<Spoken>, at: Int): Boolean {
        val after = (tokens.getOrNull(at + 1) as? SpokenWord)?.plain
        val before = (tokens.getOrNull(at - 1) as? SpokenWord)?.plain
        return after != null && SpokenNumbers.isZloty(after) || before != null && (before == "za" || SpokenKinds.isTotal(before) || SpokenKinds.isAmount(before))
    }

    private fun isKeyword(plain: String) = plain in PLACE || plain in DESCRIPTION || SpokenKinds.isTotal(plain) || SpokenKinds.isAmount(plain) || plain == "za" || SpokenKinds.isMileage(plain)
    private fun isUnit(plain: String) = SpokenNumbers.isZloty(plain) || SpokenNumbers.isKilometre(plain) || SpokenNumbers.isLitre(plain)

    private fun station(tokens: List<Spoken>, stations: List<String>): String? {
        val words = tokens.map { it as? SpokenWord ?: SpokenWord(it.text, "") }
        stations.sortedByDescending { it.length }.find { name -> stems(name).let { stems -> words.indices.any { startsWith(words, it, stems) } } }?.let { return it }
        val at = words.indexOfLast { it.plain in STATION }
        if (at < 0) return null
        val name = tokens.drop(at + 1).takeWhile { it is SpokenWord }.map { it as SpokenWord }.dropWhile { it.plain in EDGES || it.plain.startsWith("benzynow") || it.plain.startsWith("paliw") }
            .takeWhile { word -> !isKeyword(word.plain) && !isUnit(word.plain) && !word.plain.startsWith("cen") && NOT_STATION.none(word.plain::startsWith) }
        return sentence(name).ifEmpty { null }
    }

    private val PLACE = setOf("gdzie", "miejsce", "miejscu", "warsztat", "warsztacie", "warsztatu")
    private val DESCRIPTION = setOf("opis", "opisem")
    private val STATION = setOf("stacja", "stacji", "stacje")
    private val NOT_STATION = listOf("zatank", "tankow", "ilosc", "koszt", "wysz", "bylo", "bylem", "bylam", "kupi", "wla", "nala")
}

/** Słowa, które na brzegu nazwy nic nie znaczą. */
internal val EDGES = setOf("i", "a", "oraz", "to", "jest", "wynosi", "wyniosla", "teraz", "dzisiaj", "mam", "bylo", "byl", "byla", "byly", "na", "w", "no", "okolo", "rowne", "potem", "jeszcze", "plus", "z", "ze", "po", "za", "do", "od", "dnia", "tym", "stan", "nie", "przepraszam", "znaczy", "raczej", "jednak", "tylko", "sorry", "poprawka", "pomylka")

/** Pierwsza litera wielka, reszta tak, jak usłyszał telefon. */
internal fun sentence(words: List<SpokenWord>) = words.dropWhile { it.plain in EDGES }.dropLastWhile { it.plain in EDGES }.joinToString(" ") { it.text }.replaceFirstChar { it.titlecase(Locale.ROOT) }

/** Początki słów nazwy, bo „łożyska” to też łożysko, a „na Orlenie” to Orlen. Krótkie słowo musi się zgadzać w całości. */
internal fun stems(name: String): List<String> =
    name.split(' ', '-').filter { it.isNotEmpty() }.map(::plainWord).map { if (it.length >= 6) it.dropLast(2) else if (it.length >= 4) it.dropLast(1) else "$it$WHOLE" }

private const val WHOLE = '|'

internal fun startsWith(words: List<SpokenWord>, at: Int, stems: List<String>): Boolean =
    at + stems.size <= words.size && stems.indices.all { "${words[at + it].plain}$WHOLE".startsWith(stems[it]) }
