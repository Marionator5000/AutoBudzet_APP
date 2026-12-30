package pl.autobudzet.app.ui.reminders

import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.theme.AppTheme
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Reminder

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class ReminderScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()

    @Test fun `„Zrobione” z listy przesuwa termin raz, także gdy system zamknie i odtworzy aplikację`() {
        val id = runBlocking { repo.save(Reminder(0, 1, "Przegląd", today, null, 12, null)) }
        fun date() = runBlocking { repo.reminders.first().single().date }
        var left = 0
        val system = StateRestorationTester(rule)
        system.setContent {
            // Nowy model po odtworzeniu, tak jak po zamknięciu aplikacji przez system
            val model = remember { ReminderViewModel(SavedStateHandle(), repo, id) { today } }
            AppTheme { ReminderScreen(model, isNew = false, onLeave = { left++ }, onAddEntry = {}, finish = true, today = today) }
        }
        rule.waitUntil(5_000) { rule.countText("Dodać wpis do historii?") == 1 }
        rule.onNodeWithText("Dodaj wpis").assertIsDisplayed()
        assertEquals(today.plusYears(1) to 0, date() to left)
        system.emulateSavedInstanceStateRestore()
        rule.waitUntil(5_000) { left == 1 }
        assertEquals(today.plusYears(1), date())
    }

    @Test fun `godzinę wybiera się pod datą, a opis od razu ją podaje`() {
        val id = runBlocking { repo.save(Reminder(0, 1, "Badanie techniczne", today.plusDays(12), null, 12, null, time = LocalTime.of(18, 30))) }
        val model = ReminderViewModel(SavedStateHandle(), repo, id) { today }
        rule.setContent { AppTheme { ReminderScreen(model, isNew = false, onLeave = {}, onAddEntry = {}, today = today) } }
        rule.waitUntil(5_000) { rule.countText("18:30") == 1 }
        rule.onNodeWithText("Przypomnę 7 dni albo 300 km wcześniej i drugi raz w dniu terminu, o 18:30.").assertIsDisplayed()
        rule.photo("termin-godzina")
        rule.onNodeWithContentDescription("Godzina").performClick()
        rule.waitUntil(5_000) { rule.countText("O której przypomnieć") == 1 }
        rule.photo("termin-zegar")
        assertEquals("godziny nie da się usunąć, bo zawsze jakaś jest", 0, rule.countText("Usuń godzinę"))
        rule.onNodeWithText("Wybierz").performClick()
        rule.waitUntil(5_000) { rule.countText("O której przypomnieć") == 0 }
        model.setTime(LocalTime.of(7, 5))
        rule.waitUntil(5_000) { rule.countText("7:05") == 1 }
    }
}
