package pl.autobudzet.app.data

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
        scope.launch { _last.value = repository.delete(id) }
    }

    fun undo() {
        val entry = _last.value ?: return
        _last.value = null
        scope.launch { repository.save(entry) }
    }

    fun forget(entry: Entry) {
        _last.compareAndSet(entry, null)
    }
}
