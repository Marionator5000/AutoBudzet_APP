package pl.autobudzet.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType

/** Kopie, odtwarzanie i pliki CSV. */
class DataFlowTest : FlowTest() {
    @Test fun `kopia na żądanie, a potem odtworzenie po usunięciu wpisu`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("Wpisy nie mają jeszcze kopii")
        tap("Przejdź do kopii")
        waitFor("Zrób teraz")
        tap("Zrób teraz")
        waitFor("Kopia gotowa.")
        rule.photo("wiecej")
        tap("Historia")
        waitFor("240,00")
        rule.waitUntil(5_000) { rule.countText("Wpisy nie mają jeszcze kopii") == 0 }
        tap("240,00")
        waitFor("80100")
        tap("Usuń")
        waitFor("Usunąć ten wpis?")
        rule.onAllNodesWithText("Usuń")[1].performClick()
        waitFor("0,00 zł")
        tap("Więcej")
        waitFor("Odtwórz")
        tap("Odtwórz")
        waitFor("Wybierz kopię. Najnowsza jest na górze.")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("dziś, ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.photo("odtwarzanie")
        rule.onNodeWithText("dziś, ", substring = true).performClick()
        waitFor("240,00")
    }

    @Test fun `nowy telefon - odtworzenie od razu po instalacji`() {
        val car = Car(1, "Z kopii", FuelType.BENZYNA, 80000)
        app.backups // uruchamia Dysk w pamięci
        app.drive.addFile("autobudzet-a.json", "DZIENNA", Instant.now(), BackupFormat.write(car, categories, sampleEntries, 4, Instant.now()))
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("dziś, ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("dziś, ", substring = true).performClick()
        waitFor("268,13")
        rule.onNodeWithText("6,9\u00A0l/100\u00A0km", substring = true).assertIsDisplayed()
    }

    @Test fun `odtworzenie pyta, gdy są już wpisy`() {
        setUpCar()
        addRefuel("80100", "240")
        app.backups
        val car = runBlocking { app.repository.car.first()!! }
        app.drive.addFile("autobudzet-a.json", "DZIENNA", Instant.now(), BackupFormat.write(car, categories, sampleEntries, 4, Instant.now()), car = car.uid)
        tap("Więcej")
        waitFor("Odtwórz")
        tap("Odtwórz")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("dziś, ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("dziś, ", substring = true).performClick()
        waitFor("Zastąpić wpisy auta Moje auto?")
        tap("Zastąp")
        waitFor("268,13")
    }

    @Test fun `brak kopii i brak internetu to dwa różne komunikaty`() {
        app.backups
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
        waitFor("Na Dysku nie ma jeszcze żadnej kopii.")
        app.drive.server.close()
        tap("Odśwież")
        waitFor("Brak połączenia z internetem.")
    }

    @Test fun `kopia na żądanie kończy się także po wyjściu z Więcej`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        tap("Więcej")
        waitFor("Zrób teraz")
        app.drive.onUpload = { Thread.sleep(700) }
        tap("Zrób teraz")
        tap("Historia")
        rule.waitUntil(5_000) { app.drive.files.isNotEmpty() }
        tap("Więcej")
        waitFor("Kopia gotowa.")
    }

    /** Odpowiada za systemowe okno wyboru pliku. */

    private fun choose(file: File) {
        rule.waitUntil(5_000) { shadowOf(rule.activity).peekNextStartedActivityForResult() != null }
        val request = shadowOf(rule.activity).nextStartedActivityForResult
        chosen = request.intent
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))) }
    }

    private var chosen: Intent? = null

    @Test fun `zapis do CSV, usunięcie wpisu i wczytanie go z powrotem`() {
        setUpCar()
        addRefuel("80100", "240")
        tap("Więcej")
        waitFor("Plik CSV")
        rule.onNodeWithText("Plik CSV").performScrollTo().performClick()
        rule.onNodeWithText("Zapisz").performScrollTo().performClick()
        val file = File(app.cacheDir, "wpisy.csv").apply { writeText("dłuższa stara treść, której nie może zostać ani kawałek ".repeat(20)) }
        choose(file)
        assertEquals("AutoBudzet-${LocalDate.now()}.csv", chosen?.getStringExtra(Intent.EXTRA_TITLE))
        waitFor("Zapisano 1 wpis")
        assertEquals(2, file.readLines().size)

        tap("Historia")
        waitFor("240,00")
        tap("240,00")
        waitFor("Usuń")
        tap("Usuń")
        waitFor("Usunąć ten wpis?")
        rule.onAllNodesWithText("Usuń")[1].performClick()
        waitFor("0,00 zł")

        tap("Więcej")
        waitFor("Plik CSV")
        rule.onNodeWithText("Plik CSV").performScrollTo().performClick()
        rule.onNodeWithText("Wczytaj").performScrollTo().performClick()
        waitFor("Wybierz plik")
        assertEquals("aktualizacja nie może przerwać importu", true, app.formOpen.value)
        tap("Wybierz plik")
        choose(file)
        waitFor("Dodaj 1 wpis")
        rule.photo("import")
        tap("Dodaj 1 wpis")
        waitFor("Gotowe. Dodano 1 wpis.")
        tap("Przejdź do historii")
        waitFor("240,00")
    }

    @Test fun `import można cofnąć przez Odtwórz z kopii`() {
        setUpCar()
        addRefuel("80100", "240")
        val file = File(app.cacheDir, "nowe.csv").apply { writeText("rodzaj;data;przebieg_km;kwota_zl;kategoria\nwydatek;2026-01-02;;77,00;Parking\nwydatek;2026-01-03;;78,00;Narty\n") }
        tap("Więcej")
        waitFor("Plik CSV")
        rule.onNodeWithText("Plik CSV").performScrollTo().performClick()
        rule.onNodeWithText("Wczytaj").performScrollTo().performClick()
        waitFor("Wybierz plik")
        tap("Wybierz plik")
        choose(file)
        waitFor("Dodaj 2 wpisy")
        assertEquals(1, rule.countText("Nowe podkategorie: Narty."))
        tap("Dodaj 2 wpisy")
        waitFor("Gotowe. Dodano 2 wpisy.")
        tap("Przejdź do historii")
        waitFor("77,00")

        tap("Więcej")
        waitFor("Odtwórz")
        tap("Odtwórz")
        val note = "1 wpis, Stan z telefonu, sprzed odtworzenia lub importu"
        waitFor(note)
        tap(note)
        waitFor("Zastąpić wpisy auta Moje auto?")
        tap("Zastąp")
        waitFor("240,00")
        waitGone("77,00")
    }

    @Test fun `komunikat o kopii znika, gdy przestaje być prawdą`() {
        setUpCar()
        addRefuel("80100", "240")
        tap("Więcej")
        waitFor("Zrób teraz")
        tap("Zrób teraz")
        waitFor("Kopia gotowa.")
        addRefuel("80500", "150")
        tap("Więcej")
        waitFor("Zrób teraz")
        waitGone("Kopia gotowa.")
        assertEquals(0, rule.countText("Kopia gotowa."))
    }
}
