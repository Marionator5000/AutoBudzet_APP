package pl.autobudzet.app.data

import android.database.SQLException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.autobudzet.core.Entry

/** Usuwa wpisy i przez chwilę pamięta ostatni, żeby dało się go przywrócić. Działa niezależnie od otwartego ekranu. */
class EntryTrash(private val repository: EntryRepository, private val scope: CoroutineScope) {
    private val _last = MutableStateFlow<Entry?>(null)
    val last: StateFlow<Entry?> = _last

    fun delete(id: Long) {
        scope.launch {
            try {
                _last.value = repository.delete(id)
            } catch (_: SQLException) {
                // Wpis zostaje w historii, więc widać, że się nie usunął
            }
        }
    }

    fun undo() {
        val entry = _last.value ?: return
        _last.value = null
        scope.launch {
            try {
                repository.save(entry)
            } catch (_: SQLException) {
                _last.compareAndSet(null, entry)
            }
        }
    }

    /** Po wyjściu z historii albo odtworzeniu kopii cofnięcie mogłoby już trafić w inne dane. */
    fun clear() {
        _last.value = null
    }

    fun forget(entry: Entry) {
        _last.compareAndSet(entry, null)
    }
}
