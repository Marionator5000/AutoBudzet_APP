package pl.autobudzet.app.drive

import java.time.Instant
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
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType

class DriveApiTest {
    private val drive = FakeDrive()
    private lateinit var api: DriveApi

    @Before fun start() {
        drive.server.start()
        api = DriveApi(OkHttpClient(), drive.server.url("/"))
    }

    @After fun stop() = drive.server.close()

    private fun upload(name: String = "kopia.json", kind: BackupKind = BackupKind.DZIENNA) =
        runBlocking { api.upload("token", folder(), car, name, kind, entryCount = 7, "zażółć".toByteArray()) }

    private val car = Car(1, "Moje auto", FuelType.BENZYNA, 0)
    private fun folder(car: Car = this.car) = runBlocking { api.carFolder("token", api.rootFolder("token"), car) }

    @Test fun `tworzy folder AutoBudżet_APP, a w nim folder auta`() {
        upload()
        assertEquals(listOf("AutoBudżet_APP" to null, "Moje auto" to drive.folders[0].id), drive.folders.map { it.name to it.parent })
        assertEquals(drive.folders[1].id, drive.files.single().parent)
        assertEquals("auto-1" to "Moje auto", drive.files.single().run { car to description })
    }

    @Test fun `każde auto ma swój folder, a po zmianie nazwy ten sam, z nową nazwą`() {
        val first = folder()
        val second = folder(Car(2, "AutoBudżet_APP", FuelType.DIESEL, 0, uid = "b"))
        assertEquals(first, folder(car.copy(name = "Czerwone")))
        assertEquals(second, folder(Car(2, "Moje auto", FuelType.DIESEL, 0, uid = "b")))
        assertEquals(listOf("AutoBudżet_APP", "Czerwone", "Moje auto"), drive.folders.map { it.name })
    }

    @Test fun `używa istniejącego folderu`() {
        upload()
        upload("druga.json")
        assertEquals(2, drive.folders.size)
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
