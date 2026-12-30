package pl.autobudzet.app.ui

import android.Manifest
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.entry.Preview
import pl.autobudzet.app.ui.entry.PreviewScreen
import pl.autobudzet.app.ui.entry.PreviewUiState
import pl.autobudzet.app.ui.scan.FakeCamera
import pl.autobudzet.app.ui.scan.Scan
import pl.autobudzet.app.ui.scan.ScanScreen
import pl.autobudzet.app.ui.start.StartScreen
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.History
import pl.autobudzet.core.ReceiptReader
import pl.autobudzet.core.groups

/** Mały ekran, telefon w poziomie i największa czcionka: nic ważnego nie może zniknąć ani się urwać. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = A41)
class EdgeScreensTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `podgląd wydatku pokazuje, gdzie to było`() {
        val entry = Expense(1, 1, LocalDate.of(2026, 12, 3), 90000, listOf(ExpenseItem(BuiltInCategories.OIL, 26900, "Olej"), ExpenseItem(BuiltInCategories.SERVICE, 20000, "Robocizna")), place = "Warsztat przy Długiej", time = LocalTime.of(12, 0))
        val row = History.build(listOf(entry), categories, null).flatMap { it.rows }.single()
        rule.show { PreviewScreen(PreviewUiState(Preview(row, "Serwis i naprawy", null, null, groups = entry.groups(categories))), {}, {}, {}, {}, {}) }
        rule.onNodeWithText("Warsztat przy Długiej").assertIsDisplayed()
    }

    @Test fun `długie miejsce od cyfry łamie się, zamiast ginąć za krawędzią`() {
        val entry = Expense(1, 1, LocalDate.of(2026, 12, 3), 90000, listOf(ExpenseItem(BuiltInCategories.OIL, 26900, "Olej"), ExpenseItem(BuiltInCategories.SERVICE, 20000, "Robocizna")), place = "11 Listopada 20, parking podziemny przy dworcu głównym", time = LocalTime.of(12, 0))
        val row = History.build(listOf(entry), categories, null).flatMap { it.rows }.single()
        rule.show { PreviewScreen(PreviewUiState(Preview(row, "Serwis i naprawy", null, null, groups = entry.groups(categories))), {}, {}, {}, {}, {}) }
        rule.onNodeWithText("11 Listopada 20, parking podziemny przy dworcu głównym").let { place ->
            place.assertIsDisplayed()
            assertTrue("nazwa wychodzi poza ekran", place.getUnclippedBoundsInRoot().run { left >= 0.dp && right <= 411.dp })
        }
        assertTrue("widać całą nazwę", lines("11 Listopada 20, parking podziemny przy dworcu głównym") >= 2)
    }

    @Config(qualifiers = "w914dp-h411dp-land-420dpi")
    @Test fun `w poziomie widać przycisk zgody na aparat`() {
        rule.show { ScanScreen(Scan(80000, ReceiptReader(today, emptyList()), {}, {}, {}), FakeCamera(), 80000) {} }
        rule.waitForIdle()
        rule.photo("skan-poziomo")
        val height = rule.onNodeWithText("Pozwól na aparat").getUnclippedBoundsInRoot().height
        rule.onNodeWithText("Pozwól na aparat").assertIsDisplayed()
        assertTrue("przycisk ma $height", height >= 48.dp)
    }

    @Config(qualifiers = "w914dp-h411dp-land-420dpi")
    @Test fun `w poziomie obraz z aparatu nie znika pod wynikiem`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        val camera = FakeCamera()
        rule.show { ScanScreen(Scan(80000, ReceiptReader(today, emptyList()), {}, {}, {}), camera, 80000) {} }
        rule.waitForIdle()
        rule.photo("skan-poziomo-aparat")
        val result = rule.onNodeWithText("Szukam przebiegu…").getUnclippedBoundsInRoot()
        val title = rule.onNodeWithText("Krok 1 z 2", substring = true).getUnclippedBoundsInRoot()
        val button = rule.onNodeWithText("Zatwierdź").getUnclippedBoundsInRoot()
        assertTrue("na obraz zostaje ${button.top - title.bottom}", button.top - title.bottom >= 160.dp)
        assertTrue("wynik jest obok obrazu", result.left > 400.dp)
    }

    @Test fun `podpisy w menu plusa nie są ucięte przy największej czcionce`() {
        rule.show(2f) { AddArc(37.dp, androidx.compose.ui.Modifier) {} }
        rule.waitForIdle()
        rule.photo("menu-plusa")
        val cut = QuickAdd.entries.map { it.label }.filter { label ->
            val node = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            val out = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(out)
            out.single().run { didOverflowHeight || didOverflowWidth || size.height < multiParagraph.height }
        }
        assertEquals("ucięte podpisy", emptyList<String>(), cut)
    }

    @Test fun `pole z błędem mówi o tym czytnikowi ekranu`() {
        rule.show { FieldRow("Kwota, zł", "12,3,4", {}, KeyboardType.Decimal, error = true) }
        val said = rule.onNodeWithContentDescription("Kwota, zł").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Error)
        assertTrue("czytnik nie wie o błędzie", said != null)
    }

    @Config(qualifiers = "w320dp-h569dp-320dpi")
    @Test fun `na małym ekranie opis na starcie jest cały nad przyciskami, a „Pomiń” się nie łamie`() {
        var scan by mutableStateOf(false)
        rule.show { if (scan) ScanScreen(Scan(80000, ReceiptReader(today, emptyList()), {}, {}, {}), FakeCamera(), 80000) {} else StartScreen({}, {}) }
        val text = rule.onNodeWithText("Masz już kopię", substring = true).getUnclippedBoundsInRoot()
        val button = rule.onNodeWithText("Zacznij od nowa").getUnclippedBoundsInRoot()
        assertTrue("opis kończy się na ${text.bottom}, a przycisk zaczyna na ${button.top}", text.bottom <= button.top)
        scan = true
        rule.waitForIdle()
        assertEquals(1, lines("Pomiń"))
        rule.photo("skan-maly")
    }

    @Test fun `po uszkodzeniu pliku z wpisami start mówi, co się stało, i najpierw proponuje kopię`() {
        rule.show { StartScreen({}, {}, damaged = true) }
        rule.onNodeWithText("Plik z wpisami się uszkodził", substring = true).assertIsDisplayed()
        assertTrue(rule.onNodeWithText("Odtwórz z kopii").getUnclippedBoundsInRoot().top < rule.onNodeWithText("Zacznij od nowa").getUnclippedBoundsInRoot().top)
        rule.photo("start-uszkodzony")
    }

    private fun lines(text: String): Int {
        val out = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out)
        return out.single().lineCount
    }
}
