package pl.autobudzet.app.ui.purchase

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.categories
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Loan
import pl.autobudzet.core.due
import pl.autobudzet.core.purchase
import java.time.LocalDate
import java.time.YearMonth

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class PurchaseScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val loan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, added = 12)

    private fun open(loan: Loan = this.loan, dark: Boolean = false, fontScale: Float = 1f) = rule.show(dark, fontScale) {
        val entries = loan.copy(added = 0).due(today, emptyList()).entries + expense(90, LocalDate.of(2025, 12, 3), 2500000, 2002)
        PurchaseScreen(PurchaseUiState(purchase(entries, categories), loan), {}, {}, {}, {}, {})
    }

    @Test fun `ekran jak na makiecie`() {
        open()
        listOf("39 940,00 zł", "1 245,00 zł", "10. dnia miesiąca, następna 10.01.2027", "12 z 60 rat, zostało 59 760,00 zł", "Wpłata własna", "3.12.2025", "25 000,00")
            .forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("zakup-makieta")
    }

    @Test fun `spłacone raty`() {
        open(loan.copy(count = 12))
        rule.onNodeWithText("Raty spłacone").assertIsDisplayed()
        rule.onNodeWithText("Ostatnia 10.12.2026").assertIsDisplayed()
        rule.onNodeWithText("12 z 12 rat").assertIsDisplayed()
    }

    @Test fun `tryb ciemny i powiększona czcionka`() {
        open(dark = true, fontScale = 1.3f)
        rule.onNodeWithText("Dodaj wpłatę").performScrollTo().assertIsDisplayed()
        rule.photo("zakup-ciemny")
    }

    @Test fun `formularz rat jak na makiecie`() {
        val model = LoanViewModel(SavedStateHandle(), repo) { today }.also { it.state.await { s -> s.ready } }
        model.change { it.copy(amount = "1245,00", date = "2026-01-10", count = "60") }
        rule.show { LoanScreen(model, today) {} }
        rule.onNodeWithText("74 700,00").assertIsDisplayed()
        rule.onNodeWithText("10.12.2030").assertIsDisplayed()
        rule.photo("raty")
    }
}
