package pl.autobudzet.app.ui.more

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import java.io.IOException

/** Tyle zajęłoby kilkadziesiąt tysięcy wpisów; większy plik został wybrany przez pomyłkę. */
const val MAX_CSV_BYTES = 5_000_000

/** Gdy w telefonie wyłączono wybieranie plików. */
const val NO_FILES = "Telefon nie ma aplikacji do wybierania plików. Włącz „Pliki” w ustawieniach telefonu."

/** Null, gdy pliku nie da się odczytać. Większy niż [MAX_CSV_BYTES] jest czytany tylko do pierwszego bajtu za dużo. */
suspend fun ContentResolver.readCsv(uri: Uri): ByteArray? = quietly {
    openInputStream(uri)?.source()?.buffer()?.use { file ->
        file.request(MAX_CSV_BYTES + 1L)
        file.readByteArray(minOf(MAX_CSV_BYTES + 1L, file.buffer.size))
    }
}

/** False, gdy nie udało się zapisać. Zastępuje poprzednią treść pliku. */
suspend fun ContentResolver.writeCsv(uri: Uri, bytes: ByteArray): Boolean =
    quietly { openOutputStream(uri, "wt")?.use { it.write(bytes) } } != null

private suspend fun <T> quietly(action: () -> T?): T? = withContext(Dispatchers.IO) {
    try {
        action()
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        // Plikami zarządzają inne aplikacje, a system przekazuje ich błędy dalej
        null
    }
}
