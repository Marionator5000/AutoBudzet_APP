package pl.autobudzet.core

/** Dyktowana faktura: „olej 180, klocki przednie 320, robocizna, razem 1640”. [known] to nazwy, które już są w formularzu. */
internal class InvoiceReader(private val known: List<String>) {
    private var result = SpokenInvoice()
    private val items = linkedMapOf<String, SpokenItem>()

    /** Słowa i przecinki od ostatniej kwoty. */
    private val phrase = mutableListOf<Spoken>()

    /** Poprawia ostatnio powiedzianą liczbę: „klocki 320, przepraszam, 340”. */
    private var correct: ((SpokenNumber) -> Unit)? = null

    fun read(spoken: List<Spoken>): SpokenInvoice {
        val tokens = ordered(spoken)
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i++]
            if (token !is SpokenNumber) { phrase += token; continue }
            val next = plain(tokens, i)
            val money = next != null && SpokenNumbers.isZloty(next)
            val last = words(phrase).lastOrNull { it.plain !in EDGES }?.plain
            // Nazwa i jej cena są dalej, więc to liczba sztuk
            val pieces = !money && SpokenNumbers.pieces(tokens, i - 1) != null && isNameThenPrice(tokens, i)
            when {
                isKilometres(next) || !money && last != null && SpokenKinds.isMileage(last) -> {
                    km(token)
                    while (isKilometres(plain(tokens, i))) i++
                    split(phrase).forEach { put(it) }
                    phrase.clear()
                }
                isTotalAfter(tokens, i - 1) -> {
                    split(phrase).forEach { put(it) }
                    total(token)
                    while (plain(tokens, i)?.let { SpokenNumbers.isZloty(it) || SpokenKinds.isTotal(it) } == true) i++
                    phrase.clear()
                }
                // „Robocizna 2 godziny”, „olej 5 litrów”
                next != null && !money && (SpokenKinds.isQuantity(next) || SpokenNumbers.isLitre(next)) -> i++
                // „4 świece 120 zł”, „wymiana 4 opon 160”
                pieces && (split(phrase).isEmpty() && last == null || next!!.startsWith("opon") || next in WHEELS) -> Unit
                // „Akumulator 74 480 zł”: pierwsza liczba go tylko opisuje
                !money && last != null && tokens.getOrNull(i) is SpokenNumber && !isTotalAfter(tokens, i) && plain(tokens, i + 1)?.let(SpokenNumbers::isZloty) == true -> Unit
                else -> { price(token); phrase.clear() }
            }
        }
        split(phrase).forEach { put(it) }
        // Kwota bez nazwy obok pozycji z cenami nie wiadomo, czego dotyczy
        return result.copy(items = items.values.toList(), plainGr = result.plainGr.takeIf { items.values.all { it.amountGr == null } })
    }

    private fun plain(tokens: List<Spoken>, at: Int) = (tokens.getOrNull(at) as? SpokenWord)?.plain
    private fun isKilometres(plain: String?) = plain != null && (SpokenNumbers.isKilometre(plain) || plain == "przebiegu")

    private fun km(number: SpokenNumber) {
        VoiceReader.km(number)?.let { result = result.copy(km = it) }
        correct = ::km
    }

    private fun total(number: SpokenNumber) {
        result = result.copy(totalGr = number.gr)
        correct = ::total
    }

    private fun price(number: SpokenNumber) {
        val spoken = words(phrase).filter { !SpokenNumbers.isZloty(it.plain) }
        if (spoken.any { SpokenKinds.isCorrection(it.plain) } && spoken.all { it.plain in EDGES || SpokenKinds.isCorrection(it.plain) }) correct?.let { return it(number) }
        val at = spoken.indexOfLast { SpokenKinds.isTotal(it.plain) }
        val rest = spoken.drop(at + 1).dropWhile { isEdge(it.plain) && it.plain !in WITH }
        val with = rest.firstOrNull()?.plain in WITH
        if (at >= 0 && (with || rest.isEmpty())) {
            split(phrase.takeWhile { it !== spoken[at] }).forEach { put(it) }
            // „Razem z robocizną 700”: jest na fakturze, tylko bez osobnej ceny
            split(rest).filter { it.job != null }.forEach { put(it) }
            return total(number)
        }
        val parts = split(phrase)
        if (parts.size != 1 && spoken.takeLastWhile { isEdge(it.plain) }.any { SpokenKinds.isAmount(it.plain) }) {
            parts.forEach { put(it) }
            return total(number)
        }
        parts.dropLast(1).forEach { put(it) }
        if (parts.isEmpty()) result = result.copy(plainGr = number.gr) else put(parts.last(), number)
    }

    private fun put(item: SpokenItem, price: SpokenNumber? = null) {
        // Rabatu nie da się wpisać jako pozycji, bo powiększyłby sumę
        if (SpokenKinds.isDiscount(plainWord(item.name.substringBefore(' ')))) return
        val key = plainWord(item.name)
        items[key] = item.copy(amountGr = price?.gr ?: items[key]?.amountGr)
        if (price != null) correct = { put(item, it) }
    }

    private fun isNameThenPrice(tokens: List<Spoken>, from: Int): Boolean {
        val after = tokens.drop(from).filter { it !is SpokenBreak }
        val name = after.takeWhile { it is SpokenWord }.map { (it as SpokenWord).plain }
        return name.any { !isEdge(it) } && name.none { SpokenKinds.isTotal(it) || SpokenKinds.isAmount(it) || SpokenKinds.isMileage(it) } && after.size > name.size
    }

    /** „500 zł razem”, ale nie „olej 180, razem 500”. */
    private fun isTotalAfter(tokens: List<Spoken>, at: Int): Boolean {
        val after = tokens.drop(at + 1).dropWhile { it is SpokenWord && SpokenNumbers.isZloty(it.plain) }
        return (after.firstOrNull() as? SpokenWord)?.let { SpokenKinds.isTotal(it.plain) } == true && after.drop(1).dropWhile { it is SpokenWord }.isEmpty()
    }

    /** Zamienia „180 zł za olej, 320 zł za klocki” na „olej 180, klocki 320”; suma i przebieg zostają na swoim miejscu. */
    private fun ordered(tokens: List<Spoken>): List<Spoken> {
        fun isOther(at: Int) = when (val token = tokens[at]) {
            is SpokenWord -> SpokenKinds.isTotal(token.plain) || SpokenKinds.isAmount(token.plain) || SpokenKinds.isMileage(token.plain)
            is SpokenNumber -> isKilometres(plain(tokens, at + 1)) || isTotalAfter(tokens, at)
            SpokenBreak -> false
        }
        val from = tokens.indices.find(::isOther) ?: return turned(tokens)
        var to = (from until tokens.size).find { tokens[it] is SpokenNumber }?.plus(1) ?: tokens.size
        while (plain(tokens, to)?.let { SpokenNumbers.isZloty(it) || isKilometres(it) } == true) to++
        return turned(tokens.take(from)) + tokens.subList(from, to) + ordered(tokens.drop(to))
    }

    /** Kwoty stoją przed nazwami, gdy zaczyna się od kwoty, kończy nazwą i jest ich po równo. */
    private fun turned(tokens: List<Spoken>): List<Spoken> {
        val spoken = tokens.filter { it !is SpokenBreak }
        val first = spoken.firstOrNull() as? SpokenNumber ?: return tokens
        val names = mutableListOf<MutableList<SpokenWord>>()
        spoken.forEach { if (it is SpokenWord) names.last() += it else names += mutableListOf<SpokenWord>() }
        val money = plain(spoken, 1)?.let(SpokenNumbers::isZloty) == true
        // „4 świece 120, klocki”: mała liczba bez „zł” to sztuki
        val prices = (money || first.whole > 20) && names.all { name -> name.any { !isEdge(it.plain) } && name.none { SpokenKinds.isQuantity(it.plain) || SpokenKinds.isCorrection(it.plain) } }
        // „320 zł olej i klocki” to jedna kwota za wszystko
        if (!prices || names.size == 1 && split(names[0]).size != 1) return tokens
        return spoken.filterIsInstance<SpokenNumber>().zip(names).flatMap { (number, name) -> name.filter { !SpokenNumbers.isZloty(it.plain) } + number + SpokenBreak }
    }

    private fun words(tokens: List<Spoken>) = tokens.filterIsInstance<SpokenWord>()

    /** Dzieli słowa na pozycje: znane prace i nazwy z formularza po kolei razem z dopiskiem, a to, czego nie zna, w całości. */
    private fun split(phrase: List<Spoken>): List<SpokenItem> {
        val out = mutableListOf<SpokenItem>()
        val groups = mutableListOf(mutableListOf<SpokenWord>())
        phrase.forEach { if (it is SpokenWord) groups.last() += it else groups += mutableListOf<SpokenWord>() }
        groups.forEach { group -> split(trimmed(group), out) }
        return out
    }

    private fun split(words: List<SpokenWord>, out: MutableList<SpokenItem>) {
        val own = mutableListOf<SpokenWord>()
        fun flush() { sentence(trimmed(own)).takeIf { it.isNotEmpty() }?.let { out += SpokenItem(it, null, null) }; own.clear() }
        var i = 0
        while (i < words.size) {
            // „Bez robocizny” znaczy, że jej nie ma
            if (words[i].plain == "bez") ServiceJobs.at(words, i + 1)?.let { (_, length) -> flush(); i += 1 + length }
            if (i >= words.size) break
            val work = isWork(words[i].plain) && ServiceJobs.at(words, i) == null
            val found = ServiceJobs.at(words, if (work) i + 1 else i)
            val name = if (found == null) known.filter { startsWith(words, i, stems(it)) }.maxByOrNull { it.length } else null
            if (found == null && name == null) { own += words[i++]; continue }
            val job = found?.first
            var end = i + (found?.second ?: stems(name!!).size) + if (work) 1 else 0
            val start = end
            // „Klocki przednie”, „akumulator Varta”; po robociźnie dopisek jest tylko wtedy, gdy mówi, za co ona
            val labour = job?.name == "Robocizna"
            val whole = labour && words.drop(end).dropWhile { it.plain in EDGES }.firstOrNull()?.plain?.let(::isWork) == true
            if (whole) end = words.size
            else if (!labour) while (end < words.size && isDetail(words, end)) end++
            val detail = words.subList(start, end).dropLastWhile { isEdge(it.plain) }
            // „Przednie klocki” i „nowe klocki” to nadal klocki
            val adjectives = if (own.isNotEmpty() && own.all { word -> ADJECTIVES.any(word.plain::startsWith) }) own.toList().also { own.clear() } else emptyList()
            flush()
            val base = if (work) sentence(words.subList(i, start)) else job?.name ?: name!!
            out += SpokenItem((listOf(base) + (detail + adjectives.filter { word -> EMPTY.none(word.plain::startsWith) }).map { it.text }).joinToString(" "), job, null)
            i = end
        }
        flush()
    }

    /** Czy słowo jest dopiskiem do rzeczy przed nim: „klocki z wymianą”, „klocki przód i tył”, ale nie „klocki, tarcze”. */
    private fun isDetail(words: List<SpokenWord>, at: Int): Boolean {
        val plain = words[at].plain
        if (words.getOrNull(at - 1)?.plain in WITH) return true
        return if (plain in AND) SIDES.any { words.getOrNull(at + 1)?.plain?.startsWith(it) == true } else !isWork(plain) && ServiceJobs.at(words, at) == null
    }

    private fun trimmed(words: List<SpokenWord>) = words.dropWhile { isEdge(it.plain) }.dropLastWhile { isEdge(it.plain) }

    private fun isWork(plain: String) = WORK.any(plain::startsWith)

    private fun isEdge(plain: String) =
        plain in EDGES || plain == "opis" || SpokenKinds.isCorrection(plain) || SpokenNumbers.isZloty(plain) || SpokenKinds.isTotal(plain) || SpokenKinds.isAmount(plain) || SpokenKinds.isMileage(plain) || plain.startsWith("cen") && plain.length in 4..5 || PRICED.any(plain::startsWith)

    private companion object {
        val WITH = setOf("z", "ze")
        val AND = setOf("i", "oraz", "plus", "a")
        val WORK = listOf("wymian", "montaz", "demontaz", "napraw", "czyszczeni", "regeneracj")
        val PRICED = listOf("koszt", "wysz", "wymienion", "wymienil", "kupi", "netto", "brutto")
        val EMPTY = listOf("now", "komplet")
        /** „Klocki przód i tył” to jedna pozycja. */
        val SIDES = listOf("przod", "przedni", "tyl", "lew", "praw")
        val ADJECTIVES = EMPTY + listOf("przedni", "tyln", "lew", "praw")
        val WHEELS = setOf("kol", "kola")
    }
}
