package pl.autobudzet.app.ui.entry

import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.OdometerCheck
import pl.autobudzet.core.OdometerWarning
import java.time.LocalDate

/** Pole „Przebieg” wspólne dla wszystkich wpisów. */
object OdometerInput {
    private const val MAX_KM = 9_999_999L

    fun parse(text: String): Int? = Numbers.parse(text, 0)?.takeIf { it <= MAX_KM }?.toInt()

    fun problem(text: String, required: Boolean = true): String? = when {
        text.isBlank() -> if (required) "Wpisz przebieg" else null
        parse(text) != null -> null
        ',' in text || '.' in text -> "Przebieg wpisz bez miejsc po przecinku"
        else -> "Popraw liczbę w polu „Przebieg”"
    }

    fun hint(km: Int?, date: LocalDate, editedId: Long?, entries: List<Entry>): String? {
        val previous = OdometerCheck.previous(km ?: Int.MAX_VALUE, date, editedId, entries) ?: return null
        val driven = km?.let { ", przejechane ${Numbers.km(it - previous)} km" }.orEmpty()
        return "Ostatnio ${Numbers.km(previous)} km$driven"
    }

    fun warning(km: Int?, date: LocalDate, editedId: Long?, entries: List<Entry>): String? =
        when (val warning = km?.let { OdometerCheck.check(it, date, editedId, entries) }) {
            is OdometerWarning.BelowPrevious -> "Mniej niż ostatnio (${Numbers.km(warning.km)} km). Możesz zapisać mimo to."
            is OdometerWarning.AboveNext -> "Więcej niż w następnym wpisie (${Numbers.km(warning.km)} km). Możesz zapisać mimo to."
            null -> null
        }
}
