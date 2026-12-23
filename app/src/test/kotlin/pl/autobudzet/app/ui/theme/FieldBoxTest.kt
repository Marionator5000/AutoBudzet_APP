package pl.autobudzet.app.ui.theme

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.ui.show

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class FieldBoxTest {
    @get:Rule val rule = createComposeRule()
    private var value by mutableStateOf("")
    private val typed = mutableListOf<String>()

    private fun open() = rule.show { FieldBox("Kwota", value, { typed += it }) }

    private val field get() = rule.onNodeWithContentDescription("Kwota")

    @Test fun `spóźniona odpowiedź na pierwszy znak nie kasuje drugiego`() {
        open()
        field.performTextInput("8")
        field.performTextInput("4")
        rule.runOnIdle { value = "8" }
        rule.waitForIdle()
        field.assertTextContains("84")
        rule.runOnIdle { value = "84" }
        rule.waitForIdle()
        field.assertTextContains("84")
        assertEquals(listOf("8", "84"), typed)
    }

    @Test fun `wartość policzona przez aplikację pojawia się w polu i nie wraca jako wpisana`() {
        open()
        rule.runOnIdle { value = "44,10" }
        rule.waitForIdle()
        field.assertTextContains("44,10")
        assertEquals(emptyList<String>(), typed)
    }

    @Test fun `powrót do poprzedniej treści też jest zmianą`() {
        value = "44,10"
        open()
        field.performTextReplacement("44")
        field.performTextReplacement("44,10")
        rule.waitForIdle()
        assertEquals(listOf("44", "44,10"), typed)
    }
}
