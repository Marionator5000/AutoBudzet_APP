package pl.autobudzet.app.ui.entry

import pl.autobudzet.core.Car
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.OdometerCheck
import pl.autobudzet.core.OdometerWarning
import pl.autobudzet.core.plural
import java.time.LocalDate

/** Uwaga o przebiegu. [suspicious] znaczy, że wygląda na pomyłkę i przed zapisem trzeba zapytać. */
data class OdometerNotice(val text: String, val suspicious: Boolean)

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

    /** Ostatni przebieg przed tym dniem, także podany przy dodawaniu auta, a bez żadnego początkowy; mówi aparatowi, jakiej liczby szukać. */
    fun last(date: LocalDate, editedId: Long?, entries: List<Entry>, car: Car?): Int? =
        listOfNotNull(OdometerCheck.previous(Int.MAX_VALUE, date, editedId, entries), car?.now?.takeIf { it.date <= date }?.km).maxOrNull() ?: car?.startOdometerKm

    fun hint(km: Int?, date: LocalDate, editedId: Long?, entries: List<Entry>): String? {
        val previous = OdometerCheck.previous(km ?: Int.MAX_VALUE, date, editedId, entries) ?: return null
        val driven = km?.let { ", przejechane ${Numbers.km(it - previous)} km" }.orEmpty()
        return "Ostatnio ${Numbers.km(previous)} km$driven"
    }

    fun notice(km: Int?, date: LocalDate, editedId: Long?, entries: List<Entry>, car: Car?): OdometerNotice? {
        if (km == null) return null
        return when (val warning = OdometerCheck.check(km, date, editedId, entries, car?.startOdometerKm)) {
            null -> null
            is OdometerWarning.BelowPrevious -> suspicious(
                "O ${Numbers.km(warning.km - km)} km mniej niż ostatnio (${Numbers.km(warning.km)} km). Możesz zapisać mimo to.",
            )
            is OdometerWarning.AboveNext -> suspicious("Więcej niż w następnym wpisie (${Numbers.km(warning.km)} km). Możesz zapisać mimo to.")
            is OdometerWarning.BelowStart -> suspicious("Mniej niż przebieg początkowy (${Numbers.km(warning.km)} km). Możesz zapisać mimo to.")
            is OdometerWarning.TooFar -> suspicious(
                "Aż ${Numbers.km(warning.drivenKm)} km od ostatniego wpisu, w ${plural(warning.days, "dzień", "dni", "dni")}. Sprawdź, czy nie ma pomyłki.",
            )
            is OdometerWarning.Old -> OdometerNotice(
                "Ten przebieg jest sprzed ${Numbers.km(warning.kmAgo)} km. Sprawdź, czy data też jest z tamtego dnia.", suspicious = false,
            )
        }
    }

    private fun suspicious(text: String) = OdometerNotice(text, suspicious = true)
}
