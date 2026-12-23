package pl.autobudzet.core

import java.time.Duration
import java.time.Instant

enum class BackupKind { DZIENNA, AKTUALIZACJA }

data class DriveFileInfo(val id: String, val kind: BackupKind, val createdAt: Instant)

/** Kiedy robić kopię, co usuwać i kiedy ostrzegać. */
object BackupPolicy {
    private val keep = mapOf(BackupKind.DZIENNA to 10, BackupKind.AKTUALIZACJA to 3)
    private val staleAfter = Duration.ofDays(3)

    /** Pusta aplikacja nie robi kopii nigdy: świeża instalacja nie może wypchnąć dobrych danych. */
    fun shouldRun(dirtySince: Instant?, entryCount: Int): Boolean = dirtySince != null && entryCount > 0

    /** Najstarsze ponad limit, liczone osobno dla każdego rodzaju. */
    fun toDelete(files: List<DriveFileInfo>): List<String> =
        files.groupBy { it.kind }.flatMap { (kind, ofKind) ->
            ofKind.sortedByDescending { it.createdAt }.drop(keep.getValue(kind)).map { it.id }
        }

    /** Zmiany, których nie ma w żadnej kopii, czekają już co najmniej trzy dni. */
    fun isStale(dirtySince: Instant?, now: Instant): Boolean =
        dirtySince != null && Duration.between(dirtySince, now) >= staleAfter
}
