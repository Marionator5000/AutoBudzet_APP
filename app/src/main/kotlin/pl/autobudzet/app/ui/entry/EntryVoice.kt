package pl.autobudzet.app.ui.entry

import pl.autobudzet.app.ui.theme.tight
import pl.autobudzet.app.ui.voice.Voice
import pl.autobudzet.app.ui.voice.VoiceRow
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.SpokenExpense
import pl.autobudzet.core.SpokenInvoice
import pl.autobudzet.core.SpokenRefuel
import pl.autobudzet.core.VoiceReader

private fun zl(gr: Long?) = gr?.let { tight(Numbers.money(it)) }

/** Mówienie w formularzu tankowania; [stations] to nazwy stacji z historii. */
internal fun refuelVoice(stations: List<String>, onDone: (SpokenRefuel) -> Unit): Voice {
    fun read(text: String) = VoiceReader.refuel(text, stations)
    return Voice(
        best = { versions -> VoiceReader.best(versions) { read(it).run { found * 2 + if (agrees) 1 else 0 } } },
        hint = "Mów w dowolnej kolejności. Żeby coś poprawić, powiedz to jeszcze raz, np. „kwota 268,13”.",
        rows = { text ->
            read(text).run {
                listOf(
                    VoiceRow("Przebieg", km?.toString(), "km"), VoiceRow("Cena za litr", priceMilli?.let(Numbers::price), "zł"), VoiceRow("Ilość paliwa", volumeMl?.let(Numbers::price), "l"),
                    VoiceRow("Kwota", zl(amountGr), "zł"), VoiceRow("Stacja", station),
                )
            }
        },
        onDone = { onDone(read(it)) },
    )
}

internal fun expenseVoice(onDone: (SpokenExpense) -> Unit) = Voice(
    best = { versions -> VoiceReader.best(versions) { VoiceReader.expense(it).found } },
    hint = "Miejsce podaj po słowie „gdzie”, a opis po słowie „opis”, np. „12 złotych, gdzie parking przy dworcu”.",
    rows = { text ->
        VoiceReader.expense(text).run { listOf(VoiceRow("Kwota", zl(amountGr), "zł"), VoiceRow("Przebieg", km?.toString(), "km"), VoiceRow("Gdzie", place), VoiceRow("Opis", description)) }
    },
    onDone = { onDone(VoiceReader.expense(it)) },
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
        (totalGr ?: plainGr)?.let { VoiceRow("Razem", zl(it), "zł") }, km?.let { VoiceRow("Przebieg", it.toString(), "km") }, place?.let { VoiceRow("Gdzie", it) },
    )
}
