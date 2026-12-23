package pl.autobudzet.core

import java.time.Duration
import java.time.Instant

enum class BackupKind { DZIENNA, AKTUALIZACJA }

/** [entryCount] jest puste w plikach, które nie mają tej informacji. */
data class DriveFileInfo(val id: String, val kind: BackupKind, val createdAt: Instant, val entryCount: Int?)

/** Co historia ma powiedzieć o kopii. */
enum class BackupNotice { NONE, NEVER, STALE }

/** Kiedy robić kopię, co usuwać i kiedy ostrzegać. */
object BackupPolicy {
    private val keep = mapOf(BackupKind.DZIENNA to 10, BackupKind.AKTUALIZACJA to 3)
    private val staleAfter = Duration.ofDays(3)

    /** Puste auto nie ma kopii nigdy: świeża instalacja nie może wypchnąć dobrych danych. */
    fun shouldRun(dirtySince: Instant?, hasData: Boolean): Boolean = dirtySince != null && hasData

    /**
     * Najstarsze ponad limit, liczone osobno dla każdego rodzaju. Kopia z największą liczbą wpisów zostaje zawsze:
     * dziesięć kopii prawie pustej aplikacji nie może wypchnąć pełnej historii.
     */
    fun toDelete(files: List<DriveFileInfo>): List<String> {
        val fullest = files.filter { it.entryCount != null }.maxWithOrNull(compareBy({ it.entryCount }, { it.createdAt }))
        return files.groupBy { it.kind }.flatMap { (kind, ofKind) ->
            ofKind.sortedByDescending { it.createdAt }.drop(keep.getValue(kind))
        }.filter { it != fullest }.map { it.id }
    }

    /** Zmiany, których nie ma w żadnej kopii, czekają co najmniej trzy dni. Data z przyszłości to przestawiony zegar. */
    fun isStale(dirtySince: Instant?, now: Instant): Boolean =
        dirtySince != null && (dirtySince > now || Duration.between(dirtySince, now) >= staleAfter)

    fun notice(hasData: Boolean, lastBackupAt: Instant?, dirtySince: Instant?, now: Instant): BackupNotice = when {
        !hasData -> BackupNotice.NONE
        lastBackupAt == null -> BackupNotice.NEVER
        isStale(dirtySince, now) -> BackupNotice.STALE
        else -> BackupNotice.NONE
    }
}
