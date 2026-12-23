package pl.autobudzet.app.ui.reminders

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.actions
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Mileage
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.sortReminders
import pl.autobudzet.core.status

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

    private fun open(list: List<Reminder>, mileage: Mileage? = Mileage(84390, 34200), fontScale: Float = 1f, onDone: (Long) -> Unit = {}, onOpen: (Long?) -> Unit = {}) =
        rule.show(fontScale) { RemindersScreen(RemindersUiState(mileage, sortReminders(list.map { it.status(mileage, today) })), actions(), onOpen, onDone) }

    @Test fun `lista jak w makiecie`() {
        var opened: Long? = -1
        open(sample) { opened = it }
        rule.onNodeWithText("Przewidywany przebieg: 84 390 km").assertIsDisplayed()
        rule.onNodeWithText("29.12.2026").assertIsDisplayed()
        rule.onNodeWithText("za 6 dni").assertIsDisplayed()
        rule.onNodeWithText("90 070 km, za 5 680 km").assertIsDisplayed()
        rule.onNodeWithText("za ok. 167 dni").assertIsDisplayed()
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
        )
        for (text in listOf("3 dni po terminie", "120 km po terminie", "dziś", "jutro")) rule.onNodeWithText(text).assertIsDisplayed()
        rule.photo("terminy-bliskie")
    }

    @Test fun `najbliższy termin można załatwić z listy, po potwierdzeniu`() {
        var done: Long? = null
        open(sample, onDone = { done = it })
        rule.onNodeWithText("Zrobione").performClick()
        rule.onNodeWithText("Przegląd techniczny: zrobione?").assertIsDisplayed()
        rule.onNodeWithText("Wróć").performClick()
        assertEquals(null, done)
        rule.onNodeWithText("Zrobione").performClick()
        rule.onAllNodesWithText("Zrobione").onLast().performClick()
        assertEquals("Przegląd techniczny".hashCode().toLong(), done)
    }

    @Test fun `bez tempa i bez odczytów nie zgaduje dni`() {
        open(listOf(reminder("Rozrząd", null, 90000)), Mileage(84390, null))
        rule.onNodeWithText("Ostatni przebieg: 84 390 km").assertIsDisplayed()
        rule.onNodeWithText("za 5 610 km").assertIsDisplayed()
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
