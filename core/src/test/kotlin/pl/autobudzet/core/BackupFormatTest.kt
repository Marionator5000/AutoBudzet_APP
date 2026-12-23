package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BackupFormatTest {
    private val at = Instant.parse("2026-12-23T18:40:05Z")
    private val content = BackupContent(
        car = Car(1, "Moje auto „żółte”", FuelType.BENZYNA, 80000, "Marka", null, 2018, "XX 00000", null, 50500),
        categories = listOf(Category(1, "OC/AC", true), Category(9, "Winiety", false)),
        entries = listOf(
            refuel(1, "12-21", 84320, 44.1).copy(station = "Przy obwodnicy", missedPrevious = true, full = false),
            expense(2, "12-14", category = 9, km = 84000, description = "Czechy"), expense(3, "12-15"),
            service(4, "12-03", 83790, "Olej" to 26900L, "Filtr" to 4030L).copy(workshop = "Warsztat"),
        ),
        createdAt = at,
    )

    private fun write(content: BackupContent = this.content) =
        BackupFormat.write(content.car, content.categories, content.entries, appVersion = 3, at = content.createdAt)

    private fun text() = write().decodeToString()

    @Test
    fun `odczyt oddaje dokładnie to, co zapisano`() = assertEquals(ReadResult.Ok(content), BackupFormat.read(write()))

    @Test
    fun `plik jest zwykłym tekstem z polskimi literami`() {
        assertTrue(text().contains("Moje auto „żółte”"))
        assertTrue(text().contains("\"formatVersion\": 1"))
    }

    @Test
    fun `nieznane pole nie psuje odczytu`() =
        assertEquals(ReadResult.Ok(content), BackupFormat.read(text().replaceFirst("{", "{\"nowe\": 5,").toByteArray()))

    @Test
    fun `kopia z nowszej wersji jest rozpoznana, nawet gdy reszta wygląda inaczej`() {
        assertEquals(ReadResult.TooNew(appVersion = 500), BackupFormat.read("""{"formatVersion": 2, "appVersion": 500, "auta": []}""".toByteArray()))
    }

    @Test
    fun `ucięty, pusty i obcy plik są uszkodzone`() {
        val bytes = write()
        assertEquals(ReadResult.Damaged, BackupFormat.read(bytes.copyOf(bytes.size / 2)))
        assertEquals(ReadResult.Damaged, BackupFormat.read(ByteArray(0)))
        assertEquals(ReadResult.Damaged, BackupFormat.read("""{"proba":"AutoBudżet 0.001"}""".toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("BENZYNA", "WODA").toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("2026-12-21", "2026-13-41").toByteArray()))
    }
}
