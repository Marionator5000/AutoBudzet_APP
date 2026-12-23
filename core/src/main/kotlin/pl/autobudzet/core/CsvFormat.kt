package pl.autobudzet.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

/** Wpis z pliku, jeszcze bez numeru; [categoryName] zamiast numeru kategorii. */
data class CsvRow(val entry: Entry, val categoryName: String?)

data class CsvResult(val rows: List<CsvRow>, val problems: List<String>)

/** Plik dla polskiego Excela: średniki, przecinki dziesiętne i UTF-8 ze znacznikiem na początku. */
object CsvFormat {
    private const val BOM = "\uFEFF"
    private const val CAR_ID = 1L
    private val columns = listOf(
        "rodzaj", "data", "godzina", "przebieg_km", "kwota_zl", "cena_za_litr", "litry", "do_pelna", "pominiete_poprzednie", "stacja",
        "kategoria", "opis", "warsztat", "pozycje",
    )
    private val required = listOf("rodzaj", "data", "kwota_zl")
    private val common = setOf("rodzaj", "data", "godzina", "przebieg_km", "kwota_zl")
    private val ofKind = mapOf(
        "tankowanie" to common + setOf("cena_za_litr", "litry", "do_pelna", "pominiete_poprzednie", "stacja"),
        "wydatek" to common + setOf("kategoria", "opis"),
        "serwis" to common + setOf("opis", "warsztat", "pozycje"),
    )
    private val dates = listOf(DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT))

    // Excel dopisuje sekundy
    private val anyTime = DateTimeFormatter.ofPattern("H:mm[:ss]").withResolverStyle(ResolverStyle.STRICT)
    private val shortTime = DateTimeFormatter.ofPattern("H:mm")

    fun write(entries: List<Entry>, categories: List<Category>): ByteArray {
        val names = categories.associate { it.id to it.name }
        val lines = listOf(columns) + entries.sortedWith(entryOrder).map { entry ->
            val values = mapOf(
                "data" to entry.date.toString(), "godzina" to entry.time?.format(shortTime), "przebieg_km" to entry.odometerKm?.toString(), "kwota_zl" to decimal(entry.amountGr * 10),
            ) + when (entry) {
                is Refuel -> mapOf(
                    "rodzaj" to "tankowanie", "cena_za_litr" to decimal(entry.priceMilli), "litry" to decimal(entry.volumeMl),
                    "do_pelna" to yesNo(entry.full), "pominiete_poprzednie" to yesNo(entry.missedPrevious), "stacja" to entry.station,
                )
                is Expense -> mapOf("rodzaj" to "wydatek", "kategoria" to names[entry.categoryId], "opis" to entry.description)
                is Service -> mapOf(
                    "rodzaj" to "serwis", "warsztat" to entry.workshop,
                    "pozycje" to entry.items.joinToString("|") { "${escape(it.name)}=${decimal(it.amountGr * 10)}" },
                )
            }
            columns.map { values[it].orEmpty() }
        }
        return (BOM + lines.joinToString("") { line -> line.joinToString(";", postfix = "\r\n", transform = ::quote) }).toByteArray()
    }

    /** Paliwo jest z danych auta, bo w pliku go nie ma. Daty po [today] są błędem. */
    fun read(bytes: ByteArray, fuel: FuelType, today: LocalDate): CsvResult {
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
        header.find { it !in columns }?.let { return failed("Nieznana kolumna „$it”.") }
        header.find { name -> header.count { it == name } > 1 }?.let { return failed("Kolumna $it jest w pliku dwa razy.") }
        required.find { it !in header }?.let { return failed("Brakuje kolumny $it.") }

        val rows = mutableListOf<CsvRow>()
        val problems = mutableListOf<String>()
        lines.forEachIndexed { index, line ->
            if (index == 0 || line.all { it.isBlank() }) return@forEachIndexed
            try {
                if (line.drop(header.size).any { it.isNotBlank() }) throw Problem("za dużo pól; tekst ze średnikiem musi być w cudzysłowie")
                rows += row(header.zip(line.map { it.trim() }).toMap().filterValues { it.isNotEmpty() }, fuel, today)
            } catch (e: Problem) {
                problems += "Wiersz ${index + 1}: ${e.message}"
            }
        }
        return CsvResult(rows, problems)
    }

    private class Problem(override val message: String) : Exception(message)

    private fun row(line: Map<String, String>, fuel: FuelType, today: LocalDate): CsvRow {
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
            "tankowanie" -> CsvRow(refuel(line, date, odometer ?: throw Problem("brakuje przebiegu"), amount, fuel).copy(time = time), null)
            "wydatek" -> {
                if (amount == null) throw Problem("brakuje kwoty")
                if (amount == 0L) throw Problem("kwota musi być większa od zera")
                val category = line["kategoria"] ?: throw Problem("brakuje kategorii")
                CsvRow(Expense(0, CAR_ID, date, odometer, amount, categoryId = 0, description = line["opis"], time = time), category)
            }
            else -> CsvRow(service(line, date, odometer ?: throw Problem("brakuje przebiegu"), amount).copy(time = time), null)
        }
    }

    private fun refuel(line: Map<String, String>, date: LocalDate, odometer: Int, amount: Long?, fuel: FuelType): Refuel {
        val typed = RefuelValues(
            number(line, "cena_za_litr", 3, "nieczytelna cena"), amount, number(line, "litry", 3, "nieczytelne litry"), null,
        )
        val values = RefuelCalculator.complete(typed)
        if (listOfNotNull(typed.priceMilli, typed.amountGr, typed.volumeMl).size < 2) throw Problem("potrzebne są dwie wartości: cena, kwota albo litry")
        fun positive(value: Long?) = value?.takeIf { it > 0 } ?: throw Problem("cena, kwota i litry muszą być większe od zera")
        return Refuel(
            0, CAR_ID, date, odometer, positive(values.amountGr), positive(values.priceMilli), positive(values.volumeMl), fuel, line["stacja"],
            full = yes(line, "do_pelna", default = true), missedPrevious = yes(line, "pominiete_poprzednie", default = false),
        )
    }

    private fun service(line: Map<String, String>, date: LocalDate, odometer: Int, amount: Long?): Service {
        val items = line["pozycje"]?.let { text ->
            if ("opis" in line) throw Problem("kolumna opis nie dotyczy serwisu z pozycjami")
            splitEscaped(text, '|').map { item ->
                val parts = splitEscaped(item, '=')
                val gr = parts.getOrNull(1)?.let { Numbers.parse(it, 2) }
                val name = unescape(parts[0]).trim()
                if (parts.size != 2 || gr == null || name.isEmpty()) throw Problem("nieczytelna pozycja „$item”")
                ServiceItem(name, gr)
            }
        } ?: listOf(ServiceItem(line["opis"] ?: "Serwis", amount ?: throw Problem("brakuje kwoty")))
        val total = items.sumOf { it.amountGr }
        if (amount != null && amount != total) {
            throw Problem("pozycje dają razem ${Numbers.money(total)} zł, a kwota to ${Numbers.money(amount)} zł")
        }
        return Service(0, CAR_ID, date, odometer, line["warsztat"], items)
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

    private fun yesNo(value: Boolean) = if (value) "tak" else "nie"

    /** Bez odstępów w tysiącach, bo Excel uznałby taką liczbę za tekst. Trzecie miejsce tylko wtedy, gdy coś znaczy. */
    private fun decimal(thousandths: Long): String {
        val fraction = (thousandths % 1000).toString().padStart(3, '0')
        return "${thousandths / 1000}," + if (fraction.endsWith("0")) fraction.dropLast(1) else fraction
    }

    private fun quote(value: String) = if (value.any { it in ";\"\r\n" }) "\"${value.replace("\"", "\"\"")}\"" else value

    private fun escape(name: String) = name.replace("\\", "\\\\").replace("|", "\\|").replace("=", "\\=")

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
