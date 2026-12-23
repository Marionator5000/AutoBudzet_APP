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
    private var load: (suspend () -> F)? = null

    /** Wczytuje początkową treść, chyba że system właśnie odtworzył przerwany formularz. */
    protected fun start(load: suspend () -> F) {
        this.load = load
        if (_form.value != null) return
        loadForm(load)
    }

    /** Pusty formularz po zapisaniu, gdy użytkownik zostaje na ekranie wpisu. */
    fun startAgain() {
        _form.value = null
        _saving.value = EntrySaveState.Editing
        load?.let(::loadForm)
    }

    private fun loadForm(load: suspend () -> F) {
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

    /** Drugie dotknięcie „Zapisz” nic nie robi. */
    protected fun submit(write: suspend () -> Unit) {
        if (_saving.value == EntrySaveState.Saving || _saving.value == EntrySaveState.Saved) return
        _saving.value = EntrySaveState.Saving
        viewModelScope.launch {
            _saving.value = try {
                write()
                EntrySaveState.Saved
            } catch (_: SQLException) {
                EntrySaveState.Failed
            }
        }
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

/** Na razie jedno auto; wpisy mają już jego numer na przyszłość. */
const val CAR_ID = 1L

const val SAVE_FAILED = "Nie udało się zapisać. Sprawdź, czy w telefonie jest wolne miejsce."

/** Numer wersji roboczej nowego wpisu: przy tej samej dacie i przebiegu nowy wpis jest ostatni. */
const val DRAFT_ID = Long.MAX_VALUE
