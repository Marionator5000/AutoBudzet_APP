package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.categories
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Loan
import pl.autobudzet.core.due
import pl.autobudzet.core.forecast
import pl.autobudzet.core.purchase
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.repaid

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class PurchaseScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val loan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, added = 12)

    private val bought = Bought(8500000, LocalDate.of(2025, 12, 3))
    private val divided = loan.copy(credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!))

    private fun open(loan: Loan = this.loan, fontScale: Float = 1f, bought: Bought? = null) = rule.show(fontScale) {
        val entries = loan.copy(added = 0).due(today, emptyList()).entries + expense(90, LocalDate.of(2025, 12, 3), 2500000, 2002)
        PurchaseScreen(PurchaseUiState(purchase(entries, categories), loan, bought, loan.repaid(entries), forecast = loan.forecast(entries), checkable = true), {}, {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun `ekran jak na makiecie`() {
        open()
        listOf("39 940,00 zł", "1 245,00 zł", "10. dnia miesiąca, następna 10.01.2027", "12 z 60 rat, zostało 59 760,00 zł", "Wpłata własna", "3.12.2025", "25 000,00")
            .forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("zakup-makieta")
    }

    @Test fun `kredyt i odsetki jak na makiecie`() {
        open(divided, bought = bought)
        listOf("39 940,00 zł", "12 z 60 zapłaconych, następna 10.01.2027", "9 953,50 zł", "4 986,50 zł", "Do spłaty zostało", "50 046,50 zł", "Według banku", "Nadpłać", "Spłać całość", "Harmonogram rat", "Zmień raty", "Zakończ")
            .forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("3.12.2025, 29,4% ceny").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Zapłacono do tej pory").performScrollTo()
        rule.photo("zakup-podzial")
    }

    @Test fun `po nadpłacie całego kredytu nie ma następnej raty`() {
        rule.show {
            val overpayment = expense(91, LocalDate.of(2026, 12, 20), 5004650, BuiltInCategories.INSTALLMENT)
            val entries = divided.copy(added = 0).due(today, emptyList()).entries + overpayment
            PurchaseScreen(PurchaseUiState(purchase(entries, categories), divided, bought, divided.repaid(entries)), {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
        rule.onNodeWithText("Raty spłacone").assertIsDisplayed()
        rule.onNodeWithText("Kredyt spłacony w całości, raty już nie dochodzą").assertIsDisplayed()
        assertEquals(0 to 0, rule.countText("Nadpłać") to rule.countText("Spłać całość"))
    }

    @Test fun `nadpłata skróciła kredyt, a za mała rata nie spłaci go do końca`() {
        val history = divided.copy(added = 0).due(today, emptyList()).entries
        val shorter = history + expense(91, LocalDate.of(2026, 12, 20), 1000000, BuiltInCategories.INSTALLMENT, "nadpłata")
        // Tyle zostaje po usunięciu nadpłaty 600 zł, która obniżyła ratę
        val wrong = divided.copy(amountGr = 123007)
        rule.show {
            Column {
                Box(Modifier.weight(1f)) { PurchaseScreen(PurchaseUiState(purchase(shorter, categories), divided, bought, divided.repaid(shorter), forecast = divided.forecast(shorter)), {}, {}, {}, {}, {}, {}, {}, {}, {}) }
                Box(Modifier.weight(1f)) { PurchaseScreen(PurchaseUiState(purchase(history, categories), wrong, bought, wrong.repaid(history), forecast = wrong.forecast(history)), {}, {}, {}, {}, {}, {}, {}, {}, {}) }
            }
        }
        rule.onNodeWithText("12 zapłaconych, zostało 37, następna 10.01.2027").assertExists()
        rule.onNodeWithText("Przy tej racie na koniec zostanie jeszcze", substring = true).assertExists()
    }

    @Test fun `raty dawnego auta są zatrzymane, a to, co spłacono, zostaje`() {
        rule.show {
            val entries = divided.copy(added = 0).due(today, emptyList()).entries
            PurchaseScreen(PurchaseUiState(purchase(entries, categories), divided, bought, divided.repaid(entries), stopped = true, checkable = true), {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
        listOf("Raty zatrzymane", "To dawne auto, więc nowe raty nie dochodzą", "Do spłaty zostało", "50 046,50 zł", "Spłać całość").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        assertEquals("nie ma już czego dopasowywać", 0, rule.countText("Według banku"))
        assertEquals("za dawne auto nikt nie płaci rat", 0, rule.countText("Nadpłać"))
    }

    @Test fun `spłacone raty`() {
        open(loan.copy(count = 12))
        rule.onNodeWithText("Raty spłacone").assertIsDisplayed()
        rule.onNodeWithText("Ostatnia 10.12.2026").assertIsDisplayed()
        rule.onNodeWithText("12 z 12 rat").assertIsDisplayed()
    }

    @Test fun `powiększona czcionka`() {
        open(fontScale = 1.3f)
        rule.onNodeWithText("Dodaj wpłatę").performScrollTo().assertIsDisplayed()
        rule.photo("zakup-duza-czcionka")
    }

    @Test fun `formularz rat jak na makiecie`() {
        val model = LoanViewModel(SavedStateHandle(), repo) { today }.also { it.state.await { s -> s.ready } }
        model.change { it.copy(amount = "1245,00", date = "2026-01-10", count = "60") }
        rule.show { LoanScreen(model, today) {} }
        rule.onNodeWithText("74 700,00 zł").assertIsDisplayed()
        rule.onNodeWithText("10.12.2030").assertIsDisplayed()
        rule.photo("raty")
    }

    @Test fun `zmieniona liczba rat pyta, czy to pomyłka`() {
        runBlocking { repo.save(divided.copy(added = 0), today) }
        val model = LoanViewModel(SavedStateHandle(), repo) { today }.also { it.state.await { s -> s.ready } }
        model.change { it.copy(count = "72") }
        rule.show { LoanScreen(model, today) {} }
        rule.onNodeWithText("Skąd inna liczba rat?").assertIsDisplayed()
        rule.photo("raty-pomylka")
        rule.onNodeWithText("Zmienił ją bank albo nadpłata").performClick()
        rule.waitUntil { !model.state.value.corrects }
        rule.onNodeWithText("Dodane już raty (12) zostają bez zmian.").performScrollTo().assertIsDisplayed()
    }
}
