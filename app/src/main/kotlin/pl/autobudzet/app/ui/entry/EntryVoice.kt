package pl.autobudzet.app.ui.entry

import java.time.LocalDate
import pl.autobudzet.app.ui.voice.Voice
import pl.autobudzet.app.ui.voice.VoiceRow
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.SpokenDay
import pl.autobudzet.core.SpokenExpense
import pl.autobudzet.core.SpokenInvoice
import pl.autobudzet.core.SpokenRefuel
import pl.autobudzet.core.VoiceReader

private fun zl(gr: Long?) = gr?.let(Numbers::money)

/** Mówienie w formularzu tankowania; [stations] to nazwy stacji z historii. */
internal fun refuelVoice(stations: List<String>, today: LocalDate, onDone: (SpokenRefuel, LocalDate?) -> Unit): Voice {
    fun read(text: String) = VoiceReader.refuel(text, stations)
    return Voice(
        best = { versions -> VoiceReader.best(versions) { read(it).run { found * 2 + if (agrees) 1 else 0 } } },
        hint = "Mów zwykłym zdaniem, np. „Przebieg mam 84 320, zatankowałem 44 litry po 6,08”. Pomyłkę poprawisz, mówiąc to jeszcze raz.",
        rows = { text ->
            read(text).run {
                listOf(
                    VoiceRow("Przebieg", km?.let(Numbers::km), "km"), VoiceRow("Cena za litr", priceMilli?.let(Numbers::price), "zł"), VoiceRow("Ilość paliwa", volumeMl?.let(Numbers::price), "l"),
                    VoiceRow("Kwota", zl(amountGr), "zł"), VoiceRow("Stacja", station),
                ) + listOfNotNull(full?.let { VoiceRow("Do pełna", if (it) "tak" else "nie") }, dayRow(text, today))
            }
        },
        onDone = { onDone(read(it), SpokenDay.read(it, today)) },
    )
}

/** Dzień pojawia się tylko wtedy, gdy o nim powiedziano; zwykle wpisuje się dzisiejsze wydatki. */
private fun dayRow(text: String, today: LocalDate) = SpokenDay.read(text, today)?.let { VoiceRow("Data", Dates.long(it)) }

internal fun expenseVoice(today: LocalDate, onDone: (SpokenExpense, LocalDate?) -> Unit) = Voice(
    best = { versions -> VoiceReader.best(versions) { VoiceReader.expense(it).found } },
    hint = "Mów zwykłym zdaniem, np. „Zapłaciłem 12 złotych za parking przy dworcu”. Miejsce możesz też podać po słowie „gdzie”, a opis po słowie „opis”.",
    rows = { text ->
        VoiceReader.expense(text).run { listOf(VoiceRow("Kwota", zl(amountGr), "zł"), VoiceRow("Przebieg", km?.let(Numbers::km), "km"), VoiceRow("Gdzie", place), VoiceRow("Opis", description)) } + listOfNotNull(dayRow(text, today))
    },
    onDone = { onDone(VoiceReader.expense(it), SpokenDay.read(it, today)) },
)

/** Dyktowanie faktury z serwisu; [known] to nazwy pozycji, które już są w formularzu. */
internal fun invoiceVoice(known: List<String>, onDone: (SpokenInvoice) -> Unit) = Voice(
    best = { versions -> VoiceReader.best(versions) { VoiceReader.invoice(it, known).run { found + items.count { item -> item.job != null } } } },
    hint = "Mów nazwę i kwotę, a na końcu „razem”. Czego nie ma na liście prac, doda się pod taką nazwą, jaką powiesz.",
    rows = { text -> VoiceReader.invoice(text, known).rows() },
    onDone = { onDone(VoiceReader.invoice(it, known)) },
)

private fun SpokenInvoice.rows(): List<VoiceRow> {
    val rest = items.singleOrNull { it.amountGr == null }?.let { totalGr?.minus(items.sumOf { item -> item.amountGr ?: 0 }) }?.takeIf { it >= 0 }
    return items.map { item ->
        val gr = item.amountGr ?: rest
        VoiceRow(item.name, zl(gr) ?: "bez ceny", if (gr != null) "zł" else "", if (item.amountGr == null && rest != null) "reszta z sumy, policzona" else null)
    } + listOfNotNull(
        (totalGr ?: plainGr)?.let { VoiceRow("Razem", zl(it), "zł") }, km?.let { VoiceRow("Przebieg", Numbers.km(it), "km") }, place?.let { VoiceRow("Gdzie", it) },
    )
}
