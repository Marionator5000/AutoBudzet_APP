package pl.autobudzet.app.drive

import android.database.SQLException
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString.Companion.toByteString
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.data.Snapshot
import pl.autobudzet.core.BackupContent
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BackupKind
import pl.autobudzet.core.BackupPolicy
import pl.autobudzet.core.Car
import pl.autobudzet.core.DriveFileInfo
import pl.autobudzet.core.ReadResult

sealed interface BackupResult {
    data object Done : BackupResult

    /** Nie ma wpisów albo nic się nie zmieniło od ostatniej kopii. */
    data object NothingToDo : BackupResult

    /** Na żądanie, ale nic się nie zmieniło, a poprzednia kopia nadal jest na Dysku. */
    data object UpToDate : BackupResult
    data object NeedsConsent : BackupResult
    data class Failed(val reason: String) : BackupResult
}

sealed interface BackupList {
    data class Ok(val files: List<DriveFile>) : BackupList
    data object NeedsConsent : BackupList
    data class Failed(val reason: String) : BackupList
}

sealed interface RestoreResult {
    data object Done : RestoreResult
    data object TooNew : RestoreResult
    data object Damaged : RestoreResult
    data object NeedsConsent : RestoreResult
    data class Failed(val reason: String) : RestoreResult
}

/** Stan aplikacji zapisany w telefonie tuż przed odtworzeniem kopii albo importem. */
data class LocalCopy(val name: String, val createdAt: Instant, val entryCount: Int, val car: String, val carName: String)

/** Komunikat o błędzie, którego nikt nie przewidział; szczegóły są w „Opisie błędów”. */
fun unexpected(e: Throwable) = "Nieoczekiwany błąd (${e.javaClass.simpleName})."

/** Kopie na Dysku: wysłanie ze sprawdzeniem, sprzątanie starych i odtwarzanie. */
class BackupManager(
    private val token: suspend () -> AuthResult,
    private val forgetToken: suspend (String) -> Unit,
    private val api: DriveApi,
    private val repository: EntryRepository,
    private val settings: SettingsStore,
    filesDir: File,
    private val appVersion: Int,
    private val now: () -> Instant = Instant::now,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Ile milisekund czekać na usługi Google. Bez odpowiedzi kopia trwałaby bez końca i blokowała aktualizację. */
    private val tokenWait: Long = GOOGLE_WAIT,
    /** Dostaje błędy, których nikt nie przewidział; kończą kopię, a nie aplikację. */
    private val note: (Throwable) -> Unit = {},
) {
    // Kopia z tła i kopia na żądanie nie mogą iść naraz
    private val mutex = Mutex()
    private val safetyDir = File(filesDir, "przed-odtworzeniem")

    /** Kopia każdego auta, w którym coś się zmieniło. [force] robi ją także bez zmian; pustego auta nie kopiuje nigdy. */
    suspend fun backup(kind: BackupKind, force: Boolean = false): BackupResult = mutex.withLock {
        // Dysk może jeszcze nie znajdować folderu założonego przed chwilą, więc przy następnym aucie nie szuka go ponownie
        var root: String? = null
        val results = repository.cars.first().map { car ->
            val result = backup(car, kind, force) { token -> root ?: api.rootFolder(token).also { root = it } }
            if (result == BackupResult.NeedsConsent) return result
            car to result
        }.filter { it.second != BackupResult.NothingToDo }
        val failed = results.filter { it.second is BackupResult.Failed }
        when {
            results.isEmpty() -> BackupResult.NothingToDo
            failed.size == results.size -> failed.first().second
            failed.isNotEmpty() -> failed.first().let { (car, result) -> BackupResult.Failed("${car.name}: ${(result as BackupResult.Failed).reason}") }
            results.any { it.second == BackupResult.Done } -> BackupResult.Done
            else -> BackupResult.UpToDate
        }
    }

    private suspend fun backup(car: Car, kind: BackupKind, force: Boolean, root: suspend (String) -> String): BackupResult {
        val state = settings.of(car.uid)
        val seenChange = state.changeId
        val snapshot = repository.snapshot(car.id) ?: return BackupResult.NothingToDo
        val needed = BackupPolicy.shouldRun(state.dirtySince, snapshot.hasData)
        if (!snapshot.hasData || !needed && !force) return BackupResult.NothingToDo
        val at = now()
        val bytes = write(snapshot, at)
        val result = onDrive { token ->
            // Kopia bez zmian zajęłaby miejsce starszej, więc powstaje tylko, gdy na Dysku nie ma żadnej
            if (!needed && kind == BackupKind.DZIENNA && backups(token).any { it.car == car.uid }) return@onDrive BackupResult.UpToDate
            val folder = api.carFolder(token, root(token), snapshot.car)
            if (send(token, folder, snapshot, name(kind, at), kind, bytes)) BackupResult.Done else null
        }
        return when (result) {
            is Answer.Ok -> {
                if (result.value == BackupResult.Done) state.markBackedUp(seenChange, at)
                result.value ?: BackupResult.Failed("Plik na Dysku różni się od wysłanego. Spróbuj ponownie.")
            }
            Answer.NeedsConsent -> BackupResult.NeedsConsent
            is Answer.Failed -> BackupResult.Failed(result.reason)
        }
    }

    suspend fun list(): BackupList = when (val result = onDrive { backups(it) }) {
        is Answer.Ok -> BackupList.Ok(result.value)
        Answer.NeedsConsent -> BackupList.NeedsConsent
        is Answer.Failed -> BackupList.Failed(result.reason)
    }

    /** Przywraca auta z kopii, po jednej na auto: wszystkie albo żadne. Innych aut nie rusza, a obecny stan zostaje w pliku w telefonie. */
    suspend fun restore(ids: List<String>): RestoreResult = mutex.withLock {
        val contents = ids.map { id ->
            val bytes = when (val result = onDrive { api.download(it, id) }) {
                is Answer.Ok -> result.value
                Answer.NeedsConsent -> return RestoreResult.NeedsConsent
                is Answer.Failed -> return RestoreResult.Failed(result.reason)
            }
            when (val result = BackupFormat.read(bytes)) {
                is ReadResult.Ok -> result.content
                is ReadResult.TooNew -> return RestoreResult.TooNew
                ReadResult.Damaged -> return RestoreResult.Damaged
            }
        }
        replaceWith(contents).also {
            if (it == RestoreResult.Done) contents.forEach { content -> settings.of(content.car.uid).run { markBackedUp(changeId, content.createdAt) } }
        }
    }

    /** Stany sprzed ostatnich odtworzeń, od najnowszego. */
    fun localCopies(): List<LocalCopy> = safetyDir.listFiles().orEmpty().sortedByDescending { it.name }.mapNotNull { file ->
        val content = (BackupFormat.read(file.readBytes()) as? ReadResult.Ok)?.content
        content?.let { LocalCopy(file.name, it.createdAt, it.entries.size, it.car.uid, it.car.name) }
    }

    /** Przywraca stan sprzed odtworzenia. Nie ma go na Dysku, więc czeka na nową kopię. */
    suspend fun restoreLocal(name: String): RestoreResult = mutex.withLock {
        val bytes = try {
            withContext(Dispatchers.IO) { File(safetyDir, name).readBytes() }
        } catch (_: IOException) {
            return RestoreResult.Damaged
        }
        when (val result = BackupFormat.read(bytes)) {
            is ReadResult.Ok -> replaceWith(listOf(result.content))
            is ReadResult.TooNew -> RestoreResult.TooNew
            ReadResult.Damaged -> RestoreResult.Damaged
        }
    }

    /** Przywraca kopię z pliku wybranego ręcznie. Aplikacja może nie widzieć go na Dysku, więc czeka na nową kopię. */
    suspend fun restore(content: BackupContent): RestoreResult = mutex.withLock { replaceWith(listOf(content)) }

    /** Odkłada obecny stan aut przed importem z pliku; wraca się do niego jak po odtworzeniu. */
    suspend fun keepOnPhone(carIds: Set<Long>) = mutex.withLock { carIds.forEach { putAside(it) } }

    /** To samo przed usunięciem auta, także pustego: jego danych nie ma już skąd wziąć. */
    suspend fun keepBeforeDelete(carId: Long) = mutex.withLock { putAside(carId, evenEmpty = true) }

    private suspend fun replaceWith(contents: List<BackupContent>): RestoreResult {
        try {
            val uids = contents.map { it.car.uid }
            repository.cars.first().filter { it.uid in uids }.forEach { putAside(it.id) }
            val ids = repository.restore(contents.sortedBy { it.car.id }.map { Snapshot(it.car, it.categories, it.entries, it.reminders, it.loan) })
            // Po powrocie jednego auta widać właśnie je; po powrocie wszystkich zostaje to, które było wybrane
            ids.singleOrNull()?.let(repository::select)
            // Odtworzone wpisy mogą mieć dawne kategorie; gdy nie ma czego proponować, nic się nie pokaże
            uids.forEach { settings.of(it).reviewCategories = true }
            // Odtworzone raty i terminy mogą być zaległe, choć dziś już sprawdzano
            settings.lastDailyCheck = null
        } catch (_: IOException) {
            return RestoreResult.Failed("Za mało miejsca w telefonie.")
        } catch (_: SQLException) {
            // Kopia wewnętrznie niespójna; baza wróciła do poprzedniego stanu
            return RestoreResult.Damaged
        }
        return RestoreResult.Done
    }

    /** Odkłada obecne wpisy auta do pliku w telefonie; zostaje pięć ostatnich stanów każdego auta. */
    private suspend fun putAside(carId: Long, evenEmpty: Boolean = false) {
        val current = repository.snapshot(carId)?.takeIf { it.hasData || evenEmpty } ?: return
        withContext(Dispatchers.IO) {
            safetyDir.mkdirs()
            val last = safetyDir.list().orEmpty().mapNotNull { it.substringBefore('.').substringBefore('-').toIntOrNull() }.maxOrNull() ?: 0
            File(safetyDir, "%06d-%s.json".format(last + 1, current.car.uid)).writeBytes(write(current, now()))
            safetyDir.listFiles().orEmpty().filter { carOf(it.name) == current.car.uid }.sortedByDescending { it.name }.drop(SAFETY_COPIES).forEach { it.delete() }
        }
    }

    /** Pliki sprzed obsługi kilku aut mają w nazwie samą kolejną liczbę. */
    private fun carOf(fileName: String) = fileName.removeSuffix(".json").substringAfter('-', Car.FIRST)

    /** False, gdy plik po drugiej stronie nie jest identyczny. Stare kopie usuwa dopiero po sprawdzeniu nowej. */
    private suspend fun send(token: String, folder: String, snapshot: Snapshot, name: String, kind: BackupKind, bytes: ByteArray): Boolean {
        val file = api.upload(token, folder, snapshot.car, name, kind, snapshot.entries.size, bytes)
        if (file.md5 != bytes.toByteString().md5().hex()) {
            ignoringDriveErrors { api.trash(token, file.id) }
            return false
        }
        // Kopia już jest; nieudane sprzątanie dokończy następna
        ignoringDriveErrors {
            val files = backups(token).filter { it.car == snapshot.car.uid }.map { DriveFileInfo(it.id, it.kind, it.createdAt, it.entryCount) }
            BackupPolicy.toDelete(files).forEach { api.trash(token, it) }
        }
        return true
    }

    private suspend fun backups(token: String) = api.list(token).filter { it.name.startsWith(PREFIX) }

    private inline fun ignoringDriveErrors(action: () -> Unit) = try {
        action()
    } catch (_: DriveException) {
        Unit
    }

    private sealed interface Answer<out T> {
        data class Ok<T>(val value: T) : Answer<T>
        data object NeedsConsent : Answer<Nothing>
        data class Failed(val reason: String) : Answer<Nothing>
    }

    /** Wykonuje [action] z ważnym tokenem. Odrzucony token wymienia raz na nowy. */
    private suspend fun <T> onDrive(action: suspend (String) -> T): Answer<T> {
        repeat(2) { attempt ->
            val token = when (val auth = withTimeoutOrNull(tokenWait) { token() } ?: AuthResult.Failed("usługi Google nie odpowiadają")) {
                is AuthResult.Token -> auth.value
                is AuthResult.NeedsConsent -> {
                    settings.driveNeedsConsent = true
                    return Answer.NeedsConsent
                }
                is AuthResult.Failed -> return Answer.Failed("Nie udało się połączyć z kontem Google: ${auth.reason}.")
            }
            try {
                val value = action(token)
                if (settings.driveNeedsConsent) settings.driveNeedsConsent = false
                return Answer.Ok(value)
            } catch (e: DriveException) {
                val noConsent = e.code == 403 && e.reason == "insufficientPermissions"
                if (!noConsent && (e.code != 401 || attempt > 0)) return Answer.Failed(describe(e))
                withTimeoutOrNull(tokenWait) { forgetToken(token) }
                if (noConsent) {
                    settings.driveNeedsConsent = true
                    return Answer.NeedsConsent
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note(e)
                return Answer.Failed(unexpected(e))
            }
        }
        error("Nieosiągalne: druga próba zawsze zwraca wynik")
    }

    private fun describe(e: DriveException): String = when {
        e.code == null -> "Brak połączenia z internetem."
        e.reason == "storageQuotaExceeded" -> "Na Dysku Google brakuje miejsca."
        e.code == 403 -> "Dysk Google odmówił dostępu${e.reason?.let { " ($it)" }.orEmpty()}."
        else -> "Dysk Google odpowiedział błędem ${e.code}. Spróbuj później."
    }

    private fun write(snapshot: Snapshot, at: Instant) =
        BackupFormat.write(snapshot.car, snapshot.categories, snapshot.entries, appVersion, at, snapshot.reminders, snapshot.loan)

    private fun name(kind: BackupKind, at: Instant): String {
        val suffix = if (kind == BackupKind.AKTUALIZACJA) "-przed-aktualizacja" else ""
        return "$PREFIX${TIME.format(at.atZone(zone))}$suffix.json"
    }

    private companion object {
        const val PREFIX = "autobudzet-"
        const val SAFETY_COPIES = 5
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    }
}
