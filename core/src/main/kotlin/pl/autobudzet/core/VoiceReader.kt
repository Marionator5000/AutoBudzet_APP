package pl.autobudzet.core

import java.util.Locale
import kotlin.math.abs

/** Tankowanie z wypowiedzi; puste jest to, o czym nie było mowy. */
data class SpokenRefuel(val km: Int? = null, val priceMilli: Long? = null, val volumeMl: Long? = null, val amountGr: Long? = null, val station: String? = null) {
    val found: Int get() = listOfNotNull(km, priceMilli, volumeMl, amountGr, station).size

    /** Cena razy litry daje podaną kwotę. */
    val agrees: Boolean get() = priceMilli != null && volumeMl != null && amountGr != null && RefuelCalculator.differentAmount(priceMilli, amountGr, volumeMl) == null
}

data class SpokenExpense(val km: Int? = null, val amountGr: Long? = null, val place: String? = null, val description: String? = null) {
    val found: Int get() = listOfNotNull(km, amountGr, place, description).size
}

/** Pozycja faktury. [job] jest puste, gdy nie ma jej na liście prac; [amountGr], gdy nie podano ceny. */
data class SpokenItem(val name: String, val job: ServiceJob?, val amountGr: Long?)

/** [plainGr] to kwota bez żadnej nazwy. */
data class SpokenInvoice(val km: Int? = null, val place: String? = null, val totalGr: Long? = null, val items: List<SpokenItem> = emptyList(), val plainGr: Long? = null) {
    val found: Int get() = items.size + listOfNotNull(km, place, totalGr, plainGr).size
}

/**
 * Rozumie zdania typu „2345 kilometrów przebiegu, 4,56 za litr, 46 litrów, 245 zł” w dowolnej kolejności. Gdy coś padło dwa razy, liczy się ostatnie,
 * więc pomyłkę poprawia się, mówiąc jeszcze raz.
 */
object VoiceReader {
    private enum class Kind { KM, PRICE, VOLUME, AMOUNT }

    /** Z kilku wersji tego samego zdania bierze tę, z której wynika najwięcej, a przy remisie pierwszą, bo jest najpewniejsza. */
    fun best(versions: List<String>, score: (String) -> Int): String = versions.maxBy(score)

    fun refuel(text: String, stations: List<String> = emptyList()): SpokenRefuel {
        val tokens = SpokenNumbers.read(text)
        // „za litr 4,56 litrów 46”: nie wiadomo, czy jednostki stoją przed liczbami, czy za nimi, więc wygrywa to, co daje więcej sensu
        val both = listOf(false, true).map { unitsFirst -> refuel(tokens, unitsFirst) to kinds(tokens, unitsFirst).count { it.second != null } }
        return both.maxBy { (result, named) -> (result.found + named) * 2 + if (result.agrees) 1 else 0 }.first.copy(station = station(tokens, stations))
    }

    private fun refuel(tokens: List<Spoken>, unitsFirst: Boolean): SpokenRefuel {
        var result = SpokenRefuel()
        val unknown = mutableListOf<SpokenNumber>()
        kinds(tokens, unitsFirst).forEach { (number, kind) ->
            when (kind) {
                Kind.KM -> km(number)?.let { result = result.copy(km = it) }
                Kind.PRICE -> price(number)?.let { result = result.copy(priceMilli = it) }
                Kind.VOLUME -> volume(number)?.let { result = result.copy(volumeMl = it) }
                Kind.AMOUNT -> number.gr.takeIf { it > 0 }?.let { result = result.copy(amountGr = it) }
                null -> unknown += number
            }
        }
        unknown.forEach { result = placed(it, result) }
        return result
    }

    /** Liczba bez jednostki trafia tam, gdzie pasuje bez wątpliwości: do iloczynu ceny i litrów albo, gdy jest duża, do przebiegu. */
    private fun placed(number: SpokenNumber, known: SpokenRefuel): SpokenRefuel {
        val (km, price, volume, amount) = known
        val options = listOfNotNull(
            if (amount == null && price != null && volume != null) known.copy(amountGr = number.gr) else null,
            if (volume == null && price != null && amount != null) volume(number)?.let { known.copy(volumeMl = it) } else null,
            if (price == null && volume != null && amount != null) price(number)?.let { known.copy(priceMilli = it) } else null,
        )
        options.find { it.agrees }?.let { return it }
        return if (km == null && number.fraction.isEmpty() && number.whole >= 1000) known.copy(km = km(number)) else known
    }

    fun expense(text: String): SpokenExpense {
        val tokens = SpokenNumbers.read(text)
        val named = named(tokens)
        val numbers = kinds(named.rest, unitsFirst = false)
        val km = numbers.lastOrNull { it.second == Kind.KM }?.first?.let(::km)
        // Przy wydatku liczba bez jednostki może być tylko kwotą
        val amount = (numbers.lastOrNull { it.second == Kind.AMOUNT } ?: numbers.lastOrNull { it.second == null || it.second == Kind.PRICE })?.first?.gr?.takeIf { it > 0 }
        return SpokenExpense(km, amount, named.place, named.description)
    }

    /** [known] to nazwy pozycji, które już są w formularzu. */
    fun invoice(text: String, known: List<String> = emptyList()): SpokenInvoice {
        val named = named(SpokenNumbers.read(text), stopAtJobs = true)
        var result = SpokenInvoice(place = named.place)
        val items = linkedMapOf<String, SpokenItem>()
        fun put(item: SpokenItem) { items[plainText(item.name)] = item.copy(amountGr = item.amountGr ?: items[plainText(item.name)]?.amountGr) }
        val words = mutableListOf<SpokenWord>()
        var i = 0
        val tokens = named.rest
        while (i < tokens.size) {
            when (val token = tokens[i++]) {
                is SpokenWord -> words += token
                is SpokenNumber -> {
                    val unit = (tokens.getOrNull(i) as? SpokenWord)?.plain
                    val phrase = words.filter { it.plain !in FILLERS && !SpokenNumbers.isZloty(it.plain) && !SpokenNumbers.isKilometre(it.plain) }.toList()
                    words.clear()
                    if (unit != null && SpokenNumbers.isKilometre(unit) || phrase.lastOrNull()?.plain?.let(::isMileage) == true) {
                        km(token)?.let { result = result.copy(km = it) }
                        if (unit != null && SpokenNumbers.isKilometre(unit)) i++
                        if ((tokens.getOrNull(i) as? SpokenWord)?.plain?.let(::isMileage) == true) i++
                        split(phrase.dropLastWhile { isMileage(it.plain) }, known).forEach { put(it) }
                    } else if (phrase.lastOrNull()?.plain in TOTAL) {
                        result = result.copy(totalGr = token.gr)
                        split(phrase.dropLastWhile { it.plain in TOTAL }, known).forEach { put(it) }
                    } else if (phrase.isEmpty()) {
                        result = result.copy(plainGr = token.gr)
                    } else {
                        val parts = split(phrase, known)
                        parts.dropLast(1).forEach { put(it) }
                        put(parts.last().copy(amountGr = token.gr))
                    }
                }
            }
        }
        split(words.filter { it.plain !in FILLERS && it.plain !in TOTAL && !SpokenNumbers.isZloty(it.plain) && !isMileage(it.plain) }, known).forEach { put(it) }
        return result.copy(items = items.values.toList())
    }

    /** Dzieli słowa na pozycje: znane prace i nazwy z formularza po kolei, a to, czego nie zna, w całości. */
    private fun split(words: List<SpokenWord>, known: List<String>): List<SpokenItem> {
        val out = mutableListOf<SpokenItem>()
        val own = mutableListOf<SpokenWord>()
        fun flush() { if (own.isNotEmpty()) out += SpokenItem(sentence(own), null, null); own.clear() }
        var i = 0
        while (i < words.size) {
            val (item, length) = jobAt(words, i) ?: knownAt(words, i, known) ?: (null to 0)
            if (item == null) own += words[i++] else { flush(); out += item; i += length }
        }
        flush()
        return out
    }

    private fun jobAt(words: List<SpokenWord>, at: Int): Pair<SpokenItem, Int>? =
        ServiceJobs.spoken.firstNotNullOfOrNull { (phrase, job) -> if (startsWith(words, at, phrase)) SpokenItem(job.name, job, null) to phrase.size else null }

    private fun knownAt(words: List<SpokenWord>, at: Int, known: List<String>): Pair<SpokenItem, Int>? =
        known.map { it to plainText(it).split(' ').map(::stem) }.sortedByDescending { it.second.size }.firstOrNull { startsWith(words, at, it.second) }?.let { (name, phrase) -> SpokenItem(name, null, null) to phrase.size }

    /** Porównuje początki słów, bo „klocków” to też klocki. */
    private fun startsWith(words: List<SpokenWord>, at: Int, phrase: List<String>): Boolean =
        at + phrase.size <= words.size && phrase.indices.all { words[at + it].plain.startsWith(phrase[it]) }

    /** Bez końcówki, która zmienia się przy odmianie. */
    private fun stem(word: String) = if (word.length >= 6) word.dropLast(2) else if (word.length >= 4) word.dropLast(1) else word

    private class Named(val rest: List<Spoken>, val place: String?, val description: String?)

    /** Wyjmuje to, co stoi po słowach „gdzie” i „opis”, aż do następnego hasła albo liczby z jednostką. */
    private fun named(tokens: List<Spoken>, stopAtJobs: Boolean = false): Named {
        val rest = mutableListOf<Spoken>()
        var place: String? = null
        var description: String? = null
        var i = 0
        while (i < tokens.size) {
            val plain = (tokens[i] as? SpokenWord)?.plain
            if (plain !in PLACE && plain !in DESCRIPTION) { rest += tokens[i++]; continue }
            val words = mutableListOf<SpokenWord>()
            i++
            while (i < tokens.size) {
                val word = tokens[i] as? SpokenWord ?: (tokens[i] as SpokenNumber).let { number ->
                    // „Dwie godziny” to nadal opis, a „12 zł” już nie
                    if (after(tokens.drop(i + 1).takeWhile { it is SpokenWord }.map { (it as SpokenWord).plain }).first != null || i == tokens.lastIndex && words.isNotEmpty()) null else SpokenWord(number.text, plainWord(number.text))
                } ?: break
                val stop = word.plain in PLACE || word.plain in DESCRIPTION || word.plain in TOTAL || word.plain in AMOUNT || isMileage(word.plain)
                if (stop || stopAtJobs && words.isNotEmpty() && jobAt(tokens.drop(i).takeWhile { it is SpokenWord }.map { it as SpokenWord }, 0) != null) break
                words += word
                i++
            }
            val text = sentence(words).ifEmpty { null } ?: continue
            if (plain in PLACE) place = text else description = text
        }
        return Named(rest, place, description)
    }

    /** Każda liczba z tym, co znaczy; [unitsFirst]: „litry 46”, a nie „46 litrów”. */
    private fun kinds(tokens: List<Spoken>, unitsFirst: Boolean): List<Pair<SpokenNumber, Kind?>> {
        val out = mutableListOf<Pair<SpokenNumber, Kind?>>()
        // Słowa sprzed tego miejsca należą już do wcześniejszej liczby
        var free = 0
        tokens.forEachIndexed { i, token ->
            if (token !is SpokenNumber) return@forEachIndexed
            val before = tokens.subList(free, i).takeLastWhile { it is SpokenWord }.map { (it as SpokenWord).plain }.filter { it !in FILLERS }
            val after = tokens.drop(i + 1).takeWhile { it is SpokenWord }.map { (it as SpokenWord).plain }
            val (behind, used) = after(after)
            val ahead = before(before)
            val kind = if (unitsFirst) ahead ?: behind else behind ?: ahead
            free = i + 1 + if (kind == behind) used else 0
            out += token to kind
        }
        return out
    }

    /** Znaczenie ze słów za liczbą i ile z nich do niej należy. */
    private fun after(words: List<String>): Pair<Kind?, Int> {
        val money = words.takeWhile { SpokenNumbers.isZloty(it) }.size
        val next = words.getOrNull(money) ?: return (if (money > 0) Kind.AMOUNT else null) to money
        return when {
            next == "za" && words.getOrNull(money + 1)?.let(SpokenNumbers::isLitre) == true -> Kind.PRICE to money + 2
            next == "za" && words.getOrNull(money + 1) == "jeden" && words.getOrNull(money + 2)?.let(SpokenNumbers::isLitre) == true -> Kind.PRICE to money + 3
            money > 0 && next == "litr" -> Kind.PRICE to money + 1
            money > 0 -> Kind.AMOUNT to money
            SpokenNumbers.isKilometre(next) -> Kind.KM to if (words.getOrNull(1)?.let(::isMileage) == true) 2 else 1
            isMileage(next) -> Kind.KM to 1
            SpokenNumbers.isLitre(next) -> Kind.VOLUME to if (words.getOrNull(1) in FUEL) 2 else 1
            else -> null to 0
        }
    }

    /** Znaczenie ze słów przed liczbą; decyduje najbliższe. */
    private fun before(words: List<String>): Kind? {
        words.indices.reversed().forEach { i ->
            val word = words[i]
            when {
                SpokenNumbers.isLitre(word) -> return if (words.getOrNull(i - 1) == "za") Kind.PRICE else Kind.VOLUME
                word in PRICE -> return Kind.PRICE
                isMileage(word) -> return Kind.KM
                word in VOLUME -> return Kind.VOLUME
                word in TOTAL || word in AMOUNT || word.startsWith("zaplac") -> return Kind.AMOUNT
            }
        }
        return null
    }

    private fun isMileage(plain: String) = plain.startsWith("przebieg") || plain.startsWith("licznik")

    private fun km(number: SpokenNumber): Int? = number.grouped().whole.takeIf { it in 1..9_999_999 }?.toInt()

    /** „456 za litr” to 4,56: telefon gubi czasem przecinek. */
    private fun price(number: SpokenNumber): Long? = number.milli.let { if (number.fraction.isEmpty() && number.whole in 100..1999) it / 100 else it }.takeIf { it in 1_000..20_000 }

    private fun volume(number: SpokenNumber): Long? = number.milli.let { if (number.fraction.isEmpty() && number.whole in 500..20_000) it / 100 else it }.takeIf { it in 100..<500_000 }

    private fun station(tokens: List<Spoken>, stations: List<String>): String? {
        val words = tokens.map { (it as? SpokenWord)?.plain.orEmpty() }
        val text = " " + words.joinToString(" ") + " "
        stations.filter { " ${plainText(it)} " in text }.maxByOrNull { it.length }?.let { return it }
        val at = words.indexOfLast { it in STATION }
        if (at < 0) return null
        val name = tokens.drop(at + 1).takeWhile { it is SpokenWord }.map { it as SpokenWord }.dropWhile { it.plain in FILLERS || it.plain.startsWith("benzynow") || it.plain.startsWith("paliw") }
            .takeWhile { it.plain !in TOTAL && it.plain !in AMOUNT && it.plain !in PRICE && !isMileage(it.plain) }
        return sentence(name).ifEmpty { null }
    }

    /** Pierwsza litera wielka, reszta tak, jak usłyszał telefon. */
    private fun sentence(words: List<SpokenWord>) = words.dropLastWhile { it.plain in FILLERS }.joinToString(" ") { it.text }.replaceFirstChar { it.titlecase(Locale.ROOT) }

    private fun plainText(text: String) = text.split(' ', '-').filter { it.isNotEmpty() }.joinToString(" ", transform = ::plainWord)

    private val FILLERS = setOf("i", "a", "oraz", "to", "jest", "wynosi", "wyniosla", "teraz", "dzisiaj", "mam", "bylo", "byl", "byla", "na", "w", "no", "okolo", "rowne", "potem", "jeszcze", "plus", "z", "po")
    private val TOTAL = setOf("razem", "suma", "sumie", "lacznie", "calosc", "ogolem")
    private val AMOUNT = setOf("kwota", "kwote", "koszt", "za")
    private val PRICE = setOf("cena", "cene", "cenie")
    private val VOLUME = setOf("ilosc", "zatankowane", "zatankowalem", "zatankowalam", "zatankowano", "tankowanie", "paliwa")
    private val FUEL = setOf("paliwa", "benzyny", "ropy", "gazu", "diesla")
    private val PLACE = setOf("gdzie", "miejsce", "miejscu", "warsztat", "warsztacie")
    private val DESCRIPTION = setOf("opis", "opisem")
    private val STATION = setOf("stacja", "stacji", "stacje")
}
