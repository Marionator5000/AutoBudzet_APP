package pl.autobudzet.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.MainActivity
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType
import java.time.Instant

/** Cała aplikacja od pierwszego uruchomienia, na prawdziwej bazie w pamięci. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = OfflineApp::class, qualifiers = A41)
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntil(5_000) { rule.countText(text) > 0 }
    private fun waitGone(text: String) = rule.waitUntil(5_000) { rule.countText(text) == 0 }
    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun type(field: String, text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(field).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription(field).performTextInput(text)
    }

    private fun setUpCar() {
        waitFor("Zacznij od nowa")
        tap("Zacznij od nowa")
        waitFor("Wpisz nazwę auta")
        type("Nazwa", "Moje auto")
        type("Przebieg, km", "80000")
        waitGone("Wpisz przebieg")
        tap("Zapisz")
        waitForPlus()
    }

    private fun waitForPlus() =
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Dodaj wpis").fetchSemanticsNodes().isNotEmpty() }

    private fun add(what: String) {
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        waitFor("Inny wydatek")
        rule.onAllNodesWithText(what).onLast().performClick()
        waitFor("Nowy wpis")
    }

    private fun addRefuel(km: String, amount: String) {
        add("Tankowanie")
        type("Przebieg, km", km)
        type("Cena za litr, zł", "6,00")
        type("Kwota, zł", amount)
        waitFor("Litry (policzone)")
        tap("Zapisz")
        waitForPlus()
    }

    @Test fun `od pierwszego uruchomienia do spalania, usunięcia i cofnięcia`() {
        setUpCar()
        rule.photo("przeplyw-pusta-historia")
        addRefuel("80100", "240")
        waitFor("240,00")
        addRefuel("80600", "210")
        waitFor("450,00 zł")
        rule.onNodeWithText("7,0 l/100 km", substring = true).assertIsDisplayed()

        tap("210,00")
        waitFor("80600")
        rule.onNodeWithContentDescription("Przebieg, km").assertTextContains("80600")
        tap("Usuń")
        waitFor("Usunąć ten wpis?")
        rule.onAllNodesWithText("Usuń")[1].performClick()
        waitFor("240,00 zł")
        rule.onNodeWithText("Wpis usunięty").assertIsDisplayed()
        tap("Cofnij")
        waitFor("450,00 zł")
    }

    @Test fun `przełączanie rodzaju wpisu nie gubi tego, co wpisano`() {
        setUpCar()
        add("Tankowanie")
        type("Przebieg, km", "80100")
        tap("Wydatek")
        waitFor("Kategoria")
        rule.photo("wydatek")
        tap("Serwis")
        waitFor("Co zrobiono")
        rule.photo("serwis")
        tap("Tankowanie")
        waitFor("Do pełna")
        rule.onNodeWithContentDescription("Przebieg, km").assertTextContains("80100")
    }

    @Test fun `wydatek z własną kategorią`() {
        setUpCar()
        add("Inny wydatek")
        waitFor("Kategoria")
        type("Kwota, zł", "35")
        tap("+ Własna")
        waitFor("Nowa kategoria")
        type("Nazwa kategorii", "Winiety")
        tap("Dodaj")
        waitGone("Wybierz kategorię")
        tap("Zapisz")
        waitFor("35,00 zł")
        rule.onNodeWithText("Winiety").assertIsDisplayed()
    }

    @Test fun `z Więcej można dojść do kategorii i danych auta i wrócić`() {
        setUpCar()
        tap("Więcej")
        waitFor("Kategorie wydatków")
        tap("Kategorie wydatków")
        waitFor("Dodaj kategorię")
        tap("Dodaj kategorię")
        waitFor("Nowa kategoria")
        type("Nazwa kategorii", "Winiety")
        tap("Dodaj")
        waitFor("Winiety")
        rule.photo("kategorie")
        tap("Usuń")
        waitGone("Winiety")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Dane auta")
        tap("Dane auta")
        waitFor("80000")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Kategorie wydatków")
        tap("Historia")
        waitFor("0,00 zł")
    }

    private val app get() = rule.activity.application as OfflineApp

    @Test fun `kopia na żądanie, a potem odtworzenie po usunięciu wpisu`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("Wpisy nie mają jeszcze kopii")
        tap("Przejdź do kopii")
        waitFor("Zrób kopię teraz")
        tap("Zrób kopię teraz")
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
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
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
        rule.onNodeWithText("21.12, 6,9 l/100 km").assertIsDisplayed()
    }

    @Test fun `odtworzenie pyta, gdy są już wpisy`() {
        setUpCar()
        addRefuel("80100", "240")
        app.backups
        app.drive.addFile(
            "autobudzet-a.json", "DZIENNA", Instant.now(),
            BackupFormat.write(Car(1, "Z kopii", FuelType.BENZYNA, 80000), categories, sampleEntries, 4, Instant.now()),
        )
        tap("Więcej")
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("dziś, ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("dziś, ", substring = true).performClick()
        waitFor("Zastąpić obecne wpisy?")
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

    @Test fun `zapisanie wydatku nie gubi zaczętego tankowania`() {
        setUpCar()
        add("Tankowanie")
        type("Przebieg, km", "80100")
        tap("Wydatek")
        type("Kwota, zł", "35")
        tap("Myjnia")
        waitGone("Wybierz kategorię")
        tap("Zapisz")
        waitFor("Wydatek zapisany. Dokończ jeszcze tankowanie.")
        waitFor("80100")
        type("Cena za litr, zł", "6,00")
        type("Kwota, zł", "240")
        waitFor("Litry (policzone)")
        tap("Zapisz")
        waitFor("275,00 zł")
    }

    @Test fun `powrót z pustego wydatku pyta o zaczęte tankowanie`() {
        setUpCar()
        add("Tankowanie")
        type("Przebieg, km", "80100")
        tap("Wydatek")
        waitFor("Kategoria")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Odrzucić zmiany?")
    }

    @Test fun `cofnięcie usunięcia znika po przejściu na inny ekran`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        tap("240,00")
        waitFor("80100")
        tap("Usuń")
        waitFor("Usunąć ten wpis?")
        rule.onAllNodesWithText("Usuń")[1].performClick()
        waitFor("Wpis usunięty")
        tap("Więcej")
        waitFor("Kategorie wydatków")
        tap("Historia")
        waitFor("0,00 zł")
        waitGone("Wpis usunięty")
    }

    @Test fun `przebieg, data i kwota są w każdym formularzu w tym samym miejscu`() {
        setUpCar()
        add("Tankowanie")
        waitFor("Do pełna")
        fun tops() = listOf("Przebieg, km", "Data", "Kwota, zł").map { rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.topLeft }
        val refuel = tops()
        tap("Wydatek")
        waitFor("Kategoria")
        assertEquals(refuel, tops())
        tap("Serwis")
        waitFor("Co zrobiono")
        assertEquals(refuel, tops())
    }

    @Test fun `szybki wydatek z listy - wystarczy kwota`() {
        setUpCar()
        add("Myjnia")
        type("Kwota, zł", "35")
        waitGone("Wpisz kwotę")
        tap("Zapisz")
        waitFor("35,00 zł")
        rule.onNodeWithText("Myjnia").assertIsDisplayed()
    }

    @Test fun `podejrzany przebieg pyta przed zapisem, dawny nie`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        add("Tankowanie")
        type("Przebieg, km", "90100")
        type("Cena za litr, zł", "6,00")
        type("Kwota, zł", "60")
        waitFor("Litry (policzone)")
        tap("Zapisz")
        waitFor("Zapisać taki przebieg?")
        rule.photo("podejrzany-przebieg")
        tap("Popraw")
        waitGone("Zapisać taki przebieg?")
        tap("Zapisz")
        waitFor("Zapisać taki przebieg?")
        tap("Zapisz mimo to")
        waitFor("300,00 zł")
    }

    @Test fun `kopia na żądanie kończy się także po wyjściu z Więcej`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        tap("Więcej")
        waitFor("Zrób kopię teraz")
        app.drive.onUpload = { Thread.sleep(700) }
        tap("Zrób kopię teraz")
        tap("Historia")
        rule.waitUntil(5_000) { app.settings.lastBackupAt != null }
        tap("Więcej")
        waitFor("Kopia gotowa.")
    }
}
