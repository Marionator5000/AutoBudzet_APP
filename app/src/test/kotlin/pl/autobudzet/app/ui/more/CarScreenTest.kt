package pl.autobudzet.app.ui.more

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class CarScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()

    /** Kosz jest na górze, a treść się przewija, więc odpowiedź musi być widać bez przewijania, także przy większej czcionce. */
    @Test fun `po dotknięciu kosza widać, że trwa usuwanie, a potem, że się nie udało`() {
        val asideEnded = CompletableDeferred<Unit>()
        var deleted = 0
        val model = CarViewModel(SavedStateHandle(), repo, 1, putAside = { asideEnded.await(); throw IOException("ENOSPC") }) { today }
        rule.show(1.3f) { CarScreen(model, {}, {}, { deleted++ }, {}, {}) }
        rule.waitUntil(5_000) { bins() == 1 }
        rule.onNodeWithContentDescription("Usuń").performClick()
        rule.waitUntil(5_000) { rule.countText("Usunąć auto Moje auto?") == 1 }
        rule.photo("auto-usun-pytanie")
        rule.onNodeWithText("Usuń auto").performClick()
        rule.waitUntil(5_000) { rule.countText("Chwila…") == 1 }
        rule.onNodeWithText("Chwila…").assertIsDisplayed()
        rule.onNodeWithText("Zapisz").assertIsNotEnabled()
        assertEquals("drugi raz nie da się usunąć", 0, bins())
        asideEnded.complete(Unit)
        val reason = "Za mało miejsca w telefonie. Nic się nie zmieniło."
        rule.waitUntil(5_000) { rule.countText(reason) == 1 }
        rule.onNodeWithText(reason).assertIsDisplayed()
        rule.photo("auto-nieusuniete")
        assertEquals(1 to 0, bins() to deleted)
    }

    private fun bins() = rule.onAllNodesWithContentDescription("Usuń").fetchSemanticsNodes().size
}
