package pl.autobudzet.app.ui.purchase

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.autobudzet.app.ui.FlowTest
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.photo
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan

class PurchaseFlowTest : FlowTest() {
    private val today = LocalDate.now()

    private fun openPurchase() {
        tap("Więcej")
        waitFor("Zakup auta i raty")
        tap("Zakup auta i raty")
        waitFor("Zapłacono do tej pory")
    }

    private fun entries(): List<Entry> = runBlocking { app.repository.entries.first() }

    @Test fun `opłata wstępna i raty od wpisania do zakończenia`() {
        setUpCar()
        openPurchase()
        waitFor("0,00 zł")
        rule.photo("zakup-pusty")
        tap("Dodaj wpłatę")
        waitFor("Wpłata własna")
        tap("Wpłata własna")
        waitFor("Nowy wpis")
        type("Kwota, zł", "25000")
        waitGone("Wpisz kwotę")
        tap("Zapisz")
        waitFor("25 000,00 zł")
        waitFor("Wpłata własna")

        tap("Dodaj raty")
        waitFor("Wpisz kwotę raty")
        type("Kwota raty, zł", "1245")
        waitFor("Wybierz datę pierwszej raty")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Odrzucić zmiany?")
        tap("Odrzuć")
        // Kalendarz pokazuje dni w języku telefonu, więc daty wpisuje repozytorium; formularz ma własne testy
        runBlocking { app.repository.save(Loan(1, 124500, YearMonth.from(today).minusMonths(2), day = 1, count = 60), today) }
        waitFor("3 z 60 rat, zostało 70 965,00 zł")
        waitFor("28 735,00 zł")
        rule.photo("zakup")
        assertEquals("za zaległe raty nie ma powiadomień", 0, notifications.size())

        tap("Zmień")
        waitFor("Zmień raty")
        rule.onNodeWithContentDescription("Liczba rat").assertTextContains("60")
        waitFor("Dodane już raty (3) zostają bez zmian.")
        rule.photo("raty-zmiana")
        rule.onNodeWithContentDescription("Wróć").performClick()

        waitFor("Zakończ raty")
        tap("Zakończ raty")
        waitFor("Zakończyć raty?")
        tap("Zakończ")
        waitFor("Dodaj raty")
        waitFor("3 wpisy w historii")
        rule.onNodeWithText("28 735,00 zł").assertExists()
        assertEquals("wpisy zostają", 4, entries().size)
    }

    @Test fun `w dniu raty powiadomienie prosi o przebieg, a dotknięcie otwiera tę ratę`() {
        setUpCar()
        runBlocking {
            app.repository.save(Loan(1, 124500, YearMonth.from(today).minusMonths(12), today.dayOfMonth, count = 60), today.minusDays(1))
            app.dailyCheck.run()
        }
        val notification = notifications.allNotifications.single()
        assertEquals("Dodano ratę 1 245,00 zł", shadowOf(notification).contentTitle)
        assertEquals("Jaki jest teraz przebieg? Dotknij, żeby go wpisać.", shadowOf(notification).contentText)
        waitFor("Rata 13 z 60")
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, shadowOf(notification.contentIntent).savedIntent) }
        waitFor("Usuń")
        waitFor("Kwotę można poprawić tylko w tej racie, na przykład przy nadpłacie. Pozostałe raty się nie zmienią.")
        rule.photo("rata")
        assertEquals("przy racie nie ma kategorii do zmiany", 0, rule.countText("Zmień"))
        assertEquals("otwarta rata zdejmuje powiadomienie", 0, notifications.size())
        type("Przebieg, km", "81500")
        tap("Zapisz")
        waitForPlus()
        val last = entries().maxBy { it.date }
        assertEquals("poza przebiegiem nic się nie zmienia", Expense(last.id, 1, today, 81500, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500, "13 z 60"))), last)
        rule.photo("historia-raty")
    }

    @Test fun `powiadomienie o usuniętej racie otwiera samą historię`() {
        setUpCar()
        runBlocking {
            app.repository.save(Loan(1, 124500, YearMonth.from(today), today.dayOfMonth, count = 3), today.minusDays(1))
            app.dailyCheck.run()
            app.repository.delete(app.repository.entries.first().single().id)
        }
        val intent = shadowOf(notifications.allNotifications.single().contentIntent).savedIntent
        tap("Więcej")
        waitFor("Kategorie")
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
        waitFor("0,00 zł")
        assertEquals(0, rule.countText("Nowy wpis"))
        runBlocking { app.dailyCheck.run() }
        assertEquals("usunięta rata nie wraca", 0, entries().size)
    }
}
