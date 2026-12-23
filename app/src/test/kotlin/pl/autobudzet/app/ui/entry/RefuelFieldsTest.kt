package pl.autobudzet.app.ui.entry

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class RefuelFieldsTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private var left = 0

    private fun open(dark: Boolean = false, fontScale: Float = 1f): RefuelViewModel {
        val model = RefuelViewModel(SavedStateHandle(), repo, null) { today.atTime(NOW) }
        model.state.await { it.ready }
        rule.show(dark, fontScale) {
            val state by model.state.collectAsState()
            FormScaffold("Nowe tankowanie", state.changed, state.problem, !state.canSave, doubt = null, onBack = { left++ }, onSave = model::save) { RefuelFields(state, today, model) }
        }
        return model
    }

    private fun type(label: String, text: String) = rule.onNodeWithContentDescription(label).performTextInput(text)

    @Test fun `wypełnienie formularza włącza zapisywanie`() {
        val model = open()
        rule.onNodeWithText("Zapisz").assertIsNotEnabled()
        rule.onNodeWithText("Wpisz przebieg").assertIsDisplayed()
        type("Przebieg, km", "84320")
        type("Cena za litr, zł", "6,08")
        type("Kwota, zł", "268,13")
        rule.waitUntil(5_000) { model.state.value.canSave }
        rule.onNodeWithText("44,10").assertIsDisplayed()
        rule.onNodeWithText("6,9").assertIsDisplayed()
        rule.photo("tankowanie")
        rule.onNodeWithText("Zapisz").assertIsEnabled().performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(8, entries().size)
    }

    @Test fun `podpowiedź stacji wypełnia pole`() {
        val model = open()
        rule.waitUntil(5_000) { model.state.value.stations.isNotEmpty() }
        rule.onNodeWithText("Przy obwodnicy").performClick()
        assertEquals("Przy obwodnicy", model.currentForm!!.station)
    }

    @Test fun `powrót z niezapisanymi zmianami pyta`() {
        val model = open()
        type("Przebieg, km", "84320")
        rule.waitUntil(5_000) { model.state.value.changed }
        rule.onNodeWithContentDescription("Wróć").performClick()
        rule.onNodeWithText("Odrzucić zmiany?").assertIsDisplayed()
        assertEquals(0, left)
        rule.onNodeWithText("Odrzuć").performClick()
        assertEquals(1, left)
    }

    @Test fun `godzina otwiera zegar, a „Usuń godzinę” ją czyści`() {
        val model = open()
        rule.onNodeWithText("14:18").performClick()
        rule.onNodeWithText("Godzina wpisu").assertIsDisplayed()
        rule.onNodeWithText("Wybierz").performClick()
        assertEquals("14:18", model.currentForm!!.time)
        rule.onNodeWithText("14:18").performClick()
        rule.onNodeWithText("Usuń godzinę").performClick()
        assertEquals("", model.currentForm!!.time)
        rule.waitUntil(5_000) { rule.countText("14:18") == 0 }
    }

    @Test fun `powrót bez zmian nie pyta`() {
        open()
        rule.onNodeWithContentDescription("Wróć").performClick()
        assertEquals(1, left)
    }

    @Test fun `ostrzeżenie o przebiegu w trybie ciemnym i z dużą czcionką`() {
        open(dark = true, fontScale = 1.3f)
        type("Przebieg, km", "83000")
        rule.waitUntil(5_000) { rule.countText("O 790 km mniej niż ostatnio (83 790 km). Możesz zapisać mimo to.") == 1 }
        rule.photo("tankowanie-ostrzezenie")
    }
}
