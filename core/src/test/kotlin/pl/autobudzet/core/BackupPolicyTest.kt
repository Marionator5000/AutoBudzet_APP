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
        (1..count).map { DriveFileInfo("$kind-$it", kind, now.minus(Duration.ofDays(it.toLong())), entryCount = 5) }

    @Test
    fun `kopia powstaje tylko, gdy coś się zmieniło`() {
        assertTrue(BackupPolicy.shouldRun(dirtySince = now, hasData = true))
        assertFalse(BackupPolicy.shouldRun(dirtySince = null, hasData = true))
    }

    @Test
    fun `pusta aplikacja nigdy nie robi kopii`() = assertFalse(BackupPolicy.shouldRun(dirtySince = now, hasData = false))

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

    @Test
    fun `historia przypomina o kopii, której nie ma, i o zaległej`() {
        fun notice(hasData: Boolean, last: Instant?, dirty: Instant?) = BackupPolicy.notice(hasData, last, dirty, now)
        assertEquals(BackupNotice.NONE, notice(hasData = false, last = null, dirty = now))
        assertEquals(BackupNotice.NEVER, notice(hasData = true, last = null, dirty = now))
        assertEquals(BackupNotice.NONE, notice(hasData = true, last = now, dirty = now))
        assertEquals(BackupNotice.STALE, notice(hasData = true, last = now.minus(Duration.ofDays(9)), dirty = now.minus(Duration.ofDays(4))))
        assertEquals(BackupNotice.NONE, notice(hasData = true, last = now.minus(Duration.ofDays(30)), dirty = null))
    }

    @Test
    fun `najpełniejsza kopia zostaje, choćby była najstarsza`() {
        val full = DriveFileInfo("pelna", BackupKind.DZIENNA, now.minus(Duration.ofDays(90)), entryCount = 200)
        val unknown = DriveFileInfo("bez-liczby", BackupKind.DZIENNA, now.minus(Duration.ofDays(91)), entryCount = null)
        assertEquals(listOf("bez-liczby"), BackupPolicy.toDelete(files(BackupKind.DZIENNA, 10) + full + unknown))
    }

    @Test
    fun `zmiana z datą w przyszłości to zepsuty zegar, więc ostrzega`() = assertTrue(BackupPolicy.isStale(now.plus(Duration.ofDays(400)), now))
}
