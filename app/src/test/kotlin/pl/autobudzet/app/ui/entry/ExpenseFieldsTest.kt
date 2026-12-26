package pl.autobudzet.app.ui.entry

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.scan.FakeCamera
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class ExpenseFieldsTest : FormTest() {
    @get:Rule val rule = createComposeRule()

    private fun open(category: Long? = null, id: Long? = null, fontScale: Float = 1f): ExpenseViewModel {
        val model = ExpenseViewModel(SavedStateHandle(), repo, id, category) { today.atTime(NOW) }
        model.state.await { it.ready }
        rule.show(fontScale) { EntryScreen(EntryKind.EXPENSE, model, FakeCamera(), onLeave = {}, onDelete = if (id == null) null else ({}), today) }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Data").fetchSemanticsNodes().isNotEmpty() }
        return model
    }

    private fun type(label: String, text: String) = rule.onNodeWithContentDescription(label).performTextInput(text)

    @Test fun `wydatek jak na makiecie`() {
        val model = open(BuiltInCategories.PARKING)
        rule.onNodeWithText("Parking").assertIsDisplayed()
        rule.onNodeWithText("Parkingi i opłaty drogowe").assertIsDisplayed()
        rule.onNodeWithContentDescription("Kwota, zł").assertIsFocused()
        type("Kwota, zł", "12")
        rule.onNodeWithContentDescription("Kwota, zł").performImeAction()
        rule.onNodeWithContentDescription("Przebieg, km").assertIsFocused().performImeAction()
        rule.onNodeWithContentDescription("Gdzie").assertIsFocused()
        type("Gdzie", "Parking przy dworcu")
        rule.onNodeWithContentDescription("Gdzie").performImeAction()
        rule.onNodeWithContentDescription("Opis").assertIsFocused()
        rule.waitUntil(5_000) { model.state.value.canSave && model.currentForm!!.place == "Parking przy dworcu" }
        rule.photo("wydatek-parking")
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(1200L to "Parking przy dworcu", (entries().maxBy { it.id } as Expense).run { amountGr to place })
    }

    @Test fun `sama kategoria główna jest w tytule, a na pasku zostaje „Zmień”`() {
        open(BuiltInCategories.SERVICE)
        assertEquals(1, rule.countText("Serwis i naprawy"))
        rule.onNodeWithText("Zmień").assertIsDisplayed()
        rule.photo("wydatek-bez-podkategorii")
        rule.onNodeWithText("Zmień").performClick()
        rule.onNodeWithText("Wybierz kategorię").assertIsDisplayed()
        rule.onNodeWithContentDescription("Wróć").performClick()
        rule.onNodeWithContentDescription("Data").assertIsDisplayed()
    }

    @Test fun `kilka pozycji - suma u góry, a kwota przy otwartej pozycji`() {
        val model = open(id = 6)
        rule.waitUntil(5_000) { rule.countText("309,30 zł") == 1 }
        rule.onNodeWithText("Olej i filtr").assertIsDisplayed()
        rule.onNodeWithContentDescription("Razem, zł").assertIsDisplayed().assert(hasStateDescription("309,30"))
        rule.photo("wydatek-pozycje")
        rule.onNodeWithText("40,30").performScrollTo().performClick()
        rule.waitUntil(5_000) { model.currentForm!!.open == 1 }
        rule.onNodeWithContentDescription("Usuń pozycję").performScrollTo().performClick()
        rule.waitUntil(5_000) { model.currentForm!!.single }
        rule.onNodeWithContentDescription("Kwota, zł").assertIsDisplayed()
        assertEquals("269,00", model.currentForm!!.items.single().amount)
    }

    @Test fun `bez kategorii pyta własnymi słowami`() {
        val model = open()
        assertEquals(1, rule.countText("Wydatek"))
        type("Kwota, zł", "250")
        type("Co to było?", "klocki")
        rule.waitUntil(5_000) { model.state.value.suggestions.isNotEmpty() }
        rule.waitForIdle()
        rule.photo("wydatek-bez-kategorii")
        rule.onAllNodesWithText("Wybierz z listy")[0].performScrollTo().performClick()
        rule.onNodeWithText("Wybierz kategorię").assertIsDisplayed()
    }

    @Test fun `kwota jest bez odstępu w tysiącach, a samo otwarcie niczego nie zmienia`() {
        val id = runBlocking { repo.save(Expense(0, 1, today, null, listOf(ExpenseItem(BuiltInCategories.SERVICE, 124500)))) }
        val model = open(id = id)
        rule.onNodeWithContentDescription("Kwota, zł").assertTextContains("1245,00")
        rule.waitForIdle()
        assertEquals(false, model.state.value.changed)
    }

    @Test fun `duża czcionka`() {
        open(BuiltInCategories.PARKING, fontScale = 1.3f)
        type("Kwota, zł", "123456,78")
        rule.waitForIdle()
        rule.photo("wydatek-duza-czcionka")
    }
}
