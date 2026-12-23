package pl.autobudzet.app.ui

import android.provider.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.autobudzet.app.data.Look
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Reminder

class AppFlowTest : FlowTest() {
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

    @Test fun `pozostałe - z listy kategorii do podkategorii i własnej podkategorii`() {
        setUpCar()
        add("Pozostałe")
        waitFor("Opony i koła")
        rule.photo("lista-kategorii")
        tap("Opony i koła")
        waitFor("Wymiana sezonowa")
        rule.photo("lista-kategorii-otwarta")
        tap("Wymiana sezonowa")
        waitFor("Zapisz")
        waitFor("Zmień")
        type("Kwota, zł", "160")
        waitGone("Wpisz kwotę")
        tap("Zapisz")
        waitFor("160,00 zł")
        rule.onNodeWithText("Wymiana sezonowa").assertIsDisplayed()

        add("Pozostałe")
        waitFor("Akcesoria i wyposażenie")
        tap("Akcesoria i wyposażenie")
        waitFor("+ Własna")
        tap("+ Własna")
        waitFor("Nowa podkategoria")
        type("Nazwa", "Narty")
        tap("Dodaj")
        waitFor("Zapisz")
        type("Kwota, zł", "35")
        waitGone("Wpisz kwotę")
        tap("Zapisz")
        waitFor("195,00 zł")
        rule.onNodeWithText("Narty").assertIsDisplayed()
    }

    @Test fun `pozostałe - podpowiedź po wpisaniu słowa`() {
        setUpCar()
        add("Pozostałe")
        type("Szukaj", "przegląd")
        waitFor("Które z nich?")
        rule.photo("lista-podpowiedz")
        tap("Badanie techniczne")
        waitFor("Zapisz")
        waitFor("Ubezpieczenie i formalności")
        rule.photo("wydatek-z-kategoria")
    }

    @Test fun `jedna faktura z dwiema pozycjami`() {
        setUpCar()
        add("Pozostałe")
        type("Szukaj", "olej")
        waitFor("Wymiana oleju")
        tap("Wymiana oleju")
        waitFor("Zapisz")
        type("Kwota, zł", "380")
        tap("Dodaj pozycję")
        waitFor("Razem, zł")
        type("Co to było?", "wymiana opon")
        waitFor("Pasuje do")
        tap("Wymiana sezonowa")
        type("Kwota, zł", "200")
        waitGone("Wpisz kwotę pozycji „Wymiana sezonowa”")
        rule.photo("faktura")
        tap("Zapisz")
        waitFor("580,00 zł")
        rule.onNodeWithText("Wymiana oleju i wymiana sezonowa").assertIsDisplayed()
    }

    @Test fun `propozycje kategorii od historii do zapisania, a potem cofnięcie`() {
        setUpCar()
        runBlocking {
            val own = app.repository.addCategory("Gaśnica", BuiltInCategories.OTHER)!!
            app.repository.save(expense(0, LocalDate.of(2026, 1, 5), 8000, BuiltInCategories.OTHER, "Tablice"))
            app.repository.save(expense(0, LocalDate.of(2026, 1, 6), 120000, BuiltInCategories.TYRES))
            app.repository.save(expense(0, LocalDate.of(2026, 1, 7), 4500, own.id))
        }
        waitFor("Sprawdź propozycje")
        tap("Sprawdź propozycje")
        waitFor("Zapisz nowe kategorie")
        rule.photo("nowe-kategorie")
        assertEquals("aktualizacja nie może przerwać wyboru", true, app.formOpen.value)
        tap("Zakup opon")
        waitFor("Wybierz kategorię")
        tap("Felgi")
        waitFor("Zapisz nowe kategorie")
        tap("Zostaw, jak jest")
        waitFor("Zostawić dawne kategorie?")
        tap("Wróć")
        waitGone("Zostawić dawne kategorie?")
        tap("Zapisz nowe kategorie")
        waitGone("Zapisz nowe kategorie")
        waitFor("Felgi")
        waitGone("Sprawdź propozycje")
        val saved = runBlocking { app.repository.snapshot()!! }
        assertEquals(listOf(3008L, 5002L, 8000L), saved.entries.map { (it as Expense).items.single().categoryId })
        assertEquals("pusta dawna kategoria znika", 0, saved.categories.count { !it.builtIn })

        tap("Więcej")
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
        waitFor("3 wpisy, Stan z telefonu, sprzed odtworzenia lub importu")
        assertEquals(false, app.settings.reviewCategories)
    }

    @Test fun `z Więcej można dojść do kategorii i danych auta i wrócić`() {
        setUpCar()
        tap("Więcej")
        waitFor("Kategorie")
        tap("Kategorie")
        waitFor("Parkingi i opłaty drogowe")
        tap("Parkingi i opłaty drogowe")
        waitFor("Dodaj podkategorię")
        tap("Dodaj podkategorię")
        waitFor("Nowa podkategoria")
        type("Nazwa", "Winiety")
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
        waitFor("Kategorie")
        tap("Historia")
        waitFor("0,00 zł")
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
        waitFor("Kategorie")
        tap("Historia")
        waitFor("0,00 zł")
        waitGone("Wpis usunięty")
    }

    @Test fun `przebieg, data, godzina i kwota są w każdym formularzu w tym samym miejscu`() {
        setUpCar()
        add("Tankowanie")
        waitFor("Do pełna")
        assertEquals("tytuł mówi, co się dodaje", 1, rule.countText("Tankowanie"))
        fun tops() = listOf("Przebieg, km", "Data", "Godzina", "Kwota, zł").map { rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.topLeft }
        val refuel = tops()
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitForPlus()
        add("Myjnia")
        waitFor("Zmień")
        rule.photo("wydatek")
        assertEquals(refuel, tops())
        assertEquals(1, rule.countText("Wydatek"))
    }

    @Test fun `wygląd zmienia się od razu i zostaje zapamiętany`() {
        setUpCar()
        tap("Więcej")
        waitFor("Wygląd")
        rule.onNodeWithText("Jak telefon").performScrollTo().assertIsSelected()
        fun background() = rule.onRoot().captureToImage().toPixelMap()[3, 400]
        assertEquals(Color.White, background())
        rule.onNodeWithText("Ciemny").performClick()
        rule.waitUntil(5_000) { background() != Color.White }
        rule.onNodeWithText("Ciemny").assertIsSelected()
        assertEquals(Look.DARK, SettingsStore(app).look)
        rule.photo("wyglad")
        rule.onNodeWithText("Jasny").performClick()
        rule.waitUntil(5_000) { background() == Color.White }
        assertEquals(Look.LIGHT, SettingsStore(app).look)
    }

    @Test fun `myjnia z dymku - wystarczy kwota`() {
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

    @Test fun `zakładka Statystyki`() {
        setUpCar()
        tap("Statystyki")
        waitFor("Brak wpisów w tym okresie.")
        tap("Historia")
        waitFor("0,00 zł")
        addRefuel("80100", "240")
        tap("Statystyki")
        waitFor("Za mało danych. Potrzebne są dwa tankowania do pełna.")
        assertEquals(1, rule.countText("Paliwo i ładowanie"))
    }

    @Test fun `termin od dodania do zrobienia i wpisu w historii`() {
        setUpCar()
        tap("Terminy")
        waitFor("Dodaj termin")
        tap("Dodaj termin")
        waitFor("Nowy termin")
        tap("Olej i filtr")
        type("Przebieg, km", "95000")
        waitGone("Wpisz datę albo przebieg")
        rule.photo("nowy-termin")
        tap("Zapisz")
        waitFor("95 000 km")
        tap("Olej i filtr")
        waitFor("Zrobione")
        tap("Zrobione")
        waitFor("Dodać wpis do historii?")
        rule.photo("termin-zrobiony")
        tap("Dodaj wpis")
        waitFor("Zapisz")
        waitFor("Wymiana oleju")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Dodaj termin")
        assertEquals("następny termin: od planowanego przebiegu", 1, rule.countText("${LocalDate.now().plusMonths(12).let(Dates::full)} lub 110 000 km"))
    }


    /** Dodaje termin z datą na jutro; kalendarza systemu nie da się tu wyklikać, więc prosto do bazy. */
    private fun addTomorrow() = runBlocking {
        app.repository.save(Reminder(0, 1, "Przegląd", LocalDate.now().plusDays(1), null, 12, null))
        app.dailyCheck.run()
    }

    @Test fun `powiadomienie otwiera Terminy, ale nie zabiera niezapisanego wpisu`() {
        setUpCar()
        addTomorrow()
        val notification = notifications.allNotifications.single()
        assertEquals("Przegląd jutro", shadowOf(notification).contentTitle)
        add("Tankowanie")
        type("Przebieg, km", "80100")
        val intent = shadowOf(notification.contentIntent).savedIntent
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
        rule.waitForIdle()
        assertEquals("formularz zostaje", 1, rule.countText("Zapisz"))
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Odrzucić zmiany?")
        tap("Odrzuć")
        waitFor("Dodaj termin")
    }

    @Test fun `wyłączone powiadomienia są widoczne na liście terminów`() {
        setUpCar()
        addTomorrow()
        notifications.setNotificationsEnabled(false)
        tap("Terminy")
        waitFor("Powiadomienia są wyłączone")
        rule.photo("terminy-bez-powiadomien")
        tap("Włącz powiadomienia")
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(rule.activity).nextStartedActivity.action)
        notifications.setNotificationsEnabled(true)
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED).moveToState(Lifecycle.State.RESUMED)
        waitGone("Powiadomienia są wyłączone")
    }
}
