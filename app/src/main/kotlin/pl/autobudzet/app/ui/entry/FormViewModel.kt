package pl.autobudzet.app.ui.entry

import android.database.SQLException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

enum class EntrySaveState { Editing, Saving, Saved, Failed }

/**
 * Wspólna część formularzy wpisów. Treść żyje w [SavedStateHandle], więc przetrwa obrót telefonu
 * i zamknięcie aplikacji przez system.
 */
abstract class FormViewModel<F : Any>(private val saved: SavedStateHandle, private val serializer: KSerializer<F>) : ViewModel() {
    private val _form = MutableStateFlow(restore(FORM))
    private var initial: F? = restore(INITIAL)
    private val _saving = MutableStateFlow(EntrySaveState.Editing)

    protected val form: StateFlow<F?> = _form
    protected val saving: StateFlow<EntrySaveState> = _saving
    val currentForm: F? get() = _form.value

    /** Czy jest tu coś wpisanego, czego jeszcze nie zapisano. */
    val unsaved: StateFlow<Boolean> = combine(_form, _saving) { form, saving ->
        form != null && isChanged(form) && saving != EntrySaveState.Saved
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Wczytuje początkową treść, chyba że system właśnie odtworzył przerwany formularz. */
    protected fun start(load: suspend () -> F) {
        if (_form.value != null) return
        viewModelScope.launch {
            val form = load()
            initial = form
            saved[INITIAL] = json.encodeToString(serializer, form)
            put(form)
        }
    }

    protected fun edit(change: (F) -> F) {
        val form = _form.value ?: return
        if (_saving.value == EntrySaveState.Failed) _saving.value = EntrySaveState.Editing
        put(change(form))
    }

    protected fun isChanged(form: F): Boolean = form != initial

    /** Czy [part] formularza jest taka sama jak na początku. */
    protected fun isAsBefore(form: F, part: (F) -> Any?): Boolean = initial?.let(part) == part(form)

    /** Drugie dotknięcie „Zapisz” nic nie robi. */
    protected fun submit(write: suspend () -> Unit) = submitIf { write(); true }

    /** To samo, gdy tuż przed zapisem może się okazać, że nie da się już zapisać: wtedy [write] zwraca false, a formularz zostaje otwarty. */
    protected fun submitIf(write: suspend () -> Boolean) {
        if (_saving.value == EntrySaveState.Saving || _saving.value == EntrySaveState.Saved) return
        _saving.value = EntrySaveState.Saving
        viewModelScope.launch {
            _saving.value = try {
                if (write()) EntrySaveState.Saved else EntrySaveState.Editing
            } catch (_: SQLException) {
                EntrySaveState.Failed
            }
        }
    }

    /** Nie udało się coś innego niż zapis formularza, na przykład dodanie podkategorii; komunikat znika przy następnej poprawce. */
    protected fun failed() {
        if (_saving.value == EntrySaveState.Editing) _saving.value = EntrySaveState.Failed
    }

    private fun put(form: F) {
        saved[FORM] = json.encodeToString(serializer, form)
        _form.value = form
    }

    /** Po aktualizacji treść mogła zapisać starsza wersja; czego nie da się odczytać, zaczyna się od nowa. */
    private fun restore(key: String): F? = try {
        saved.get<String>(key)?.let { json.decodeFromString(serializer, it) }
    } catch (_: SerializationException) {
        null
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val FORM = "formularz"
        const val INITIAL = "formularz-na-start"
    }
}

const val SAVE_FAILED = "Nie udało się zapisać. Sprawdź, czy w telefonie jest wolne miejsce."
