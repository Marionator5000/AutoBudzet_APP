package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class BackupPolicyTest {
    private val now = Instant.parse("2026-12-23T08:00:00Z")

    private fun files(kind: BackupKind, count: Int) =
        (1..count).map { DriveFileInfo("$kind-$it", kind, now.minus(Duration.ofDays(it.toLong()))) }

    @Test
    fun `kopia powstaje tylko, gdy coś się zmieniło`() {
        assertTrue(BackupPolicy.shouldRun(dirtySince = now, entryCount = 1))
        assertFalse(BackupPolicy.shouldRun(dirtySince = null, entryCount = 1))
    }

    @Test
    fun `pusta aplikacja nigdy nie robi kopii`() = assertFalse(BackupPolicy.shouldRun(dirtySince = now, entryCount = 0))

    @Test
    fun `zostaje 10 codziennych i 3 sprzed aktualizacji`() {
        val files = (files(BackupKind.DZIENNA, 12) + files(BackupKind.AKTUALIZACJA, 5)).shuffled()
        assertEquals(setOf("DZIENNA-11", "DZIENNA-12", "AKTUALIZACJA-4", "AKTUALIZACJA-5"), BackupPolicy.toDelete(files).toSet())
        assertEquals(emptyList<String>(), BackupPolicy.toDelete(files(BackupKind.DZIENNA, 10)))
    }

    @Test
    fun `ostrzega, gdy zmiany czekają na kopię trzy dni`() {
        assertFalse(BackupPolicy.isStale(now.minus(Duration.ofHours(71)), now))
        assertTrue(BackupPolicy.isStale(now.minus(Duration.ofDays(3)), now))
    }

    @Test
    fun `miesiąc bez zmian to nie zaległość`() = assertFalse(BackupPolicy.isStale(dirtySince = null, now = now))
}
