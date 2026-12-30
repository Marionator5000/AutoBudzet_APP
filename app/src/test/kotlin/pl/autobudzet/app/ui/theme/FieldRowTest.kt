package pl.autobudzet.app.ui.theme

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.ui.show

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class FieldRowTest {
    @get:Rule val rule = createComposeRule()
    private var value by mutableStateOf("")
    private val typed = mutableListOf<String>()

    private fun open() = rule.show { FieldRow("Kwota", value, { typed += it }) }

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

    @Test fun `odstęp w tysiącach widać, ale nie trafia do wpisanej wartości`() {
        rule.show { FieldRow("Cena auta, zł", value, { typed += it; value = it }, KeyboardType.Decimal) }
        val price = rule.onNodeWithContentDescription("Cena auta, zł")
        price.performTextInput("85000,5")
        rule.waitForIdle()
        assertEquals("85 000,5", shown("Cena auta, zł"))
        price.performTextInput("0")
        rule.waitForIdle()
        assertEquals("85 000,50" to "85000,50", shown("Cena auta, zł") to typed.last())
        assertEquals(emptyList<String>(), typed.filter { ' ' in it })
        rule.onNodeWithText("Cena auta").assertIsDisplayed()
    }

    @Test fun `zapisana kwota z odstępem pokazuje się raz i nie liczy się jako zmiana`() {
        value = "1 245 000,00"
        rule.show { FieldRow("Cena auta, zł", value, { typed += it }, KeyboardType.Decimal) }
        rule.waitForIdle()
        assertEquals("1 245 000,00", shown("Cena auta, zł"))
        assertEquals(emptyList<String>(), typed)
    }

    @Test fun `rok i numer rejestracyjny nie dostają odstępów`() {
        rule.show {
            Column {
                FieldRow("Rok", "2024", {}, KeyboardType.Number)
                FieldRow("Rejestracja", "XX 12345", {})
            }
        }
        assertEquals("2024" to "XX 12345", shown("Rok") to shown("Rejestracja"))
    }

    @Test fun `błędne pole mówi pod kreską, co poprawić`() {
        rule.show { FieldRow("Ilość paliwa, l", "44,1,0", {}, KeyboardType.Decimal, error = true) }
        rule.onNodeWithText("Popraw liczbę").assertIsDisplayed()
    }

    @Test fun `puste pole nie jest błędem, a niedokończona liczba z przecinkiem też nie`() {
        rule.show { FieldRow("Pojemność baku, l", value, { value = it }, KeyboardType.Decimal) }
        rule.onNodeWithText("Popraw liczbę").assertDoesNotExist()
        rule.onNodeWithContentDescription("Pojemność baku, l").performTextInput("50,")
        rule.onNodeWithText("Popraw liczbę").assertDoesNotExist()
        rule.onNodeWithContentDescription("Pojemność baku, l").performTextInput("5,5")
        rule.onNodeWithText("Popraw liczbę").assertIsDisplayed()
    }

    private fun shown(label: String) = rule.onNodeWithContentDescription(label).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
}
