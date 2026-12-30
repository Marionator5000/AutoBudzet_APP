package pl.autobudzet.core

import java.util.Locale

/** Tankowanie z wypowiedzi; puste jest to, o czym nie było mowy. */
data class SpokenRefuel(
    val km: Int? = null, val priceMilli: Long? = null, val volumeMl: Long? = null, val amountGr: Long? = null, val station: String? = null,
    /** „Do pełna” albo „nie do pełna”. */
    val full: Boolean? = null,
) {
    val found: Int get() = listOfNotNull(km, priceMilli, volumeMl, amountGr, station, full).size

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
 * Rozumie zwykłe zdania, na przykład „Przebieg mam 2345, zatankowałem 46 litrów po 4,56”, w dowolnej kolejności. Gdy coś padło dwa razy, liczy się ostatnie,
 * więc pomyłkę poprawia się, mówiąc jeszcze raz.
 */
object VoiceReader {
    /** Z kilku wersji tego samego zdania bierze tę, z której wynika najwięcej, a przy remisie pierwszą, bo jest najpewniejsza. */
    fun best(versions: List<String>, score: (String) -> Int): String = versions.maxBy(score)

    fun refuel(text: String, stations: List<String> = emptyList()): SpokenRefuel {
        val full = FULL.findAll(text).lastOrNull()?.let { it.groups[1] == null && it.groups[2] == null }
        val tokens = SpokenNumbers.read(text.replace(FULL, " "))
        return values(REFUEL.read(tokens)).copy(station = station(tokens, stations), full = full)
    }

    fun expense(text: String): SpokenExpense {
        val named = named(SpokenNumbers.read(text))
        val beside = if (named.place == null) beside(named.rest) else null
        val meant = EXPENSE.read(SpokenNumbers.multiplied(named.rest.filterIndexed { i, _ -> i != beside?.house }))
        return SpokenExpense(meant.last(Kind.KM)?.let(::km), meant.last(Kind.AMOUNT)?.gr?.takeIf { it > 0 }, named.place ?: beside?.name, named.description)
    }

    /** [known] to nazwy pozycji, które już są w formularzu. */
    fun invoice(text: String, known: List<String> = emptyList()): SpokenInvoice {
        val named = named(mileageNamed(SpokenNumbers.read(text)), invoice = true)
        return InvoiceReader(known).read(SpokenNumbers.joined(SpokenNumbers.multiplied(named.rest))).copy(place = named.place)
    }

    /** W fakturze nazwą pozycji może być wszystko, więc „miałem 84320” musi najpierw stać się przebiegiem, a „przejechane 15000 km” obok przebiegu zniknąć. */
    private fun mileageNamed(tokens: List<Spoken>): List<Spoken> {
        val known = tokens.any { it is SpokenWord && SpokenKinds.isMileage(it.plain) }
        val out = mutableListOf<Spoken>()
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i++]
            val numbers = tokens.drop(i).takeWhile { it is SpokenNumber }.map { it as SpokenNumber }
            val unit = (tokens.getOrNull(i + numbers.size) as? SpokenWord)?.plain.orEmpty()
            val plain = (token as? SpokenWord)?.plain.orEmpty()
            val far = numbers.isNotEmpty() && numbers.all { it.fraction.isEmpty() } && (numbers[0].whole >= 1000 || numbers.size == 2 && numbers[1].whole in 100..999) && !SpokenNumbers.isZloty(unit)
            when {
                known && plain.startsWith("przejech") && numbers.isNotEmpty() && SpokenNumbers.isKilometre(unit) -> i += numbers.size + 1
                !known && far && (plain == "mialem" || plain == "mialam") -> out += SpokenWord("przebieg", "przebieg")
                else -> out += token
            }
        }
        return out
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
        // Liczba bez żadnego słowa obok trafia tylko tam, gdzie pasuje bez wątpliwości: do iloczynu ceny i litrów, a gdy jest duża, do przebiegu.
        // „19 litrów 6,78” też jest jasne: tyle z groszami kosztuje litr, a nie całe tankowanie
        val unnamed = meant.filter { !it.named && it.kind != Kind.NONE }
        fun fits(it: Meant) = when (it.kind) {
            Kind.KM -> it.number.whole >= 1000 && it.number.fraction.isEmpty()
            Kind.PRICE -> agrees || amount == null && volume != null && volume >= 5_000 && it.afterLitres && it.number.fraction.length == 2 && it.number.milli in 4_000..9_990
            else -> agrees
        }
        if (unnamed.any { !fits(it) }) return null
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

    /** [house]: gdzie w wypowiedzi stoi numer domu, żeby nie liczył się jako pieniądze. */
    private class Beside(val name: String, val house: Int?)

    /** Miejsce z samego zdania: „parking przy dworcu”, „myjnia na ulicy Długiej 5”. „Przy przebiegu 8450”, „przy okazji” i „koło zapasowe” to nie miejsca. */
    private fun beside(tokens: List<Spoken>): Beside? {
        for (at in tokens.indices) {
            val word = tokens[at] as? SpokenWord ?: continue
            val street = word.plain in STREET
            if (!street && (word.plain !in BESIDE || (tokens.getOrNull(at + 1) as? SpokenWord)?.plain in STREET)) continue
            val name = tokens.drop(at + 1).takeWhile { it is SpokenWord }.map { it as SpokenWord }.takeWhile { it.plain !in AFTER_PLACE && !isKeyword(it.plain) && !isUnit(it.plain) && NOT_PLACE.none(it.plain::startsWith) }
                .take(MAX_PLACE_WORDS).dropLastWhile { it.plain in EDGES }
            if (name.isEmpty() || name[0].plain in EDGES) continue
            val house = (at + 1 + name.size).takeIf { street && isHouse(tokens, it) }
            val first = if (word.plain.startsWith("ul")) "ul." else word.text.replaceFirstChar { it.titlecase(Locale.ROOT) }
            return Beside(streetNames((listOf(first) + name.map { it.text } + listOfNotNull(house?.let { (tokens[it] as SpokenNumber).whole })).joinToString(" ")), house)
        }
        return null
    }

    /** „Długa 5 25 zł” i „Długa 5 za 25 zł”: numer domu, o ile kwota padła osobno. „Długa 1 200 zł” to jednak tysiąc dwieście. */
    private fun isHouse(tokens: List<Spoken>, at: Int): Boolean {
        val run = tokens.drop(at).takeWhile { it is SpokenNumber }.map { it as SpokenNumber }
        val number = run.firstOrNull() ?: return false
        if (number.fraction.isNotEmpty() || number.whole > 300) return false
        if (run.size > 1) return number.whole >= 10 || run[1].whole !in 100..999
        return (tokens.getOrNull(at + 1) as? SpokenWord)?.let { isUnit(it.plain) } != true && tokens.indices.any { i -> i != at && tokens[i] is SpokenNumber && isMoney(tokens, i) }
    }

    private val STREET = setOf("ul", "ulica", "ulicy", "aleja", "alei", "plac", "placu")
    private val BESIDE = setOf("przy", "kolo", "obok", "naprzeciwko")
    private val AFTER_PLACE = setOf("za", "i", "a", "oraz", "na", "mam", "bo", "ale", "z", "to", "zl", "wczoraj", "przedwczoraj", "dzisiaj", "dzis", "rano", "wieczorem", "parking", "myjnia") + SpokenDay.WEEKDAYS.keys
    private val NOT_PLACE = listOf("okazj", "tym", "kasie", "zaplac", "koszt", "wydal", "dalem", "dalam", "godzin", "moim", "mojej", "stanie", "opis", "wymian", "przeglad", "odbior", "tankow", "zakup", "kupn", "napraw", "zapas", "dojazd", "felg")
    private const val MAX_PLACE_WORDS = 4

    /** Obie grupy zaprzeczają: „nie do pełna”, „nie był pełny bak”, „prawie do pełna”, „bak nie był pełny”. „Nie, jednak do pełna” już nie. */
    private val FULL = Regex(
        """(?<!\p{L})((?:nie|prawie)(?:\s+(?!(?:jednak|tylko|ale|poprawka)(?!\p{L}))\p{L}+){0,2}\s+|nie)?(?:do\s+pe[łl]n\p{L}*|na\s+full|pod\s+korek|pe[łl](?:ny|en)\s+(?:bak|zbiornik)|(?:bak|zbiornik)(?:\s+(?:był|jest|mam))?\s+(nie\s+(?:(?:był|jest)\s+)?|nie|prawie\s+)?pe[łl](?:ny|en)(?!\p{L}))""",
        RegexOption.IGNORE_CASE,
    )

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
internal fun sentence(words: List<SpokenWord>) = words.dropWhile { it.plain in EDGES }.dropLastWhile { it.plain in EDGES }.joinToString(" ") { it.text }.let(::streetNames).replaceFirstChar { it.titlecase(Locale.ROOT) }

/** Początki słów nazwy, bo „łożyska” to też łożysko, a „na Orlenie” to Orlen. Krótkie słowo musi się zgadzać w całości. */
internal fun stems(name: String): List<String> =
    name.split(' ', '-').filter { it.isNotEmpty() }.map(::plainWord).map { if (it.length >= 6) it.dropLast(2) else if (it.length >= 4) it.dropLast(1) else "$it$WHOLE" }

private const val WHOLE = '|'

internal fun startsWith(words: List<SpokenWord>, at: Int, stems: List<String>): Boolean =
    at + stems.size <= words.size && stems.indices.all { "${words[at + it].plain}$WHOLE".startsWith(stems[it]) }

/** „3Maja” z powrotem jako „3 Maja”; pisane razem nie wygląda ani na liczbę, ani na dzień. */
private fun streetNames(text: String) = text.replace(SpokenNumbers.JOINED_DATE, "$1 $2")
