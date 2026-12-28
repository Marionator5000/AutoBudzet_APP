package pl.autobudzet.core

import java.util.Locale
import pl.autobudzet.core.PrintedText.plain

/**
 * Nazwa stacji z paragonu: „Orlen, Przykładowa 12, Miasto”. [known] to nazwy wpisane wcześniej.
 * Sieci drukują u góry dwa adresy, siedzibę firmy i samą stację, i tu liczy się ten drugi.
 */
internal class StationReader(private val known: List<String>) {
    fun read(rows: List<String>): String? {
        val named = printed(rows)
        // Własna nazwa ze stacji wygrywa z adresem, ale samo „Orlen” nie mówi, która to stacja
        if (named != null && brand(named).let { it == null || plain(it) != plain(named) }) return named
        return address(header(rows))?.let(::asBefore) ?: named
    }

    /** Nazwa z wcześniejszych wpisów, która stoi na paragonie słowo w słowo. */
    private fun printed(rows: List<String>): String? {
        val text = " " + rows.joinToString(" ", transform = ::plain) + " "
        return known.filter { plain(it).length >= 2 && " ${plain(it)} " in text }.maxByOrNull { it.length }
    }

    /** Adresy są nad listą zakupów; niżej bywają reklamy i adres strony. */
    private fun header(rows: List<String>): List<String> {
        val end = rows.indexOfFirst { END.containsMatchIn(plain(it)) }
        return if (end >= 0) rows.take(end) else rows.take(LONGEST_HEADER)
    }

    private class Address(val row: Int, val street: String?, val city: String?)

    private fun address(rows: List<String>): String? {
        val found = addresses(rows)
        // „Stacje paliw Kowalscy sp. z o.o.” to firma, a nie wiersz z nazwą stacji
        val station = rows.indexOfLast { plain(it).let { row -> STATION.containsMatchIn(row) && !COMPANY.containsMatchIn(row) } }
        val brand = brand(rows.joinToString(" "))
        val address = when {
            // Adres sprzed nazwy stacji to siedziba
            station >= 0 -> found.firstOrNull { it.row >= station }
            // Z jednego adresu przy nazwie dużej firmy nie wiadomo, czy to nie siedziba
            brand != null || rows.any { BIG_COMPANY.containsMatchIn(plain(it)) } -> found.filter { it.city != null }.takeIf { it.size > 1 }?.last()
            else -> found.lastOrNull()
        } ?: return null
        // Samo miasto nie mówi, która to stacja, a zapisane w historii pasowałoby potem do każdej innej stamtąd
        if (brand == null && address.street == null) return null
        return listOfNotNull(brand, address.street, address.city).joinToString(", ").takeIf { it.length <= LONGEST }
    }

    /** Ulica i miasto stoją w jednym wierszu, w dowolnej kolejności, albo w dwóch kolejnych. */
    private fun addresses(rows: List<String>): List<Address> {
        val codes = rows.map { row -> CODE.find(row.replace(CODE_LIKE) { match -> if (match.value.count(Char::isDigit) >= 2) match.value.replace('O', '0').replace('o', '0') else match.value }) }
        // Obok kodu pocztowego ulicę widać po numerze domu, a w osobnym wierszu musi mieć „ul.” z przodu
        val streets = rows.mapIndexed { i, row -> codes[i]?.let { code -> street(row.substring(0, code.range.first), sure = true) ?: street(row.substring(code.range.last + 1), sure = true) } ?: if (codes[i] == null) street(row, sure = false) else null }
        val cities = codes.map { code -> code?.let { city(it.groupValues[2], it.groupValues[1]) } }
        val found = mutableListOf<Address>()
        rows.indices.forEach { i ->
            val street = streets[i]
            val city = cities[i]
            when {
                // Na wsi ulicą jest nazwa miejscowości: „Wioska 5, 00-302 Wioska”
                street != null && city != null -> found += if (street.substringBeforeLast(' ') == city) Address(i, null, street) else Address(i, street, city)
                street != null -> found += Address(i, street, cities.getOrNull(i + 1)?.takeIf { streets[i + 1] == null } ?: cities.getOrNull(i - 1)?.takeIf { streets[i - 1] == null && streets.getOrNull(i - 2) == null })
                // Miasto bez ulicy: w małej miejscowości adres to sama nazwa z numerem
                city != null && streets.getOrNull(i - 1) == null && streets.getOrNull(i + 1) == null -> found += Address(i, null, city)
            }
        }
        return found
    }

    private fun street(text: String, sure: Boolean): String? {
        // Przed „ul.” bywa jeszcze „Adres:” albo „Stacja paliw”
        val start = STREET_START.findAll(text).lastOrNull()?.range?.first ?: 0
        val match = STREET.find(text.substring(start).trim(' ', ',', '.', '-', ':')) ?: return null
        val kind = match.groupValues[1].lowercase()
        val number = match.groupValues[3].uppercase()
        if (kind.isEmpty() && !sure || kind.isEmpty() && number.isEmpty()) return null
        val name = match.groupValues[2]
        val readable = (PolishNames.street(name) ?: readable(name)).takeIf { it.count(Char::isLetter) >= 3 } ?: return null
        // „al.” i „pl.” są częścią nazwy, a „ul.” tylko zajmuje miejsce
        return listOfNotNull(kind.takeIf { it in listOf("al", "pl", "os") }?.let { "$it." }, readable, number.ifEmpty { null }).joinToString(" ")
    }

    private fun city(text: String, postcode: String): String? = (PolishNames.city(text, postcode) ?: readable(text)).takeIf { it.count(Char::isLetter) >= 3 }

    /** „NOWY DWÓR” jako „Nowy Dwór”; liczby rzymskie zostają, a cyfry w środku słowa to źle odczytane litery. */
    private fun readable(text: String): String = joined(text.trim(' ', ',', '.', '-').split(Regex(" +"))).joinToString(" ") { word ->
        if (ROMAN.matches(word) || word.any { it.isLowerCase() }) word
        else word.split('-').joinToString("-") { part ->
            val letters = if (part.any(Char::isLetter)) part.map { LETTERS[it] ?: it }.joinToString("") else part
            letters.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
    }

    /** „MI CKIEWICZA” to jedno słowo; inicjał i krótkie słowa, które naprawdę są w nazwach, zostają osobno. */
    private fun joined(words: List<String>): List<String> = words.fold(mutableListOf()) { done, word ->
        val last = done.lastOrNull()
        if (last != null && last.length == 2 && last.all(Char::isUpperCase) && last.lowercase() !in SHORT_WORDS && !ROMAN.matches(last)) done[done.lastIndex] = last + word else done += word
        done
    }

    /**
     * Ta sama stacja ma mieć zawsze tę samą nazwę, więc drobne pomyłki w odczycie znikają na rzecz tego, co już jest w historii.
     * Nazwa ma te same części: sieć musi być ta sama, a ulica i miasto najwyżej podobne.
     */
    private fun asBefore(name: String): String {
        known.find { PolishNames.squash(it) == PolishNames.squash(name) }?.let { return it }
        val read = name.split(", ")
        return known.firstOrNull { before ->
            val parts = before.split(", ")
            parts.size == read.size && read.size > 1 && parts.zip(read).let { pairs -> pairs.all { (a, b) -> samePart(a, b) } && pairs.count { (a, b) -> PolishNames.squash(a) != PolishNames.squash(b) } <= 1 }
        } ?: name
    }

    private fun samePart(before: String, read: String): Boolean {
        val a = PolishNames.squash(before.filterNot(Char::isDigit))
        val b = PolishNames.squash(read.filterNot(Char::isDigit))
        if (a == b) return sameNumber(before.filter(Char::isDigit), read.filter(Char::isDigit))
        // Iława i Mława, Dolna i Górna to nie pomyłki
        return before.filter(Char::isDigit) == read.filter(Char::isDigit) && brand(read) == null && !PolishNames.isKnown(read.filterNot(Char::isDigit)) && b.length >= SHORTEST && distance(a, b) <= SLIPS
    }

    /** Na bladym wydruku 7 wygląda jak 2 albo 1. Dwie stacje jednej sieci pod 26 i 76 na tej samej ulicy to rzadkość, a 75 i 76 już nie. */
    private fun sameNumber(a: String, b: String): Boolean {
        val wrong = if (a.length == b.length) a.indices.filter { a[it] != b[it] } else return false
        return wrong.isEmpty() || wrong.size == 1 && setOf(a[wrong[0]], b[wrong[0]]) in LOOKALIKES
    }

    private companion object {
        const val LONGEST_HEADER = 12
        const val LONGEST = 60
        const val SLIPS = 2
        const val SHORTEST = 6
        val LOOKALIKES = listOf(setOf('7', '2'), setOf('7', '1'), setOf('3', '8'))

        val END = Regex("""\b(paragon|fiskaln\w*|faktura|sprzedaz|suma)\b""")
        val STATION = Regex("""\bs[ti1l][ae]c[ji]a\b|\bpal ?iw\b""")
        val COMPANY = Regex("""\b(sp|spolka|s a|se)\b""")
        val BIG_COMPANY = Regex("""\b(s a|se)\b""")
        val ROMAN = Regex("[IVX]+")

        val LETTERS = mapOf('0' to 'O', '1' to 'I', '5' to 'S', '8' to 'B')
        val SHORT_WORDS = setOf("na", "do", "od", "za", "im", "ku", "we", "i", "w", "z", "ks", "św", "gen", "al", "os", "pl")

        /** Zero w kodzie bywa odczytane jako litera „O”. */
        val CODE_LIKE = Regex("""(?<![\p{L}\d])[\dOo]{2} ?- ?[\dOo]{3}(?![\p{L}\d])""")

        /** Te słowa kończą nazwę miasta. */
        private const val AFTER_CITY = """(?!(?:ul|al|os|pl|pln|zl|zł|nip|tel|fax|woj|bdo|regon|krs|kasa|kasjer|lok)\b)"""

        /** Kod pocztowy i miasto. Kreska w kodzie bywa tak blada, że aparat widzi w jej miejscu odstęp. */
        val CODE = Regex("""(?<![\d-])(\d\d(?: ?[-–—] ?| )\d{3})[, ]+$AFTER_CITY(\p{L}[\p{L}0158\-]*(?:[ .]+$AFTER_CITY\p{L}[\p{L}0158\-]+){0,4})""", RegexOption.IGNORE_CASE)

        val STREET_START = Regex("""(?<![\p{L}.])(?:ul|al|pl|os) ?\.""", RegexOption.IGNORE_CASE)

        /** „UL.” bywa odczytane jako „U.”, „UI.” albo „U1.”, ale wtedy zostaje po nim kropka. */
        val STREET = Regex("""^(?:(?:(ul|al|pl|os)\b ?[.,]?|(?:u|u[i1l]|vl|m) ?[.,]) *)?((?:\d{1,2} )?\p{L}[\p{L}0158 .\-]*?\p{L})(?:[ .]+(\d+ ?[a-zA-Z]?(?:[/-]\d+[a-zA-Z]?)?))?$""", RegexOption.IGNORE_CASE)

        val BRANDS = listOf("Orlen", "BP", "Shell", "Circle K", "Moya", "MOL", "Lotos", "Amic", "Avia", "Huzar", "Auchan", "Carrefour", "Intermarche", "Leclerc", "Makro", "Bliska", "Statoil", "Lukoil", "TotalEnergies", "Slovnaft")

        fun brand(text: String): String? = " ${plain(text.replace(Regex("(?<=\\p{L})0|0(?=\\p{L})"), "O"))} ".let { plain -> BRANDS.firstOrNull { " ${plain(it)} " in plain } }

        /** Ile liter trzeba zmienić, dodać albo usunąć. */
        fun distance(a: String, b: String): Int {
            var last = IntArray(b.length + 1) { it }
            for (i in a.indices) {
                val row = IntArray(b.length + 1)
                row[0] = i + 1
                for (j in b.indices) row[j + 1] = minOf(row[j] + 1, last[j + 1] + 1, last[j] + if (a[i] == b[j]) 0 else 1)
                last = row
            }
            return last[b.length]
        }
    }
}
