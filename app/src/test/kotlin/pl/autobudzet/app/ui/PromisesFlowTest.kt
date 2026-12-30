package pl.autobudzet.app.ui

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder

/** To, co aplikacja obiecuje na ekranie, i sytuacje, w których łatwo o tym zapomnieć: drugie auto, brak miejsca, obrót, pomyłka we wpisywaniu. */
class PromisesFlowTest : FlowTest() {
    private fun secondCar() {
        tap("Więcej"); waitFor("Dodaj auto"); tap("Dodaj auto"); waitFor("Nowe auto")
        newCar("Drugie auto", "150000"); waitFor("150 000 km")
    }
    private fun entries() = runBlocking { app.repository.allEntries.first() }
    private fun save(car: Long, gr: Long, category: Long, days: Long = 1, text: String? = null, place: String? = null) =
        runBlocking { app.repository.save(Expense(0, car, LocalDate.now().minusDays(days), null, listOf(ExpenseItem(category, gr, text)), place)) }

    @Test fun `wydatek drugiego auta z największych wydatków otwiera się do obejrzenia`() {
        setUpCar(); secondCar()
        save(1, 12300, BuiltInCategories.CAR_WASH)
        save(2, 45600, BuiltInCategories.TYRES)
        tap("Statystyki"); waitFor("Ogółem")
        // Zaznacza też „Moje auto”
        rule.waitUntil(5_000) { rule.countText("Moje auto") > 0 }
        rule.onAllNodesWithText("Moje auto").onLast().performClick()
        tap("Koszty")
        waitFor("123,00 zł")
        // Pierwsza jest w podziale kosztów, a ostatnia na liście wydatków
        rule.onAllNodesWithText("123,00 zł").onLast().performScrollTo().performClick()
        waitForIcon("Popraw")
        waitFor("123,00 zł")
    }

    @Test fun `usunięcie wpisu otwartego ze statystyk da się cofnąć tak, jak obiecuje pytanie`() {
        setUpCar()
        save(1, 12300, BuiltInCategories.CAR_WASH)
        tap("Statystyki"); waitFor("Ogółem"); tap("Koszty")
        waitFor("123,00 zł")
        rule.onAllNodesWithText("123,00 zł").onLast().performScrollTo().performClick()
        waitForIcon("Popraw")
        icon("Usuń").performClick()
        waitFor("Usunąć ten wpis?")
        tap("Usuń")
        rule.waitUntil(5_000) { entries().isEmpty() }
        rule.waitUntil(5_000) { rule.countText("Ogółem") > 0 }
        rule.waitForIdle()
        waitFor("Cofnij")
        tap("Cofnij")
        rule.waitUntil(5_000) { entries().size == 1 }
    }

    private fun breakTable(table: String, on: String = "INSERT") =
        app.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER awaria BEFORE $on ON $table BEGIN SELECT RAISE(ABORT, 'pełny telefon'); END")

    @Test fun `brak miejsca przy dodawaniu podkategorii nie wyłącza aplikacji`() {
        setUpCar()
        tap("Więcej"); waitFor("Kategorie"); tap("Kategorie")
        waitFor("Parkingi i opłaty drogowe"); tap("Parkingi i opłaty drogowe"); waitFor("Dodaj podkategorię")
        breakTable("categories")
        rule.onAllNodesWithText("Dodaj podkategorię").onFirst().performScrollTo().performClick()
        type("Nazwa", "Moja nowa")
        waitFor("Dodaj")
        tap("Dodaj")
        waitFor("Nie udało się zapisać. Sprawdź, czy w telefonie jest wolne miejsce.")
    }

    @Test fun `zrobione na ekranie terminu bez powtarzania najpierw pyta`() {
        setUpCar()
        runBlocking { app.repository.save(Reminder(0, 1, "Gaśnica", LocalDate.now().plusDays(3), null, null, null)) }
        tap("Terminy"); waitFor("Gaśnica"); tap("Gaśnica")
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Data").fetchSemanticsNodes().isNotEmpty() }
        tap("Zrobione")
        waitFor("Gaśnica: zrobione?")
        assertEquals(1, runBlocking { app.repository.reminders.first().size })
    }

    /** Szybkie podwójne dotknięcie „Zapisz”. */
    @Test fun `podwójne Zapisz dodaje jeden wpis`() {
        setUpCar(); add("Tankowanie")
        type("Przebieg, km", "80100"); type("Cena za litr, zł", "6,00"); type("Kwota, zł", "240"); waitFor("Litry (policzone)")
        rule.mainClock.autoAdvance = false
        val save = rule.onNodeWithText("Zapisz")
        // Następne dotknięcia mogą już nie trafić w przycisk, bo po pierwszym formularz się zamyka
        repeat(3) { val _ = runCatching { save.performClick() } }
        rule.mainClock.autoAdvance = true
        waitForPlus()
        assertEquals(1, entries().size)
    }

    /** Cena bez przecinka: 608 zł za litr. */
    @Test fun `cena sześćset złotych za litr budzi wątpliwość`() {
        setUpCar(); add("Tankowanie")
        type("Przebieg, km", "80100"); type("Cena za litr, zł", "608"); type("Kwota, zł", "268,13"); waitFor("Litry (policzone)")
        rule.photo("cena-608")
        tap("Zapisz")
        waitFor("Zapisz mimo to")
        assertEquals("zapisane bez słowa", 0, entries().size)
        tap("Wróć")
    }

    @Test fun `przy poprawianiu starego wpisu cena, której nikt nie ruszał, nie budzi pytań`() {
        setUpCar()
        runBlocking { app.repository.save(Refuel(0, 1, LocalDate.now().minusDays(3), 80500, 100000, 25000, 40_000, pl.autobudzet.core.FuelType.BENZYNA, null, full = true, missedPrevious = false)) }
        waitFor("Tankowanie"); tap("Tankowanie"); waitForIcon("Popraw"); icon("Popraw").performClick(); waitForIcon("Data")
        type("Stacja", "Moja stacja")
        tap("Zapisz")
        waitForIcon("Popraw")
        assertEquals("Moja stacja", (entries().single() as Refuel).station)
    }

    @Test fun `ogromne liczby w tankowaniu nie zapisują ujemnej kwoty`() {
        setUpCar(); add("Tankowanie")
        type("Przebieg, km", "80100"); type("Cena za litr, zł", "9999999999"); type("Litry", "9999999999")
        rule.waitForIdle(); rule.photo("ogromne")
        waitFor("Za duża liczba w polu „Cena za litr”")
        rule.onNodeWithText("Zapisz").assertIsNotEnabled()
        assertEquals(0, entries().size)
    }

    @Test fun `obrót w trakcie wpisywania niczego nie gubi`() {
        setUpCar(); add("Tankowanie")
        type("Przebieg, km", "80100"); type("Cena za litr, zł", "6,00"); type("Kwota, zł", "240"); waitFor("Litry (policzone)")
        rule.activityRule.scenario.recreate()
        waitFor("240"); waitFor("80100")
    }

    @Test fun `obrót na ekranie kategorii nie gubi wpisywanej nazwy`() {
        setUpCar()
        tap("Więcej"); waitFor("Kategorie"); tap("Kategorie")
        waitFor("Parkingi i opłaty drogowe"); tap("Parkingi i opłaty drogowe"); waitFor("Dodaj podkategorię")
        rule.onAllNodesWithText("Dodaj podkategorię").onFirst().performScrollTo().performClick()
        type("Nazwa", "Moja nowa")
        rule.waitForIdle()
        rule.activityRule.scenario.recreate()
        waitFor("Moja nowa")
        rule.photo("kategoria-po-obrocie")
    }

    @Test fun `usunięcie wpłaty otwartej z zakupu auta da się od razu cofnąć`() {
        setUpCar()
        save(1, 500000, BuiltInCategories.OWN_PAYMENT)
        tap("Więcej"); waitFor("Zakup auta i raty"); tap("Zakup auta i raty")
        waitFor("5 000,00")
        rule.onNodeWithText("5 000,00").performScrollTo().performClick()
        waitForIcon("Data")
        icon("Usuń").performClick(); waitFor("Usunąć ten wpis?")
        tap("Usuń")
        rule.waitUntil(5_000) { entries().isEmpty() }
        waitFor("Cofnij"); rule.photo("zakup-po-usunieciu")
        tap("Cofnij")
        rule.waitUntil(5_000) { entries().size == 1 }
    }

    @Test fun `bardzo długie teksty i emoji nie wywracają historii i podglądu`() {
        setUpCar()
        val long = "Zażółć gęślą jaźń 🚗👨‍👩‍👧 ".repeat(40)
        save(1, 12300, BuiltInCategories.CAR_WASH, text = long, place = long)
        runBlocking { app.repository.save(Refuel(0, 1, LocalDate.now(), 80200, 99_999_999_99, 9_999_999, 999_999_999, pl.autobudzet.core.FuelType.BENZYNA, long, true, false)) }
        rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        rule.photo("dlugie-historia")
        tap("Statystyki"); waitFor("Ogółem"); rule.waitForIdle(); rule.photo("dlugie-statystyki")
        tap("Historia"); waitForPlus()
        rule.onNodeWithText("99 999 999,99").performScrollTo().performClick()
        waitForIcon("Popraw"); rule.photo("dlugie-podglad")
    }

    /** Pola na szarym tle po obrocie telefonu. */
    @Test fun `obrót w kreatorze auta pokazuje dalej wpisaną nazwę`() {
        waitFor("Zacznij od nowa"); tap("Zacznij od nowa"); waitFor("Wpisz nazwę auta")
        type("Nazwa", "Moje auto"); waitGone("Wpisz nazwę auta")
        rule.activityRule.scenario.recreate()
        waitFor("Moje auto")
        rule.photo("kreator-po-obrocie")
    }

    @Test fun `zakładka wraca tam, gdzie ją zostawiono`() {
        setUpCar()
        save(1, 12300, BuiltInCategories.CAR_WASH)
        tap("Statystyki"); waitFor("Ogółem"); tap("Paliwo"); waitFor("Brak tankowań w tym okresie.")
        tap("Więcej"); waitFor("Kategorie"); tap("Kategorie"); waitFor("Opony i koła")
        icon("Wróć").performClick(); waitFor("Dane auta")
        tap("Statystyki")
        waitFor("Brak tankowań w tym okresie.")
        tap("Historia"); waitFor("123,00")
    }

    /** Zapamiętany ekran nie może wrócić w miejsce historii, do której wchodzi się z dolnego paska. */
    @Test fun `z podsumowania i z podglądu „Historia” zawsze wraca do historii`() {
        setUpCar()
        save(1, 12300, BuiltInCategories.CAR_WASH)
        fun history() { tap("Historia"); waitFor("Wpisy nie mają jeszcze kopii") }
        for (tab in listOf("Więcej" to "Dane auta", "Terminy" to "Dodaj termin", "Statystyki" to "Zakres")) {
            waitFor("123,00 zł"); tap("123,00 zł"); waitFor("Ogółem")
            tap(tab.first); waitFor(tab.second)
            history()
            tap(tab.first); waitFor(tab.second)
            history()
        }
        tap("Myjnia"); waitForIcon("Popraw")
        app.openFromNotification.value = Notifications.REMINDERS
        waitFor("Dodaj termin")
        history()
    }

    @Test fun `poprawiając wpis drugiego auta, widać jego bak i przebieg, a nie wybranego`() {
        setUpCar(); secondCar()
        runBlocking {
            app.repository.saveCar(app.repository.cars.first().first().copy(tankMl = 50_000))
            app.repository.save(Refuel(0, 1, LocalDate.now().minusDays(3), 80500, 24000, 6000, 40_000, pl.autobudzet.core.FuelType.BENZYNA, "Moja stacja", full = true, missedPrevious = false))
        }
        tap("Statystyki"); waitFor("Ogółem")
        tap("Miesiąc")
        rule.waitUntil(5_000) { rule.countText("Moje auto") > 0 }
        rule.onAllNodesWithText("Moje auto").onLast().performClick()
        tap("Koszty")
        rule.waitUntil(5_000) { rule.countText("240,00 zł") > 0 }
        rule.onAllNodesWithText("240,00 zł").onLast().performScrollTo().performClick()
        waitFor("80%")
        icon("Popraw").performClick(); waitForIcon("Data")
        waitFor("80%")
        // Podpowiedzi stacji też są z tego auta
        rule.onNodeWithContentDescription("Stacja").performTextClearance()
        waitFor("Moja stacja")
        rule.onAllNodesWithText("Moja stacja").onFirst().performScrollTo().performClick()
        rule.onNodeWithContentDescription("Przebieg, km").performTextClearance()
        type("Przebieg, km", "80600")
        rule.waitForIdle()
        assertEquals("przebieg drugiego auta to 150 000 km", 0, rule.onAllNodesWithText("150 000", substring = true).fetchSemanticsNodes().size)
        tap("Zapisz")
        waitForIcon("Popraw")
        assertEquals(80600, entries().single().odometerKm)
        assertEquals(1L, entries().single().carId)
    }

    @Test fun `kalendarz jest po polsku także w telefonie z innym językiem`() {
        assertEquals("en", java.util.Locale.getDefault().language)
        setUpCar(); add("Tankowanie")
        icon("Data").performClick()
        waitFor("Wybierz")
        rule.photo("kalendarz-po-polsku")
        val month = Dates.month(YearMonth.now()).substringBefore(' ')
        rule.waitUntil(5_000) { rule.onAllNodesWithText(month, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `statystyki skanera nie mają dokąd wyjść z telefonu`() {
        val name = ComponentName(app, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
        val data = app.packageManager.getServiceInfo(name, PackageManager.GET_META_DATA).metaData
        assertEquals(emptySet<String>(), data?.keySet().orEmpty())
    }
}
