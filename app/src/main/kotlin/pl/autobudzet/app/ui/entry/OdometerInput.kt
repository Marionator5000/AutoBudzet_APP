package pl.autobudzet.app.ui.entry

import java.time.LocalDate
import pl.autobudzet.core.Car
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.OdometerCheck
import pl.autobudzet.core.OdometerWarning
import pl.autobudzet.core.plural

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
        OdometerCheck.previous(Int.MAX_VALUE, date, editedId, known(entries, car)) ?: car?.startOdometerKm

    /** Przebieg podany przy dodawaniu auta liczy się jak każdy inny odczyt z tamtego dnia. */
    private fun known(entries: List<Entry>, car: Car?): List<Entry> =
        entries + listOfNotNull(car?.now?.let { Expense(0, car.id, it.date, it.km, emptyList()) })

    fun hint(km: Int?, date: LocalDate, editedId: Long?, entries: List<Entry>, car: Car?): String? {
        val previous = OdometerCheck.previous(km ?: Int.MAX_VALUE, date, editedId, known(entries, car)) ?: return null
        val driven = km?.let { ", przejechane ${Numbers.km(it - previous)} km" }.orEmpty()
        return "Ostatnio ${Numbers.km(previous)} km$driven"
    }

    fun notice(km: Int?, date: LocalDate, editedId: Long?, entries: List<Entry>, car: Car?): OdometerNotice? {
        if (km == null) return null
        return when (val warning = OdometerCheck.check(km, date, editedId, known(entries, car), car?.startOdometerKm)) {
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
