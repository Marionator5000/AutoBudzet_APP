package pl.autobudzet.app.ui.reminders

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.AddMenu
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Mileage
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.sortReminders
import pl.autobudzet.core.status
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = A41)
class RemindersScreenTest {
    @get:Rule val rule = createComposeRule()

    private fun reminder(name: String, date: LocalDate?, km: Int? = null) = Reminder(name.hashCode().toLong(), 1, name, date, km, null, null)

    /** Te same terminy co w makiecie. */
    private val sample = listOf(
        reminder("Przegląd techniczny", LocalDate.of(2026, 12, 29)), reminder("Opony na letnie", LocalDate.of(2027, 4, 1)),
        reminder("Rozrząd", null, 90070), reminder("OC/AC", LocalDate.of(2027, 10, 27)), reminder("Olej i filtr", LocalDate.of(2027, 12, 3), 98790),
    )

    private fun open(list: List<Reminder>, mileage: Mileage? = Mileage(84390, 34200), dark: Boolean = false, fontScale: Float = 1f, onOpen: (Long?) -> Unit = {}) =
        rule.show(dark, fontScale) { RemindersScreen(RemindersUiState(mileage, sortReminders(list.map { it.status(mileage, today) })), AddMenu(emptyList()) {}, {}, onOpen) }

    @Test fun `lista jak w makiecie`() {
        var opened: Long? = -1
        open(sample) { opened = it }
        rule.onNodeWithText("Przewidywany przebieg: 84 390 km").assertIsDisplayed()
        rule.onNodeWithText("29.12.2026").assertIsDisplayed()
        rule.onNodeWithText("6").assertIsDisplayed()
        rule.onNodeWithText("90 070 km, za 5 680 km").assertIsDisplayed()
        rule.onNodeWithText("ok. 167").assertIsDisplayed()
        rule.onNodeWithText("3.12.2027 lub 98 790 km").assertIsDisplayed()
        rule.photo("terminy")
        rule.onNodeWithText("Rozrząd").performClick()
        assertEquals("Rozrząd".hashCode().toLong(), opened)
        rule.onNodeWithText("Dodaj termin").performClick()
        assertEquals(null, opened)
    }

    @Test fun `po terminie, dziś i za jeden dzień`() {
        open(
            listOf(
                reminder("Przegląd", today.minusDays(3)), reminder("Gaśnica", today), reminder("OC/AC", today.plusDays(1)),
                reminder("Olej i filtr", today.plusDays(90), 84270),
            ),
            dark = true,
        )
        rule.onNodeWithText("dni po terminie").assertIsDisplayed()
        rule.onNodeWithText("km po terminie").assertIsDisplayed()
        rule.onNodeWithText("120").assertIsDisplayed()
        rule.onNodeWithText("dziś").assertIsDisplayed()
        rule.onNodeWithText("dzień").assertIsDisplayed()
        rule.photo("terminy-ciemne")
    }

    @Test fun `bez tempa i bez odczytów nie zgaduje dni`() {
        open(listOf(reminder("Rozrząd", null, 90000)), Mileage(84390, null))
        rule.onNodeWithText("Ostatni przebieg: 84 390 km").assertIsDisplayed()
        rule.onNodeWithText("5 610").assertIsDisplayed()
    }

    @Test fun `bez żadnego odczytu`() {
        open(listOf(reminder("Rozrząd", null, 90000)), mileage = null)
        rule.onAllNodesWithText("przebieg:", substring = true).assertCountEquals(0)
        rule.onNodeWithText("90 000 km").assertIsDisplayed()
    }

    @Test fun `pusto`() {
        open(emptyList())
        rule.onNodeWithText("Nie ma jeszcze terminów.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Dodaj termin").assertIsDisplayed()
        rule.photo("terminy-puste")
    }

    @Test fun `powiększona czcionka mieści cztery zakładki`() {
        open(sample, fontScale = 1.3f)
        for (tab in listOf("Historia", "Statystyki", "Terminy", "Więcej")) rule.onNodeWithText(tab).assertIsDisplayed()
        rule.photo("terminy-duza-czcionka")
    }
}
