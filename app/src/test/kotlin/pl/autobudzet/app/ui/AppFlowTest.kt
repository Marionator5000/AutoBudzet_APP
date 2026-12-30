package pl.autobudzet.app.ui

import android.Manifest
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ScannedLine

class AppFlowTest : FlowTest() {
    @Test fun `od pierwszego uruchomienia do spalania, usunięcia i cofnięcia`() {
        setUpCar()
        rule.photo("przeplyw-pusta-historia")
        addRefuel("80100", "240")
        waitFor("240,00")
        addRefuel("80600", "210")
        waitFor("450,00 zł")
        rule.onNodeWithText("7,0\u00A0l/100\u00A0km", substring = true).assertIsDisplayed()

        open("210,00")
        waitFor("500 km")
        waitFor("7,0 l/100 km")
        rule.photo("podglad-bez-baku")
        icon("Usuń").performClick()
        waitFor("Usunąć ten wpis?")
        tap("Usuń")
        waitFor("240,00 zł")
        // Pasek pokazuje się chwilę po tym, jak wpis zniknie z listy
        waitFor("Wpis usunięty")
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

    @Test fun `ubezpieczenie to jedna pozycja, w której zaznacza się zakres`() {
        setUpCar()
        add("Pozostałe")
        waitFor("Ubezpieczenie i formalności")
        tap("Ubezpieczenie i formalności")
        waitFor("Ubezpieczenie")
        assertEquals("nie ma już osobnych pozycji", 0, rule.countText("Assistance"))
        rule.photo("lista-ubezpieczenie")
        tap("Ubezpieczenie")
        waitFor("Co obejmuje?")
        tap("OC")
        tap("AC")
        tap("Assistance")
        waitFor("✓ Assistance")
        type("Kwota, zł", "2400")
        waitGone("Wpisz kwotę")
        rule.photo("ubezpieczenie")
        tap("Zapisz")
        waitFor("Ubezpieczenie OC, AC, Assistance")
        rule.photo("historia-ubezpieczenie")
    }

    @Test fun `jedna faktura z dwiema pozycjami`() {
        setUpCar()
        add("Pozostałe")
        type("Szukaj", "olej")
        waitFor("Wymiana oleju")
        tap("Wymiana oleju")
        waitFor("Zapisz")
        type("Kwota, zł", "380")
        waitGone("Wpisz kwotę")
        tap("Dodaj pozycję")
        waitFor("Dopisane")
        icon("Wymiana sezonowa").performScrollTo().performClick()
        tap("Dalej, 2 pozycje")
        type("Kwota: Wymiana sezonowa", "200")
        waitFor("580,00")
        rule.photo("faktura")
        tap("Zapisz")
        waitFor("580,00 zł")
        rule.onNodeWithText("Wymiana oleju i wymiana sezonowa").assertIsDisplayed()
    }

    @Test fun `faktura z serwisu od plusa do podglądu`() {
        setUpCar()
        add("Pozostałe")
        waitFor("Serwis i naprawy")
        tap("Serwis i naprawy")
        waitFor("Kilka rzeczy z faktury")
        rule.photo("lista-serwis")
        tap("Kilka rzeczy z faktury")
        waitFor("Co było zrobione?")
        listOf("Filtr oleju", "Klocki", "Robocizna").forEach { icon(it).performScrollTo().performClick() }
        tap("Dalej, 3 pozycje")
        type("Razem, zł (policzone)", "700")
        type("Kwota: Filtr oleju", "50")
        type("Kwota: Klocki", "300")
        waitFor("reszta z sumy, policzona")
        waitFor("350,00")
        tap("Zapisz")
        waitFor("700,00 zł")
        rule.onNodeWithText("Filtr oleju, klocki i robocizna").assertIsDisplayed()
        open("Filtr oleju, klocki i robocizna")
        listOf("Serwis i naprawy", "Filtr oleju", "50,00", "Klocki", "300,00", "Robocizna", "350,00").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("podglad-faktura")
        icon("Wróć").performClick()
        waitForPlus()
        // Powrót z pustej listy prac niczego nie zostawia
        add("Pozostałe")
        waitFor("Serwis i naprawy")
        tap("Serwis i naprawy")
        waitFor("Kilka rzeczy z faktury")
        tap("Kilka rzeczy z faktury")
        waitFor("Co było zrobione?")
        icon("Wróć").performClick()
        waitForPlus()
    }

    @Test fun `propozycje kategorii od historii do zapisania, a potem cofnięcie`() {
        setUpCar()
        runBlocking {
            val own = app.repository.addCategory("Gaśnica", BuiltInCategories.OTHER)!!
            app.repository.save(expense(0, LocalDate.of(2026, 1, 5), 8000, BuiltInCategories.OTHER, "Tablice"))
            app.repository.save(expense(0, LocalDate.of(2026, 1, 6), 120000, BuiltInCategories.TYRES))
            app.repository.save(expense(0, LocalDate.of(2026, 1, 7), 4500, own.id))
            // Tak jest po aktualizacji i po odtworzeniu kopii
            app.settings.of(app.repository.car.first()!!.uid).reviewCategories = true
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
        val saved = runBlocking { app.repository.snapshot(1)!! }
        assertEquals(listOf(3008L, 5002L, 8000L), saved.entries.map { (it as Expense).items.single().categoryId })
        assertEquals("pusta dawna kategoria znika", 0, saved.categories.count { !it.builtIn })

        tap("Więcej")
        waitFor("Odtwórz")
        tap("Odtwórz")
        waitFor("3 wpisy, Stan z telefonu, sprzed odtworzenia lub importu")
        assertEquals(false, runBlocking { app.settings.of(app.repository.car.first()!!.uid).reviewCategories })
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
        icon("Usuń").performClick()
        waitFor("Usunąć podkategorię „Winiety”?")
        rule.onAllNodesWithText("Usuń").onLast().performClick()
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

    @Test fun `z podsumowania miesiąca do statystyk i z powrotem`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00 zł")
        tap("240,00 zł")
        waitFor(Dates.month(YearMonth.now()))
        waitFor("Paliwo i ładowanie")
        rule.photo("statystyki-z-historii")
        // Zakładka na dole pokazuje znowu bieżący rok
        tap("Historia")
        waitFor("240,00")
        tap("Statystyki")
        waitFor("${LocalDate.now().year}")
    }

    @Test fun `podgląd - strzałki, poprawka i usunięcie z formularza wracają tam, gdzie trzeba`() {
        setUpCar()
        addRefuel("80100", "240")
        addRefuel("80600", "210")
        waitFor("450,00 zł")
        open("210,00")
        icon("Nowszy wpis").assertIsNotEnabled()
        icon("Starszy wpis").performClick()
        waitFor("240,00 zł")
        icon("Starszy wpis").assertIsNotEnabled()
        editOpened()
        rule.onNodeWithContentDescription("Kwota, zł").performTextClearance()
        type("Kwota, zł (policzone)", "246")
        waitFor("Cena razy litry daje 240,00 zł. Zapiszę kwotę, którą wpisano.")
        tap("Zapisz")
        // Po zapisaniu widać poprawiony wpis, a nie ten, od którego zaczęto
        waitFor("246,00 zł")
        editOpened()
        icon("Usuń").performClick()
        waitFor("Usunąć ten wpis?")
        tap("Usuń")
        waitFor("Wpis usunięty")
        waitFor("210,00 zł")
        tap("Cofnij")
        waitFor("456,00 zł")
    }

    @Test fun `podgląd bez pojemności baku prowadzi do danych auta`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        open("240,00")
        rule.onNodeWithText("Uzupełnij dane auta").performScrollTo().performClick()
        waitFor("Dane auta")
        rule.onNodeWithContentDescription("Pojemność baku, l").performScrollTo()
        type("Pojemność baku, l", "50")
        tap("Zapisz")
        waitFor("80%")
        waitFor("40,00 l z 50 l baku")
        rule.photo("podglad-tankowanie-przeplyw")
    }

    @Test fun `cofnięcie usunięcia znika po przejściu na inny ekran`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        delete("240,00")
        waitFor("Wpis usunięty")
        tap("Więcej")
        waitFor("Kategorie")
        tap("Historia")
        waitFor("0,00 zł")
        waitGone("Wpis usunięty")
    }

    @Test fun `data i kwota są w każdym formularzu w tym samym miejscu`() {
        setUpCar()
        add("Tankowanie")
        waitFor("Do pełna")
        assertEquals("tytuł mówi, co się dodaje", 1, rule.countText("Tankowanie"))
        fun tops() = listOf("Data", "Kwota, zł").map { rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.topLeft }
        val refuel = tops()
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitForPlus()
        add("Myjnia")
        waitFor("Zmień")
        rule.photo("wydatek")
        assertEquals(refuel, tops())
        assertEquals("tytuł mówi, za co się płaci", 1, rule.countText("Myjnia"))
    }

    /** Przebieg w ramce, która jest nad przyciskami, trochę powyżej środka podglądu. */
    private fun odometer(km: String): List<ScannedLine> {
        val view = rule.onNodeWithContentDescription("Podgląd").fetchSemanticsNode().size
        return listOf(ScannedLine("$km km", view.width / 3, view.height * 35 / 100 - 20, 40))
    }

    @Test fun `z „Więcej” do raportu dla kupującego i z powrotem`() {
        setUpCar()
        tap("Więcej")
        waitFor("Raport do sprzedaży")
        rule.onNodeWithText("Raport do sprzedaży").performScrollTo().performClick()
        waitFor("W raporcie")
        rule.onNodeWithText("Moje auto").assertIsDisplayed()
        rule.onNodeWithText("Wyślij PDF").assertIsDisplayed()
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Kopia na Dysku")
        rule.photo("wiecej-z-raportem")
    }

    @Test fun `tankowanie z aparatu - licznik, paragon, wypełnione pola i zapis`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        setUpCar()
        add("Tankowanie")
        rule.photo("tankowanie-puste")
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        waitFor("Krok 1 z 2. Nakieruj ramkę na przebieg albo zrób zdjęcie.")
        app.camera.see(odometer("80100"))
        waitFor("80 100 km")
        tap("Zatwierdź")
        waitFor("Krok 2 z 2. Pokaż cały paragon.")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Do pełna")
        rule.onNodeWithContentDescription("Przebieg, km").assertTextContains("80100")
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        waitFor("Krok 1 z 2. Nakieruj ramkę na przebieg albo zrób zdjęcie.")
        tap("Pomiń")
        waitFor("Krok 2 z 2. Pokaż cały paragon.")
        val day = LocalDate.now().minusDays(1)
        app.camera.see(listOf("$day 07:05", "BENZYNA 95", "40,00 l x6,00 240,00A", "SUMA PLN 240,00").mapIndexed { i, text -> ScannedLine(text, 50, 60 * i, 40) })
        waitFor("240,00 zł")
        tap("Zatwierdź")
        waitFor("40,00 l × 6,00 zł = 240,00 zł, zgadza się")
        rule.photo("tankowanie-z-aparatu")
        assertEquals("nic się nie zapisało samo", 0, runBlocking { app.repository.snapshot(1)!!.entries.size })
        tap("Zapisz")
        waitForPlus()
        val saved = runBlocking { app.repository.snapshot(1)!!.entries.single() } as Refuel
        assertEquals(listOf(day, LocalTime.of(7, 5), 80100, 24000L, 40000L), listOf(saved.date, saved.time, saved.odometerKm, saved.amountGr, saved.volumeMl))
    }

    @Test fun `wydatek z aparatu wypełnia sam przebieg, a „Wróć” ze skanowania nie gubi formularza`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        setUpCar()
        add("Myjnia")
        type("Kwota, zł", "35")
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        waitFor("Nakieruj ramkę na przebieg albo zrób zdjęcie.")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Eksploatacja i czystość")
        rule.onNodeWithContentDescription("Kwota, zł").assertTextContains("35")
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        waitFor("Nakieruj ramkę na przebieg albo zrób zdjęcie.")
        app.camera.see(odometer("80200"))
        waitFor("80 200 km")
        tap("Zatwierdź")
        waitFor("Eksploatacja i czystość")
        rule.onNodeWithContentDescription("Przebieg, km").assertTextContains("80200")
        rule.onNodeWithContentDescription("Kwota, zł").assertTextContains("35")
    }

    @Test fun `parking z półkola - od razu formularz, w którym aparat czyta bilet`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        setUpCar()
        add("Parking")
        waitFor("Parkingi i opłaty drogowe")
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        waitFor("Pokaż cały bilet albo paragon.")
    }

    @Test fun `myjnia z półkola - wystarczy kwota`() {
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
        tap("Wróć")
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
        waitFor("Na co poszły pieniądze")
        assertEquals(1, rule.countText("Paliwo i ładowanie"))
        tap("Paliwo")
        waitFor("Za mało danych. Potrzebne są dwa tankowania do pełna.")
    }

    @Test fun `termin od dodania do zrobienia i wpisu w historii`() {
        setUpCar()
        tap("Terminy")
        waitFor("Dodaj termin")
        tap("Dodaj termin")
        waitFor("Olej i filtr")
        tap("Olej i filtr")
        type("Przebieg, km", "95000")
        waitGone("Wpisz datę albo przebieg")
        rule.photo("nowy-termin")
        tap("Zapisz")
        waitFor("95 000 km")
        tap("Olej i filtr")
        waitFor("Zrobione")
        tap("Zrobione")
        waitFor("Olej i filtr: zrobione?")
        rule.onAllNodesWithText("Zrobione").onLast().performClick()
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

    @Test fun `„Zrobione” na liście przesuwa termin i proponuje wpis`() {
        setUpCar()
        addTomorrow()
        tap("Terminy")
        waitFor("jutro")
        rule.photo("terminy-jutro")
        tap("Zrobione")
        waitFor("Przegląd: zrobione?")
        rule.onAllNodesWithText("Zrobione").onLast().performClick()
        waitFor("Dodać wpis do historii?")
        tap("Nie teraz")
        waitFor("Dodaj termin")
        assertEquals(1, rule.countText(LocalDate.now().plusDays(1).plusYears(1).let(Dates::full)))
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
