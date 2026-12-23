package pl.autobudzet.app.drive

import android.database.SQLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.data.Snapshot
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BackupKind
import pl.autobudzet.core.BackupPolicy
import pl.autobudzet.core.DriveFileInfo
import pl.autobudzet.core.ReadResult
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
data class LocalCopy(val name: String, val createdAt: Instant, val entryCount: Int)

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
) {
    // Kopia z tła i kopia na żądanie nie mogą iść naraz
    private val mutex = Mutex()
    private val safetyDir = File(filesDir, "przed-odtworzeniem")

    /** [force] robi kopię także wtedy, gdy nic się nie zmieniło; pustej aplikacji nie kopiuje nigdy. */
    suspend fun backup(kind: BackupKind, force: Boolean = false): BackupResult = mutex.withLock {
        val seenChange = settings.changeId
        val snapshot = repository.snapshot() ?: return BackupResult.NothingToDo
        val needed = BackupPolicy.shouldRun(settings.dirtySince, snapshot.entries.size)
        if (snapshot.entries.isEmpty() || !needed && !force) return BackupResult.NothingToDo
        val at = now()
        val bytes = write(snapshot, at)
        val result = onDrive { token ->
            // Kopia bez zmian zajęłaby miejsce starszej, więc powstaje tylko, gdy na Dysku nie ma żadnej
            if (!needed && kind == BackupKind.DZIENNA && backups(token).isNotEmpty()) return@onDrive BackupResult.UpToDate
            if (send(token, name(kind, at), kind, snapshot.entries.size, bytes)) BackupResult.Done else null
        }
        when (result) {
            is Answer.Ok -> {
                if (result.value == BackupResult.Done) settings.markBackedUp(seenChange, at)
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

    /** Zastępuje wszystkie dane treścią kopii. Obecny stan zostaje w pliku w telefonie. */
    suspend fun restore(id: String): RestoreResult = mutex.withLock {
        val bytes = when (val result = onDrive { api.download(it, id) }) {
            is Answer.Ok -> result.value
            Answer.NeedsConsent -> return RestoreResult.NeedsConsent
            is Answer.Failed -> return RestoreResult.Failed(result.reason)
        }
        val (result, createdAt) = replaceWith(bytes)
        if (result == RestoreResult.Done) settings.markBackedUp(settings.changeId, createdAt!!)
        result
    }

    /** Stany sprzed ostatnich odtworzeń, od najnowszego. */
    fun localCopies(): List<LocalCopy> = safetyDir.listFiles().orEmpty().sortedByDescending { it.name }.mapNotNull { file ->
        val content = (BackupFormat.read(file.readBytes()) as? ReadResult.Ok)?.content
        content?.let { LocalCopy(file.name, it.createdAt, it.entries.size) }
    }

    /** Przywraca stan sprzed odtworzenia. Nie ma go na Dysku, więc czeka na nową kopię. */
    suspend fun restoreLocal(name: String): RestoreResult = mutex.withLock {
        val bytes = try {
            withContext(Dispatchers.IO) { File(safetyDir, name).readBytes() }
        } catch (_: IOException) {
            return RestoreResult.Damaged
        }
        replaceWith(bytes).first
    }

    /** Odkłada obecny stan przed importem z pliku; wraca się do niego jak po odtworzeniu. */
    suspend fun keepOnPhone() = mutex.withLock { putAside() }

    /** Zwraca wynik i chwilę, z której pochodzą odtworzone dane. */
    private suspend fun replaceWith(bytes: ByteArray): Pair<RestoreResult, Instant?> {
        val content = when (val result = BackupFormat.read(bytes)) {
            is ReadResult.Ok -> result.content
            is ReadResult.TooNew -> return RestoreResult.TooNew to null
            ReadResult.Damaged -> return RestoreResult.Damaged to null
        }
        try {
            putAside()
            repository.replaceAll(Snapshot(content.car, content.categories, content.entries, content.reminders, content.loan))
            // Odtworzone wpisy mogą mieć dawne kategorie; gdy nie ma czego proponować, nic się nie pokaże
            settings.reviewCategories = true
            // Odtworzone raty i terminy mogą być zaległe, choć dziś już sprawdzano
            settings.lastDailyCheck = null
        } catch (_: IOException) {
            return RestoreResult.Failed("Za mało miejsca w telefonie.") to null
        } catch (_: SQLException) {
            // Kopia wewnętrznie niespójna; baza wróciła do poprzedniego stanu
            return RestoreResult.Damaged to null
        }
        return RestoreResult.Done to content.createdAt
    }

    /** Odkłada obecne wpisy do pliku w telefonie; zostaje pięć ostatnich. */
    private suspend fun putAside() {
        val current = repository.snapshot()?.takeIf { it.entries.isNotEmpty() } ?: return
        withContext(Dispatchers.IO) {
            safetyDir.mkdirs()
            val last = safetyDir.list().orEmpty().mapNotNull { it.substringBefore('.').toIntOrNull() }.maxOrNull() ?: 0
            File(safetyDir, "%06d.json".format(last + 1)).writeBytes(write(current, now()))
            safetyDir.listFiles().orEmpty().sortedByDescending { it.name }.drop(SAFETY_COPIES).forEach { it.delete() }
        }
    }

    /** False, gdy plik po drugiej stronie nie jest identyczny. Stare kopie usuwa dopiero po sprawdzeniu nowej. */
    private suspend fun send(token: String, name: String, kind: BackupKind, entryCount: Int, bytes: ByteArray): Boolean {
        val file = api.upload(token, name, kind, entryCount, bytes)
        if (file.md5 != bytes.toByteString().md5().hex()) {
            ignoringDriveErrors { api.trash(token, file.id) }
            return false
        }
        // Kopia już jest; nieudane sprzątanie dokończy następna
        ignoringDriveErrors {
            val files = backups(token).map { DriveFileInfo(it.id, it.kind, it.createdAt, it.entryCount) }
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
            val token = when (val auth = token()) {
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
                forgetToken(token)
                if (noConsent) {
                    settings.driveNeedsConsent = true
                    return Answer.NeedsConsent
                }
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
