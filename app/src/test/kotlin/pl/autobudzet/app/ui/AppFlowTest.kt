package pl.autobudzet.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.MainActivity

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
        waitFor("Dane auta")
        type("Nazwa", "Moje auto")
        type("Przebieg, km", "80000")
        waitGone("Wpisz przebieg")
        tap("Zapisz")
        waitFor("Dodaj wpis")
    }

    private fun addRefuel(km: String, amount: String) {
        tap("Dodaj wpis")
        waitFor("Nowy wpis")
        type("Przebieg, km", km)
        type("Cena za litr, zł", "6,00")
        type("Kwota, zł", amount)
        waitFor("Litry (policzone)")
        tap("Zapisz")
        waitFor("Dodaj wpis")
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
        tap("Dodaj wpis")
        waitFor("Nowy wpis")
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
        tap("Dodaj wpis")
        tap("Wydatek")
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
        rule.photo("wiecej")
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
        waitFor("Dodaj wpis")
    }
}
