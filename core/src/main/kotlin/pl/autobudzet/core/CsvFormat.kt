package pl.autobudzet.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

/** Nazwy z pliku: kategoria i podkategoria. */
data class CategoryPath(val main: String, val sub: String?)

/** Wpis z pliku, jeszcze bez numeru. [paths] mówi, do jakich kategorii należą kolejne pozycje; w nich numer jest pusty. */
data class CsvRow(val entry: Entry, val paths: List<CategoryPath> = emptyList())

/** [oldCategories] oznacza plik sprzed podziału na dwa poziomy. */
data class CsvResult(val rows: List<CsvRow>, val problems: List<String>, val oldCategories: Boolean = false)

/**
 * Plik dla polskiego Excela: średniki, przecinki dziesiętne i UTF-8 ze znacznikiem na początku. Każda pozycja wydatku ma
 * osobny wiersz, żeby dało się sumować kategorie; ten sam numer w kolumnie „wpis” łączy pozycje jednego wydatku.
 */
object CsvFormat {
    private const val BOM = "\uFEFF"
    private val columns = listOf(
        "auto", "rodzaj", "data", "godzina", "przebieg_km", "kwota_zl", "kategoria", "podkategoria", "opis", "miejsce", "wpis",
        "cena_za_litr", "litry", "do_pelna", "pominiete_poprzednie", "stacja",
    )

    /** Z plików do wersji 0.008, w których serwis był osobnym rodzajem wpisu. */
    private val oldColumns = listOf("warsztat", "pozycje")
    private val required = listOf("rodzaj", "data", "kwota_zl")
    private val common = setOf("auto", "rodzaj", "data", "godzina", "przebieg_km", "kwota_zl")
    private val ofKind = mapOf(
        "tankowanie" to common + setOf("cena_za_litr", "litry", "do_pelna", "pominiete_poprzednie", "stacja", "kategoria", "podkategoria"),
        "wydatek" to common + setOf("kategoria", "podkategoria", "opis", "miejsce", "wpis"),
        "serwis" to common + setOf("opis", "warsztat", "pozycje"),
    )
    private val dates = listOf(DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT))

    // Excel dopisuje sekundy
    private val anyTime = DateTimeFormatter.ofPattern("H:mm[:ss]").withResolverStyle(ResolverStyle.STRICT)
    private val shortTime = DateTimeFormatter.ofPattern("H:mm")

    fun write(entries: List<Entry>, categories: List<Category>, cars: List<Car>): ByteArray {
        val names = cars.associate { it.id to it.name }
        val byId = categories.associateBy { it.id }
        fun path(id: Long): Map<String, String?> {
            val category = byId[id]
            val main = category?.parentId?.let(byId::get)
            return mapOf("kategoria" to (main ?: category)?.name, "podkategoria" to category?.name?.takeIf { main != null })
        }
        var group = 0
        val lines = entries.sortedWith(entryOrder).flatMap { entry ->
            val common = mapOf("auto" to names[entry.carId], "data" to entry.date.toString(), "godzina" to entry.time?.format(shortTime), "przebieg_km" to entry.odometerKm?.toString())
            when (entry) {
                is Refuel -> listOf(
                    common + path(BuiltInCategories.fuel(entry.fuel)) + mapOf(
                        "rodzaj" to "tankowanie", "kwota_zl" to money(entry.amountGr), "cena_za_litr" to decimal(entry.priceMilli),
                        "litry" to decimal(entry.volumeMl), "do_pelna" to yesNo(entry.full), "pominiete_poprzednie" to yesNo(entry.missedPrevious),
                        "stacja" to entry.station,
                    ),
                )
                is Expense -> {
                    val number = if (entry.items.size > 1) (++group).toString() else null
                    entry.items.map { item ->
                        common + path(item.categoryId) + mapOf(
                            "rodzaj" to "wydatek", "kwota_zl" to money(item.amountGr), "opis" to item.description, "miejsce" to entry.place, "wpis" to number,
                        )
                    }
                }
            }
        }
        val table = listOf(columns) + lines.map { values -> columns.map { values[it].orEmpty() } }
        return (BOM + table.joinToString("") { line -> line.joinToString(";", postfix = "\r\n", transform = ::quote) }).toByteArray()
    }

    /** Wiersze bez nazwy auta należą do [selected]. Paliwo jest z danych auta, bo w pliku go nie ma. Daty po [today] są błędem. */
    fun read(bytes: ByteArray, cars: List<Car>, selected: Car, today: LocalDate): CsvResult {
        fun failed(problem: String) = CsvResult(emptyList(), listOf(problem))
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix(BOM)
        } catch (_: CharacterCodingException) {
            return failed("To nie jest plik CSV zapisany jako UTF-8.")
        }
        val lines = try {
            split(text)
        } catch (e: Problem) {
            return failed(e.message)
        }
        val header = lines.firstOrNull()?.map { it.trim().lowercase() } ?: return failed("Plik jest pusty.")
        header.find { it !in columns && it !in oldColumns }?.let { return failed("Nieznana kolumna „$it”.") }
        header.find { name -> header.count { it == name } > 1 }?.let { return failed("Kolumna $it jest w pliku dwa razy.") }
        required.find { it !in header }?.let { return failed("Brakuje kolumny $it.") }

        // Jeden komunikat zamiast tego samego przy każdym wierszu
        val named = mutableMapOf<String, Car>()
        header.indexOf("auto").takeIf { it >= 0 }?.let { column -> lines.drop(1).mapNotNull { it.getOrNull(column)?.trim()?.ifEmpty { null } }.distinct() }?.forEach { name ->
            val found = cars.filter { it.name.trim().equals(name, ignoreCase = true) }
            if (found.isEmpty()) return failed("Nie ma auta „$name”. Dodaj je w aplikacji albo popraw nazwę w pliku.")
            if (found.size > 1) return failed("Więcej niż jedno auto nazywa się „$name”. Zmień nazwę jednego z nich.")
            named[name] = found.single()
        }

        val rows = mutableListOf<CsvRow>()
        val problems = mutableListOf<String>()
        val groups = mutableMapOf<String, Int>()
        lines.forEachIndexed { index, line ->
            if (index == 0 || line.all { it.isBlank() }) return@forEachIndexed
            try {
                if (line.drop(header.size).any { it.isNotBlank() }) throw Problem("za dużo pól; tekst ze średnikiem musi być w cudzysłowie")
                val values = header.zip(line.map { it.trim() }).toMap().filterValues { it.isNotEmpty() }
                val row = row(values, values["auto"]?.let(named::getValue) ?: selected, today)
                val group = values["wpis"]
                val first = group?.let(groups::get)
                if (first == null) {
                    if (group != null) groups[group] = rows.size
                    rows += row
                } else {
                    rows[first] = join(rows[first], row, group)
                }
            } catch (e: Problem) {
                problems += "Wiersz ${index + 1}: ${e.message}"
            }
        }
        return CsvResult(rows, problems, oldCategories = "podkategoria" !in header)
    }

    /** Dokłada pozycję do wydatku, którego poprzednie pozycje już przeczytano. */
    private fun join(first: CsvRow, next: CsvRow, group: String): CsvRow {
        val expense = first.entry as Expense
        val more = next.entry as Expense
        if (expense.copy(items = emptyList()) != more.copy(items = emptyList())) {
            throw Problem("pozycje wpisu $group mają różne auta, daty, godziny, przebiegi albo miejsca")
        }
        return CsvRow(expense.copy(items = expense.items + more.items), first.paths + next.paths)
    }

    private class Problem(override val message: String) : Exception(message)

    private fun row(line: Map<String, String>, car: Car, today: LocalDate): CsvRow {
        val kind = line["rodzaj"]?.lowercase() ?: throw Problem("brakuje rodzaju")
        val used = ofKind[kind] ?: throw Problem("nieznany rodzaj „$kind”")
        line.keys.find { it !in used }?.let { throw Problem("kolumna $it nie dotyczy wpisu „$kind”") }
        val date = date(line["data"] ?: throw Problem("brakuje daty"), today)
        val time = line["godzina"]?.let(::time)
        val odometer = line["przebieg_km"]?.let { text ->
            Numbers.parse(text, 0)?.takeIf { it <= MAX_KM }?.toInt() ?: throw Problem("nieczytelny przebieg „$text”")
        }
        val amount = number(line, "kwota_zl", 2, "nieczytelna kwota")
        return when (kind) {
            "tankowanie" -> CsvRow(refuel(line, date, odometer ?: throw Problem("brakuje przebiegu"), amount, car).copy(time = time))
            "wydatek" -> {
                if (amount == null) throw Problem("brakuje kwoty")
                val path = CategoryPath(line["kategoria"] ?: throw Problem("brakuje kategorii"), line["podkategoria"])
                CsvRow(Expense(0, car.id, date, odometer, listOf(ExpenseItem(0, amount, line["opis"])), line["miejsce"], time), listOf(path))
            }
            else -> {
                val items = service(line, amount)
                CsvRow(Expense(0, car.id, date, odometer, items, line["warsztat"], time), items.map { CategoryPath("Serwis i naprawy", null) })
            }
        }
    }

    private fun refuel(line: Map<String, String>, date: LocalDate, odometer: Int, amount: Long?, car: Car): Refuel {
        val typed = RefuelValues(
            number(line, "cena_za_litr", 3, "nieczytelna cena"), amount, number(line, "litry", 3, "nieczytelne litry"), null,
        )
        val values = RefuelCalculator.complete(typed)
        if (listOfNotNull(typed.priceMilli, typed.amountGr, typed.volumeMl).size < 2) throw Problem("potrzebne są dwie wartości: cena, kwota albo litry")
        fun positive(value: Long?) = value?.takeIf { it > 0 } ?: throw Problem("cena, kwota i litry muszą być większe od zera")
        return Refuel(
            0, car.id, date, odometer, positive(values.amountGr), positive(values.priceMilli), positive(values.volumeMl), car.fuel, line["stacja"],
            full = yes(line, "do_pelna", default = true), missedPrevious = yes(line, "pominiete_poprzednie", default = false),
        )
    }

    private fun service(line: Map<String, String>, amount: Long?): List<ExpenseItem> {
        val items = line["pozycje"]?.let { text ->
            if ("opis" in line) throw Problem("kolumna opis nie dotyczy serwisu z pozycjami")
            splitEscaped(text, '|').map { item ->
                val parts = splitEscaped(item, '=')
                val gr = parts.getOrNull(1)?.let { Numbers.parse(it, 2) }
                val name = unescape(parts[0]).trim()
                if (parts.size != 2 || gr == null || name.isEmpty()) throw Problem("nieczytelna pozycja „$item”")
                ExpenseItem(0, gr, name)
            }
        } ?: listOf(ExpenseItem(0, amount ?: throw Problem("brakuje kwoty"), line["opis"]))
        val total = items.sumOf { it.amountGr }
        if (amount != null && amount != total) {
            throw Problem("pozycje dają razem ${Numbers.money(total)} zł, a kwota to ${Numbers.money(amount)} zł")
        }
        return items
    }

    private fun date(text: String, today: LocalDate): LocalDate {
        val date = dates.firstNotNullOfOrNull {
            try {
                LocalDate.parse(text, it)
            } catch (_: DateTimeParseException) {
                null
            }
        } ?: throw Problem("nieczytelna data „$text”")
        if (date > today) throw Problem("data z przyszłości „$text”")
        return date
    }

    private fun time(text: String): LocalTime = try {
        LocalTime.parse(text, anyTime).truncatedTo(ChronoUnit.MINUTES)
    } catch (_: DateTimeParseException) {
        throw Problem("nieczytelna godzina „$text”")
    }

    private fun number(line: Map<String, String>, column: String, decimals: Int, problem: String): Long? =
        line[column]?.let { Numbers.parse(it, decimals) ?: throw Problem("$problem „$it”") }

    private fun yes(line: Map<String, String>, column: String, default: Boolean): Boolean = when (line[column]?.lowercase()) {
        null -> default
        "tak" -> true
        "nie" -> false
        else -> throw Problem("w kolumnie $column może być tylko „tak” albo „nie”")
    }

    private fun money(gr: Long) = decimal(gr * 10)

    private fun yesNo(value: Boolean) = if (value) "tak" else "nie"

    /** Bez odstępów w tysiącach, bo Excel uznałby taką liczbę za tekst. Trzecie miejsce tylko wtedy, gdy coś znaczy. */
    private fun decimal(thousandths: Long): String {
        val fraction = (thousandths % 1000).toString().padStart(3, '0')
        return "${thousandths / 1000}," + if (fraction.endsWith("0")) fraction.dropLast(1) else fraction
    }

    private fun quote(value: String) = if (value.any { it in ";\"\r\n" }) "\"${value.replace("\"", "\"\"")}\"" else value


    private fun unescape(text: String) = text.replace(Regex("""\\(.)"""), "$1")

    /** Dzieli w miejscach, przed którymi nie ma znaku „\”. */
    private fun splitEscaped(text: String, separator: Char): List<String> {
        val parts = mutableListOf(StringBuilder())
        var i = 0
        while (i < text.length) {
            when {
                text[i] == '\\' && i + 1 < text.length -> parts.last().append(text[i++]).append(text[i])
                text[i] == separator -> parts += StringBuilder()
                else -> parts.last().append(text[i])
            }
            i++
        }
        return parts.map { it.toString() }
    }

    /** Wiersze pliku podzielone na pola; w cudzysłowie mogą być średniki i nowe linie. */
    private fun split(text: String): List<List<String>> {
        val lines = mutableListOf<List<String>>()
        var line = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() {
            line += field.toString()
            field.clear()
        }
        fun endLine() {
            endField()
            lines += line
            line = mutableListOf()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' && (quoted || field.isBlank()) -> { if (!quoted) field.clear(); quoted = !quoted }
                quoted -> field.append(c)
                c == ';' -> endField()
                c == '\n' -> endLine()
                c == '\r' -> Unit
                else -> field.append(c)
            }
            i++
        }
        if (quoted) throw Problem("W wierszu ${lines.size + 1} brakuje końca cudzysłowu.")
        if (field.isNotEmpty() || line.isNotEmpty()) endLine()
        return lines
    }

    private const val MAX_KM = 9_999_999L
}
