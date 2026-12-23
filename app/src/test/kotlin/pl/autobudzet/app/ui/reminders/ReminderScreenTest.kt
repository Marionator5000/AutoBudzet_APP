package pl.autobudzet.app.ui.reminders

import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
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
}
