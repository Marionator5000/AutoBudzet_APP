package pl.autobudzet.core

/** Dyktowana faktura: „olej 180, klocki przednie 320, robocizna, razem 1640”. [known] to nazwy, które już są w formularzu. */
internal class InvoiceReader(private val known: List<String>) {
    private var result = SpokenInvoice()
    private val items = linkedMapOf<String, SpokenItem>()

    /** Słowa i przecinki od ostatniej kwoty. */
    private val phrase = mutableListOf<Spoken>()

    /** „4” z „4 świece po 30 zł”; [each], gdy padło „4 razy 30”. */
    private var quantity: Long? = null
    private var each = false

    fun read(tokens: List<Spoken>): SpokenInvoice {
        if (pricesFirst(tokens)) return read(turned(tokens))
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i++]
            if (token !is SpokenNumber) { phrase += token; continue }
            val next = (tokens.getOrNull(i) as? SpokenWord)?.plain
            val money = next != null && SpokenNumbers.isZloty(next)
            val last = words(phrase).lastOrNull { it.plain !in EDGES }?.plain
            when {
                next != null && (SpokenNumbers.isKilometre(next) || next == "przebiegu") || !money && last != null && SpokenKinds.isMileage(last) -> {
                    VoiceReader.km(token)?.let { result = result.copy(km = it) }
                    while ((tokens.getOrNull(i) as? SpokenWord)?.plain?.let { SpokenNumbers.isKilometre(it) || it == "przebiegu" } == true) i++
                    split().forEach(::put)
                    clear()
                }
                next == "razy" || next == "x" -> { quantity = token.whole; each = true; i++ }
                // „Robocizna 2 godziny”, „olej 5 litrów”
                next != null && !money && (SpokenKinds.isQuantity(next) || SpokenNumbers.isLitre(next)) -> { quantity = token.whole; i++ }
                // „4 świece 120 zł”
                !money && split().isEmpty() && last == null && token.fraction.isEmpty() && token.whole in 1..MAX_PIECES && isNameThenPrice(tokens, i) -> quantity = token.whole
                else -> { price(token.gr); clear() }
            }
        }
        split().forEach(::put)
        // Kwota bez nazwy obok pozycji z cenami nie wiadomo, czego dotyczy
        return result.copy(items = items.values.toList(), plainGr = result.plainGr.takeIf { items.values.all { it.amountGr == null } })
    }

    private fun clear() { phrase.clear(); quantity = null; each = false }

    private fun price(gr: Long) {
        val spoken = words(phrase).filter { !SpokenNumbers.isZloty(it.plain) }
        val parts = split()
        val last = spoken.takeLastWhile { isEdge(it.plain) }
        val total = last.any { SpokenKinds.isTotal(it.plain) } || parts.size != 1 && last.any { SpokenKinds.isAmount(it.plain) }
        val all = if (each || spoken.lastOrNull()?.plain == "po") gr * (quantity ?: 1) else gr
        parts.dropLast(if (total) 0 else 1).forEach(::put)
        when {
            total -> result = result.copy(totalGr = gr)
            parts.isEmpty() -> result = result.copy(plainGr = gr)
            else -> put(parts.last().copy(amountGr = all))
        }
    }

    private fun put(item: SpokenItem) {
        val key = plainWord(item.name)
        items[key] = item.copy(amountGr = item.amountGr ?: items[key]?.amountGr)
    }

    private fun isNameThenPrice(tokens: List<Spoken>, from: Int): Boolean {
        val after = tokens.drop(from).filter { it !is SpokenBreak }
        val name = after.takeWhile { it is SpokenWord }.map { (it as SpokenWord).plain }
        return name.any { it !in EDGES } && name.none { SpokenKinds.isTotal(it) || SpokenKinds.isAmount(it) || SpokenKinds.isMileage(it) } && after.size > name.size
    }

    /** „180 olej, 320 klocki”: kwoty stoją przed nazwami, gdy zaczyna się od liczby, kończy nazwą i jest ich po równo. */
    private fun pricesFirst(tokens: List<Spoken>): Boolean {
        val spoken = tokens.filter { it !is SpokenBreak }
        val names = names(spoken)
        return spoken.firstOrNull() is SpokenNumber && spoken.last() is SpokenWord && names.size > 1 && names.size == spoken.count { it is SpokenNumber } && names.all { name -> name.any { !isEdge(it.plain) } } &&
            spoken.none { it is SpokenWord && (SpokenKinds.isTotal(it.plain) || SpokenKinds.isAmount(it.plain) || SpokenKinds.isMileage(it.plain) || SpokenNumbers.isKilometre(it.plain) || SpokenKinds.isQuantity(it.plain)) }
    }

    /** Słowa po każdej liczbie. */
    private fun names(tokens: List<Spoken>): List<List<SpokenWord>> {
        val out = mutableListOf<MutableList<SpokenWord>>()
        tokens.forEach { if (it is SpokenWord) out.lastOrNull()?.add(it) else out += mutableListOf<SpokenWord>() }
        return out
    }

    private fun turned(tokens: List<Spoken>): List<Spoken> {
        val spoken = tokens.filter { it !is SpokenBreak }
        return spoken.filterIsInstance<SpokenNumber>().zip(names(spoken)).flatMap { (number, name) -> name.filter { !SpokenNumbers.isZloty(it.plain) } + number }
    }

    private fun words(tokens: List<Spoken>) = tokens.filterIsInstance<SpokenWord>()

    /** Dzieli słowa na pozycje: znane prace i nazwy z formularza po kolei razem z dopiskiem, a to, czego nie zna, w całości. */
    private fun split(): List<SpokenItem> {
        val out = mutableListOf<SpokenItem>()
        val groups = mutableListOf(mutableListOf<SpokenWord>())
        phrase.forEach { if (it is SpokenWord) groups.last() += it else groups += mutableListOf<SpokenWord>() }
        groups.forEach { group -> split(group.dropWhile { isEdge(it.plain) }.dropLastWhile { isEdge(it.plain) }, out) }
        return out
    }

    private fun split(words: List<SpokenWord>, out: MutableList<SpokenItem>) {
        val own = mutableListOf<SpokenWord>()
        fun flush() { sentence(own.dropWhile { isEdge(it.plain) }.dropLastWhile { isEdge(it.plain) }).takeIf { it.isNotEmpty() }?.let { out += SpokenItem(it, null, null) }; own.clear() }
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
            val labour = job?.categoryId in LABOUR
            val whole = labour && words.drop(end).dropWhile { it.plain in EDGES }.firstOrNull()?.plain?.let(::isWork) == true
            if (whole) end = words.size
            else if (!labour && words.getOrNull(end)?.plain !in AND) while (end < words.size && ServiceJobs.at(words, end) == null && !isWork(words[end].plain) && words[end].plain !in AND) end++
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

    private fun isWork(plain: String) = WORK.any(plain::startsWith)

    private fun isEdge(plain: String) =
        plain in EDGES || plain == "opis" || SpokenNumbers.isZloty(plain) || SpokenKinds.isTotal(plain) || SpokenKinds.isAmount(plain) || SpokenKinds.isMileage(plain) || plain.startsWith("cen") && plain.length in 4..5 || PRICED.any(plain::startsWith)

    private companion object {
        /** Więcej sztuk jednej rzeczy na fakturze się nie zdarza, a tania rzecz tak. */
        const val MAX_PIECES = 20L
        val AND = setOf("i", "oraz", "plus", "a")
        val WORK = listOf("wymian", "montaz", "demontaz", "napraw", "czyszczeni", "regeneracj")
        val PRICED = listOf("koszt", "wysz", "wymienion", "wymienil", "kupi", "netto", "brutto")
        val EMPTY = listOf("now", "komplet")
        val ADJECTIVES = EMPTY + listOf("przedni", "tyln", "lew", "praw")
        val LABOUR = setOf(BuiltInCategories.SERVICE, BuiltInCategories.SERVICE_CHECK, 4008L)
    }
}
