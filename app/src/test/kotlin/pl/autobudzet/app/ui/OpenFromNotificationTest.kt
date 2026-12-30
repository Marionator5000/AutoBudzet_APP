package pl.autobudzet.app.ui

import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.MainActivity
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType

/** Aplikacja nie działa, a uruchamia ją dopiero dotknięcie powiadomienia. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = OfflineApp::class, qualifiers = A41)
class OpenFromNotificationTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<OfflineApp>()

    private fun intent(flags: Int = 0): Intent {
        val id = runBlocking {
            app.repository.saveCar(Car(1, "Moje auto", FuelType.BENZYNA, 80000))
            app.repository.save(expense(0, LocalDate.of(2026, 1, 10), 124500, BuiltInCategories.INSTALLMENT, "13 z 60"))
        }
        return Intent(app, MainActivity::class.java).putExtra(Notifications.OPEN, Notifications.ENTRY + id).addFlags(flags)
    }

    @Test fun `otwiera ratę, a „Wróć” prowadzi do historii`() {
        ActivityScenario.launch<MainActivity>(intent()).use {
            rule.waitUntil(5_000) { rule.countText("Rata 13 z 60") == 1 && rule.onAllNodesWithContentDescription("Usuń").fetchSemanticsNodes().size == 1 }
            rule.onNodeWithContentDescription("Wróć").performClick()
            rule.waitUntil(5_000) { rule.countText("Statystyki") == 1 }
        }
    }

    @Test fun `powrót z listy ostatnich aplikacji nie otwiera jej drugi raz`() {
        ActivityScenario.launch<MainActivity>(intent(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)).use {
            rule.waitUntil(5_000) { rule.countText("Statystyki") == 1 }
            assertEquals(0, rule.onAllNodesWithContentDescription("Usuń").fetchSemanticsNodes().size)
        }
    }
}
