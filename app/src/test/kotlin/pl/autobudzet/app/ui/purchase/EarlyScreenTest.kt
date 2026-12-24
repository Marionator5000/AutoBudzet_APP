package pl.autobudzet.app.ui.purchase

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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.car.KnownPurchase
import pl.autobudzet.app.ui.car.PurchaseFields
import pl.autobudzet.app.ui.car.PurchaseForm
import pl.autobudzet.app.ui.car.PurchaseKind
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Former
import pl.autobudzet.core.Loan
import pl.autobudzet.core.rateNano

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class EarlyScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val plan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!))

    @Before fun loan() = runBlocking { repo.save(plan, today) }

    private fun open(payOff: Boolean, fontScale: Float = 1f, form: EarlyForm) {
        val model = EarlyViewModel(SavedStateHandle(), repo, payOff) { today }.also { it.state.await { s -> s.math != null } }
        model.change { form }
        model.state.await { it.form == form }
        rule.show(fontScale) { EarlyScreen(model, today) {} }
    }

    private fun shown(vararg texts: String) = texts.forEach { rule.onNodeWithText(it).assertIsDisplayed() }

    @Test fun `nadpłata jak na makiecie`() {
        open(false, form = EarlyForm("2026-12-20", "10000,00"))
        shown("Krótszy kredyt", "37 zamiast 48", "10.01.2030", "3 773,34 zł", "Niższa rata", "996,23 zł", "10.12.2030", "1 940,96 zł")
        rule.photo("nadplata")
    }

    @Test fun `niższa rata przy powiększonej czcionce`() {
        open(false, fontScale = 1.3f, form = EarlyForm("2026-06-20", "10000", lower = true))
        rule.onNodeWithText("W 6 ratach po tym dniu zmieni się podział na kredyt i odsetki, także poprawiony ręcznie. Kwoty tych rat zostaną.").performScrollTo().assertIsDisplayed()
        rule.photo("nadplata-duza-czcionka")
    }

    @Test fun `spłata całości jak na makiecie`() {
        open(true, form = EarlyForm("2026-12-20"))
        shown("50 169,67", "50 046,50 zł", "123,17 zł", "Odsetki, których już nie zapłacisz", "9 590,33 zł", "Zapisz spłatę")
        rule.photo("splata")
    }

    @Test fun `dużo większa kwota pyta o kwotę, a nie o przebieg`() {
        open(true, form = EarlyForm("2026-12-20", "55000"))
        rule.onNodeWithText("Zapisz spłatę").performClick()
        shown("Zapisać taką kwotę?", "Kwota jest o 4 953,50 zł większa niż pozostały kredyt. Ta różnica trafi do odsetek.")
    }

    private fun schedule() = PurchaseViewModel(repo).state.await { it?.repaid != null }

    @Test fun `harmonogram jak na makiecie, otwarty przy następnej racie`() {
        rule.show { ScheduleScreen(schedule()) {} }
        shown("Zostało 48 rat", "do 10.12.2030", "50 046,50 zł", "9 713,50 zł", "11. rata, 10.11.2026", "13. rata, 10.01.2027", "zostanie 49 176,13", "kredyt 870,37", "odsetki 374,63")
        rule.photo("harmonogram")
    }

    @Test fun `harmonogram dawnego auta kończy się na zapłaconych ratach`() {
        runBlocking { repo.setFormer(1, Former(today)) }
        rule.show { ScheduleScreen(schedule()) {} }
        shown("Raty zatrzymane", "Spłacony kredyt", "12. rata, 10.12.2026")
        assertEquals(0, rule.countText("13. rata, 10.01.2027"))
    }

    @Test fun `odsetki zamiast raty jak na makiecie`() {
        val form = PurchaseForm(PurchaseKind.LOAN, "85000,00", "2025-12-03", own = "25000,00", count = "60", first = "2026-01-10", interest = "14700,00")
        rule.show {
            FormScaffold("Zakup", changed = false, problem = null, blocked = false, doubt = null, onBack = {}, onSave = {}) {
                PurchaseFields(form, KnownPurchase(today), emptyList(), PurchaseKind.entries, today) {}
            }
        }
        shown("Odsetki razem, zł", "Rata, zł (policzona)", "1 245,00", "Wpisz odsetki albo ratę, zależnie od tego, co masz w umowie. Drugie policzy się samo.")
        rule.photo("zakup-odsetki")
    }
}
