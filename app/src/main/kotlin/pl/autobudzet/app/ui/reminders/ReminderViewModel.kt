package pl.autobudzet.app.ui.reminders

import android.database.SQLException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.currentMileage
import pl.autobudzet.core.estimateMileage
import pl.autobudzet.core.next
import pl.autobudzet.core.status

/** Gotowe wzory. Powtarzanie jest tylko propozycją i można je zmienić. [categoryId] dostaje wpis po „Zrobione”. */
enum class ReminderTemplate(val label: String, val months: Int?, val km: Int?, val categoryId: Long?) {
    INSPECTION("Badanie techniczne", 12, null, BuiltInCategories.INSPECTION), INSURANCE("Ubezpieczenie", 12, null, BuiltInCategories.POLICY),
    OIL("Olej i filtr", 12, 15000, BuiltInCategories.OIL), CHECK("Przegląd serwisowy", 12, 15000, BuiltInCategories.SERVICE_CHECK),
    TYRES("Opony", 6, null, BuiltInCategories.TYRE_CHANGE), BELT("Rozrząd", null, null, BuiltInCategories.TIMING_BELT), OWN("Własny", null, null, null),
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
    /** GG:MM; puste, dopóki zostaje zwykła pora. */
    val time: String = "",
)

/** Termin już przestawiony na [next] albo usunięty; zostaje pytanie o wpis w historii. */
data class DoneReminder(val next: Reminder?, val categoryId: Long?, val text: String?)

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
    /** Zdejmuje pokazane powiadomienie, gdy termin jest załatwiony albo usunięty. */
    private val hideNotice: (Long) -> Unit = {},
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<ReminderForm>(saved, ReminderForm.serializer()) {
    private val done = MutableStateFlow<DoneReminder?>(null)
    private var finishing = false

    val state: StateFlow<ReminderUiState> = combine(form, repository.current, saving, done) { form, current, saving, done ->
        if (form == null || current == null) return@combine ReminderUiState()
        val mileage = "Teraz około ${Numbers.km(currentMileage(current.car, current.entries, today()).km)} km"
        ReminderUiState(form, true, isChanged(form), mileage, problem(form), saving, done)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ReminderUiState())

    init {
        start {
            stored()?.run {
                ReminderForm(ReminderTemplate.OWN, name, date?.toString(), text(odometerKm), text(repeatMonths), text(repeatKm), time?.toString().orEmpty())
            } ?: ReminderForm()
        }
    }

    fun change(change: (ReminderForm) -> ReminderForm) = edit(change)

    fun setDate(date: LocalDate?) = edit { it.copy(date = date?.toString()) }

    fun setTime(time: LocalTime) = edit { it.copy(time = time.toString()) }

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
                id = id ?: 0, carId = before?.carId ?: repository.carId(), name = form.name.trim(), date = form.date?.let(LocalDate::parse),
                odometerKm = OdometerInput.parse(form.odometer), repeatMonths = form.months.trim().toIntOrNull(), repeatKm = OdometerInput.parse(form.km),
                time = form.time.ifEmpty { null }?.let(LocalTime::parse),
            )
            val same = before?.date == reminder.date && before?.odometerKm == reminder.odometerKm && before?.at == reminder.at
            repository.save(reminder.copy(notified = if (same) before.notified else minOf(ReminderStage.EARLY, stageToday(reminder))))
        }
    }

    fun delete() {
        if (id != null) submit { repository.deleteReminder(id); hideNotice(id) }
    }

    /** Drugie dotknięcie nic nie robi, żeby termin nie przeskoczył o dwa okresy. */
    fun done() {
        if (id == null || finishing) return
        finishing = true
        viewModelScope.launch {
            val reminder = stored() ?: return@launch
            val car = repository.cars.first().find { it.id == reminder.carId } ?: return@launch
            // Bez odczytu nie wiadomo, przy jakim przebiegu to zrobiono, więc następny liczy się od planowanego
            val next = reminder.next(today(), estimateMileage(car, repository.entriesOf(car.id), today())?.km)
            try {
                if (next != null) repository.save(next) else repository.deleteReminder(id)
            } catch (_: SQLException) {
                finishing = false
                return@launch
            }
            hideNotice(id)
            // Własny termin nie ma kategorii, więc formularz podpowie ją z nazwy
            val category = ReminderTemplate.entries.find { it.label == reminder.name }?.categoryId
            // Tak nazywał się termin ubezpieczenia do wersji 0.017
            done.value = if (reminder.name == "OC/AC") DoneReminder(next, BuiltInCategories.POLICY, "OC, AC") else DoneReminder(next, category, reminder.name.takeIf { category == null })
        }
    }

    /** Kto właśnie wpisał termin na jutro, nie potrzebuje od razu przypomnienia, że to jutro; zostaje to o wybranej godzinie. */
    private suspend fun stageToday(reminder: Reminder): ReminderStage {
        val car = repository.cars.first().find { it.id == reminder.carId } ?: return ReminderStage.NONE
        return reminder.status(currentMileage(car, repository.entriesOf(car.id), today()), today()).stage
    }

    private suspend fun stored(): Reminder? = id?.let { repository.reminder(it) }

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
    }
}
