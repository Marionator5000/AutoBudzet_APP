package pl.autobudzet.app.ui.purchase

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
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
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.installment
import pl.autobudzet.core.rateNano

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
        waitFor("Zapisz")
        type("Kwota, zł", "25000")
        waitGone("Wpisz kwotę")
        tap("Zapisz")
        waitFor("25000,00 zł")
        waitFor("Wpłata własna")

        tap("Dodaj same raty")
        waitFor("Wpisz kwotę raty")
        type("Kwota raty, zł", "1245")
        waitFor("Wybierz datę pierwszej raty")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Odrzucić zmiany?")
        tap("Odrzuć")
        // Kalendarz pokazuje dni w języku telefonu, więc daty wpisuje repozytorium; formularz ma własne testy
        runBlocking { app.repository.save(Loan(1, 124500, YearMonth.from(today).minusMonths(2), day = 1, count = 60), today) }
        waitFor("3 z 60 rat, zostało 70 965,00 zł")
        waitFor("28735,00 zł")
        rule.photo("zakup")
        assertEquals("za zaległe raty nie ma powiadomień", 0, notifications.size())

        tap("Zmień raty")
        waitFor("Dodane już raty (3) zostają bez zmian.")
        rule.onNodeWithContentDescription("Liczba rat").assertTextContains("60")
        rule.photo("raty-zmiana")
        rule.onNodeWithContentDescription("Wróć").performClick()

        waitFor("Zakończ")
        tap("Nadpłać")
        waitFor("Kredyt")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Zakończ")
        tap("Zakończ")
        waitFor("Zakończyć raty?")
        tap("Zakończ raty")
        waitFor("Dodaj same raty")
        waitFor("3 wpisy w historii")
        rule.onNodeWithText("28735,00 zł").assertExists()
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
        assertEquals("Inna kwota albo nowy przebieg? Dotknij, żeby poprawić.", shadowOf(notification).contentText)
        waitFor("Rata 13 z 60")
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, shadowOf(notification.contentIntent).savedIntent) }
        waitFor("Usuń")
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

    @Test fun `nadpłata, harmonogram i spłata całości od przycisku do historii`() {
        setUpCar()
        val credit = Credit(6000000, YearMonth.from(today).minusMonths(12).atDay(1), rateNano(6000000, 124500, 60)!!)
        runBlocking { app.repository.save(Loan(1, 124500, YearMonth.from(today).minusMonths(12), 1, count = 60, credit = credit), today) }
        openPurchase()
        waitFor("Do spłaty zostało 49 176,13 zł kredytu")
        tap("Nadpłać")
        waitFor("Wpisz kwotę nadpłaty")
        type("Kwota nadpłaty, zł", "10000")
        waitFor("Krótszy kredyt")
        waitFor("Po nadpłacie zostanie 39 176,13 zł kredytu.")
        tap("Zapisz")
        waitFor("Do spłaty zostało 39 176,13 zł kredytu")
        assertEquals("Nadpłata kredytu", (entries().maxBy { it.id } as Expense).installment())

        tap("Harmonogram rat")
        waitFor("Kredyt do spłaty")
        rule.onNodeWithContentDescription("Wróć").performClick()

        waitFor("Spłać całość")
        tap("Spłać całość")
        waitFor("Pozostały kredyt")
        tap("Zapisz spłatę")
        waitFor("Raty spłacone")
        assertEquals("nie ma już czego nadpłacać", 0, rule.countText("Nadpłać"))
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Kredyt spłacony")
        tap("Historia")
        waitFor("Spłata kredytu")
        open("Spłata kredytu")
        waitFor("Kredyt jest spłacony, więc raty nie dochodzą. Po usunięciu tego wpisu zaczną znowu dochodzić.")
        waitFor("Po tej wpłacie zostało")
        rule.photo("podglad-splata")
        icon("Popraw").performClick()
        waitFor("Zapisz")
        waitFor("Kredyt jest spłacony, więc raty nie dochodzą. Po usunięciu tego wpisu zaczną znowu dochodzić.")
    }

    @Test fun `rata podzielona na kredyt i odsetki - poprawka odsetek zostawia kwotę`() {
        setUpCar()
        val credit = Credit(6000000, YearMonth.from(today).minusMonths(12).atDay(1), rateNano(6000000, 124500, 60)!!)
        runBlocking { app.repository.save(Loan(1, 124500, YearMonth.from(today).minusMonths(12), 1, count = 60, credit = credit), today) }
        waitFor("Rata 13 z 60")
        edit("Rata 13 z 60")
        waitFor("374,63 zł")
        waitFor("870,37 zł")
        rule.photo("rata-podzial")
        rule.onNodeWithContentDescription("W tym odsetki, zł").performTextClearance()
        type("W tym odsetki, zł", "2000")
        waitFor("Popraw odsetki: nie mogą być większe niż rata")
        rule.onNodeWithContentDescription("W tym odsetki, zł").performTextClearance()
        type("W tym odsetki, zł", "370")
        waitFor("875,00 zł")
        tap("Zapisz")
        waitForIcon("Popraw")
        waitFor("370,00 zł")
        icon("Wróć").performClick()
        waitForPlus()
        val last = entries().maxBy { it.date } as Expense
        assertEquals(listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 87500, "13 z 60"), ExpenseItem(BuiltInCategories.INTEREST, 37000)), last.items)
        waitFor("Rata 13 z 60")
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
        assertEquals(0, rule.countText("Zapisz"))
        runBlocking { app.dailyCheck.run() }
        assertEquals("usunięta rata nie wraca", 0, entries().size)
    }

    @Test fun `bank zmienił ratę - nowa kwota przechodzi na następne miesiące`() {
        setUpCar()
        val credit = Credit(6000000, YearMonth.from(today).minusMonths(12).atDay(1))
        runBlocking { app.repository.save(Loan(1, 124500, YearMonth.from(today).minusMonths(12), 1, count = 60, credit = credit), today) }
        waitFor("Rata 13 z 60")
        edit("Rata 13 z 60")
        waitFor("374,63 zł")
        assertEquals("dopóki kwota jest ta sama, nie ma o co pytać", 0, rule.countText("Od teraz taka rata co miesiąc"))
        rule.onNodeWithContentDescription("Kwota, zł").performTextClearance()
        type("Kwota, zł", "1210")
        waitFor("Od teraz taka rata co miesiąc")
        waitFor("47 rat, do ${Dates.full(YearMonth.from(today).plusMonths(47).atDay(1))}")
        rule.photo("rata-zmiana")
        tap("Zapisz")
        waitForIcon("Popraw")
        waitFor("1210,00 zł")
        icon("Wróć").performClick()
        waitForPlus()
        val last = entries().maxBy { it.date } as Expense
        assertEquals(121000L to 2, last.amountGr to last.items.size)
        assertEquals(121000L, runBlocking { app.repository.loan.first() }!!.amountGr)
        openPurchase()
        waitFor("1210,00 zł")
    }
}
