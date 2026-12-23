package pl.autobudzet.app.ui.reminders

import android.database.SQLException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.CAR_ID
import pl.autobudzet.app.ui.entry.EntryKind
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.estimateMileage
import pl.autobudzet.core.next
import java.time.LocalDate

/** Gotowe wzory. Powtarzanie jest tylko propozycją i można je zmienić. */
enum class ReminderTemplate(val label: String, val months: Int?, val km: Int?) {
    INSPECTION("Przegląd", 12, null), INSURANCE("OC/AC", 12, null), OIL("Olej i filtr", 12, 15000),
    TYRES("Opony", 6, null), BELT("Rozrząd", null, null), OWN("Własny", null, null),
}

@Serializable
data class ReminderForm(
    /** Puste, dopóki nowy termin nie ma wybranego wzoru; w istniejącym zawsze [ReminderTemplate.OWN]. */
    val template: ReminderTemplate? = null,
    val name: String = "",
    val date: String? = null,
    val odometer: String = "",
    val months: String = "",
    val km: String = "",
)

/** Termin już przestawiony na [next] albo usunięty; zostaje pytanie o wpis w historii. */
data class DoneReminder(val next: Reminder?, val kind: EntryKind, val categoryId: Long?, val item: String?)

data class ReminderUiState(
    val form: ReminderForm = ReminderForm(),
    val ready: Boolean = false,
    val changed: Boolean = false,
    val mileage: String? = null,
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
    val done: DoneReminder? = null,
)

class ReminderViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val id: Long?,
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<ReminderForm>(saved, ReminderForm.serializer()) {
    private val done = MutableStateFlow<DoneReminder?>(null)
    private var finishing = false

    val state: StateFlow<ReminderUiState> = combine(form, repository.entries, saving, done) { form, entries, saving, done ->
        if (form == null) return@combine ReminderUiState()
        val mileage = estimateMileage(entries, today())?.let { "Teraz około ${Numbers.km(it.km)} km" }
        ReminderUiState(form, true, isChanged(form), mileage, problem(form), saving, done)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ReminderUiState())

    init {
        start {
            stored()?.run {
                ReminderForm(ReminderTemplate.OWN, name, date?.toString(), text(odometerKm), text(repeatMonths), text(repeatKm))
            } ?: ReminderForm()
        }
    }

    fun change(change: (ReminderForm) -> ReminderForm) = edit(change)

    fun setDate(date: LocalDate?) = edit { it.copy(date = date?.toString()) }

    fun pick(template: ReminderTemplate) = edit {
        val name = if (template == ReminderTemplate.OWN) "" else template.label
        it.copy(template = template, name = name, months = text(template.months), km = text(template.km))
    }

    fun save() {
        val form = currentForm ?: return
        if (problem(form) != null) return
        submit {
            val before = stored()
            val reminder = Reminder(
                id = id ?: 0, carId = CAR_ID, name = form.name.trim(), date = form.date?.let(LocalDate::parse),
                odometerKm = OdometerInput.parse(form.odometer), repeatMonths = form.months.trim().toIntOrNull(), repeatKm = OdometerInput.parse(form.km),
            )
            val sameTime = before?.date == reminder.date && before?.odometerKm == reminder.odometerKm
            repository.save(reminder.copy(notified = if (sameTime) before!!.notified else ReminderStage.NONE))
        }
    }

    fun delete() {
        if (id != null) submit { repository.deleteReminder(id) }
    }

    /** Drugie dotknięcie nic nie robi, żeby termin nie przeskoczył o dwa okresy. */
    fun done() {
        if (id == null || finishing) return
        finishing = true
        viewModelScope.launch {
            val reminder = stored() ?: return@launch
            val next = reminder.next(today(), estimateMileage(repository.entries.first(), today())?.km)
            try {
                if (next != null) repository.save(next) else repository.deleteReminder(id)
            } catch (_: SQLException) {
                finishing = false
                return@launch
            }
            val category = expenses[reminder.name]
            done.value = if (category != null) {
                DoneReminder(next, EntryKind.EXPENSE, category, null)
            } else {
                DoneReminder(next, EntryKind.SERVICE, null, reminder.name)
            }
        }
    }

    private suspend fun stored(): Reminder? = id?.let { repository.reminders.first().find { reminder -> reminder.id == it } }

    private fun problem(form: ReminderForm): String? = when {
        form.template == null -> "Wybierz, czego dotyczy termin"
        form.name.isBlank() -> "Wpisz nazwę terminu"
        form.date == null && form.odometer.isBlank() -> "Wpisz datę albo przebieg"
        OdometerInput.problem(form.odometer, required = false) != null -> OdometerInput.problem(form.odometer, required = false)
        form.months.isNotBlank() && form.months.trim().toIntOrNull() !in 1..MAX_MONTHS -> "Popraw liczbę miesięcy"
        form.km.isNotBlank() && (OdometerInput.parse(form.km) ?: 0) == 0 -> "Popraw liczbę kilometrów"
        form.km.isNotBlank() && form.odometer.isBlank() -> "Wpisz przebieg, przy którym minie termin"
        else -> null
    }

    private fun text(value: Int?) = value?.toString().orEmpty()

    private companion object {
        const val MAX_MONTHS = 240

        /** Terminy, po których wpisuje się wydatek w tej wbudowanej kategorii, a nie serwis. */
        val expenses = mapOf(ReminderTemplate.INSURANCE.label to 1L, ReminderTemplate.INSPECTION.label to 7L)
    }
}
