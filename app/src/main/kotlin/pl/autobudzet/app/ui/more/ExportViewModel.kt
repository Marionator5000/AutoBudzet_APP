package pl.autobudzet.app.ui.more

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.CsvFormat
import pl.autobudzet.core.plural

class ExportViewModel(private val repository: EntryRepository, private val write: suspend (Uri, ByteArray) -> Boolean) : ViewModel() {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun fileName() = "AutoBudzet-${LocalDate.now()}.csv"

    fun noFiles() {
        _message.value = NO_FILES
    }

    fun save(uri: Uri) {
        _message.value = "Zapisuję…"
        viewModelScope.launch {
            val entries = repository.allEntries.first()
            val saved = write(uri, CsvFormat.write(entries, repository.categories.first(), repository.cars.first()))
            _message.value = if (saved) "Zapisano ${plural(entries.size, "wpis", "wpisy", "wpisów")}" else "Nie udało się zapisać pliku. Wybierz inne miejsce."
        }
    }
}
