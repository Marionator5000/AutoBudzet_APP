package pl.autobudzet.app.drive

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import pl.autobudzet.core.BackupKind
import java.time.Instant

class DriveApiTest {
    private val drive = FakeDrive()
    private lateinit var api: DriveApi

    @Before fun start() {
        drive.server.start()
        api = DriveApi(OkHttpClient(), drive.server.url("/"))
    }

    @After fun stop() = drive.server.close()

    private fun upload(name: String = "kopia.json", kind: BackupKind = BackupKind.DZIENNA) =
        runBlocking { api.upload("token", name, kind, entryCount = 7, "zażółć".toByteArray()) }

    @Test fun `tworzy folder AutoBudżet_APP, gdy go nie ma`() {
        upload()
        assertEquals(listOf("AutoBudżet_APP"), drive.folders.map { it.name })
        assertEquals(drive.folders.single().id, drive.files.single().parent)
    }

    @Test fun `używa istniejącego folderu`() {
        upload()
        upload("druga.json")
        assertEquals(1, drive.folders.size)
    }

    @Test fun `zwraca opis wysłanego pliku i zapisuje rodzaj kopii`() {
        val file = upload("kopia.json", BackupKind.AKTUALIZACJA)
        assertEquals("AKTUALIZACJA", drive.files.single().kind)
        assertEquals("kopia.json", file.name)
        assertEquals(BackupKind.AKTUALIZACJA, file.kind)
        assertEquals(drive.now, file.createdAt)
        assertEquals(7, file.entryCount)
        assertEquals(FakeDrive.md5("zażółć".toByteArray()), file.md5)
    }

    @Test fun `lista przechodzi przez wszystkie strony, od najnowszej`() {
        drive.pageSize = 2
        listOf(3, 1, 5, 2, 4).forEach { drive.addFile("k$it", "DZIENNA", Instant.parse("2026-12-0${it}T08:00:00Z")) }
        assertEquals(listOf("k5", "k4", "k3", "k2", "k1"), runBlocking { api.list("token") }.map { it.name })
    }

    @Test fun `pobiera plik i przenosi go do kosza`() = runBlocking {
        val file = upload()
        assertArrayEquals("zażółć".toByteArray(), api.download("token", file.id))
        api.trash("token", file.id)
        assertEquals(emptyList<DriveFile>(), api.list("token"))
    }

    @Test fun `odmowa dostępu podaje kod błędu`() {
        val e = assertThrows(DriveException::class.java) { runBlocking { api.list("inny-token") } }
        assertEquals(401, e.code)
    }

    @Test fun `zerwane połączenie daje błąd bez kodu`() {
        drive.dropConnectionOnUpload = true
        val e = assertThrows(DriveException::class.java) { upload() }
        assertNull(e.code)
    }

    @Test fun `odpowiedź, której nie da się odczytać, daje błąd bez kodu`() {
        drive.garbage = true
        val e = assertThrows(DriveException::class.java) { runBlocking { api.list("token") } }
        assertNull(e.code)
    }
}
