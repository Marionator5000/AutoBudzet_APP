package pl.autobudzet.app.ui

import android.app.NotificationManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.MainActivity

/** Cała aplikacja od pierwszego uruchomienia, na prawdziwej bazie w pamięci. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = OfflineApp::class, qualifiers = A41)
abstract class FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    protected fun waitFor(text: String) = rule.waitUntil(5_000) { rule.countText(text) > 0 }
    protected fun waitGone(text: String) = rule.waitUntil(5_000) { rule.countText(text) == 0 }
    protected fun tap(text: String) = rule.onNodeWithText(text).performClick()
    protected fun type(field: String, text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(field).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription(field).performTextInput(text)
    }

    protected fun setUpCar() {
        waitFor("Zacznij od nowa")
        tap("Zacznij od nowa")
        newCar("Moje auto", "80000")
    }

    /** Trzy kroki nowego auta, bez zakupu. */
    protected fun newCar(name: String, km: String) {
        waitFor("Wpisz nazwę auta")
        type("Nazwa", name)
        waitGone("Wpisz nazwę auta")
        tap("Dalej")
        type("Na początku, przy zakupie, km", km)
        waitGone("Wpisz przebieg")
        tap("Dalej")
        waitFor("Pomiń")
        tap("Pomiń")
        waitGone("Wpisz cenę auta")
        tap("Zapisz auto")
        waitForPlus()
        // Pasek u góry wczytuje się chwilę po ekranie
        waitFor(name)
    }

    protected fun waitForPlus() =
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Dodaj wpis").fetchSemanticsNodes().isNotEmpty() }

    protected fun icon(label: String) = rule.onNodeWithContentDescription(label)
    protected fun waitForIcon(label: String) = rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }

    /** Podgląd wpisu z historii. */
    protected fun open(text: String) {
        tap(text)
        waitForIcon("Popraw")
    }

    /** Od wpisu w historii do formularza. */
    protected fun edit(text: String) {
        open(text)
        editOpened()
    }

    /** „Zapisz” widać od razu, a pola dopiero, gdy formularz się wczyta. */
    protected fun editOpened() {
        icon("Popraw").performClick()
        waitForIcon("Data")
    }

    protected fun delete(text: String) {
        open(text)
        icon("Usuń").performClick()
        waitFor("Usunąć ten wpis?")
        tap("Usuń")
    }

    protected fun add(what: String) {
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        waitFor("Pozostałe")
        rule.onAllNodesWithText(what).onLast().performClick()
        if (what == "Pozostałe") return waitFor("Wybierz kategorię")
        // „Zapisz” widać od razu, a aparat dopiero, gdy formularz się wczyta
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Odczytaj aparatem").fetchSemanticsNodes().isNotEmpty() }
    }

    protected fun addRefuel(km: String, amount: String) {
        add("Tankowanie")
        type("Przebieg, km", km)
        type("Cena za litr, zł", "6,00")
        type("Kwota, zł", amount)
        waitFor("Litry (policzone)")
        tap("Zapisz")
        waitForPlus()
    }

    protected val app get() = rule.activity.application as OfflineApp
    protected val notifications get() = shadowOf(app.getSystemService(NotificationManager::class.java))
}
