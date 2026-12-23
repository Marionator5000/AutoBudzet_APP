package pl.autobudzet.app.ui.history

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.AddMenu
import pl.autobudzet.app.ui.QuickAdd
import pl.autobudzet.app.ui.categories
import pl.autobudzet.app.ui.entry.EntryKind
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.quickAdds
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.core.BackupNotice
import pl.autobudzet.core.Entry
import pl.autobudzet.core.History
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = A41)
class HistoryScreenTest {
    @get:Rule val rule = createComposeRule()
    private var opened: Entry? = null
    private var picked: QuickAdd? = null
    private val quick = quickAdds(sampleEntries, categories, today)

    private fun open(entries: List<Entry> = sampleEntries, day: LocalDate = today, dark: Boolean = false, fontScale: Float = 1f) =
        rule.show(dark, fontScale) {
            HistoryScreen(historyState(History.build(entries, categories), day), add = AddMenu(quick) { picked = it }, onOpen = { opened = it })
        }

    @Test fun `na górze jest suma bieżącego miesiąca`() {
        open()
        rule.onNodeWithText("Grudzień 2026").assertIsDisplayed()
        rule.onNodeWithText("612,43 zł").assertIsDisplayed()
        rule.onNodeWithText("Listopad 2026").assertIsDisplayed()
        rule.onNodeWithText("522,40 zł").assertIsDisplayed()
        rule.photo("historia")
    }

    @Test fun `wpis pokazuje datę, spalanie albo przebieg i kwotę`() {
        open()
        rule.onNodeWithText("21.12, 6,9 l/100 km").assertIsDisplayed()
        rule.onNodeWithText("268,13").assertIsDisplayed()
        rule.onNodeWithText("Olej i filtr").assertIsDisplayed()
        rule.onNodeWithText("03.12, 83 790 km").assertIsDisplayed()
        rule.onNodeWithText("14.12").assertIsDisplayed()
    }

    @Test fun `miesiąc bez wpisów pokazuje zero, a starsze zostają pod nim`() {
        open(day = LocalDate.of(2027, 1, 2))
        rule.onNodeWithText("Styczeń 2027").assertIsDisplayed()
        rule.onNodeWithText("0,00 zł").assertIsDisplayed()
        rule.onNodeWithText("Grudzień 2026").assertIsDisplayed()
    }

    @Test fun `pusta historia zachęca do pierwszego wpisu`() {
        open(emptyList())
        rule.onNodeWithText("Dodaj pierwsze tankowanie", substring = true).assertIsDisplayed()
        rule.photo("historia-pusta")
    }

    @Test fun `dotknięcie wpisu go otwiera`() {
        open()
        rule.onNodeWithText("Myjnia").performClick()
        assertEquals(7L, opened!!.id)
    }

    @Test fun `są tylko zakładki, które działają`() {
        open()
        rule.onNodeWithText("Historia").assertIsDisplayed()
        rule.onNodeWithText("Więcej").assertIsDisplayed()
        rule.onAllNodesWithText("Statystyki").assertCountEquals(0)
        rule.onAllNodesWithText("Terminy").assertCountEquals(0)
    }

    @Test fun `tryb ciemny`() {
        open(dark = true)
        rule.photo("historia-ciemna")
    }

    @Test fun `powiększona czcionka`() {
        open(fontScale = 1.3f)
        rule.onNodeWithContentDescription("Dodaj wpis").assertIsDisplayed()
        rule.photo("historia-duza-czcionka")
    }

    @Test fun `przypomnienie o kopii prowadzi do Więcej`() {
        var tab: AppTab? = null
        val state = historyState(History.build(sampleEntries, categories), today)
        rule.show { HistoryScreen(state.copy(notice = BackupNotice.STALE), add = AddMenu(quick) {}, onOpen = {}, onTab = { tab = it }) }
        rule.onNodeWithText("Kopia czeka od kilku dni").assertIsDisplayed()
        rule.photo("historia-kopia")
        rule.onNodeWithText("Przejdź do kopii").performClick()
        assertEquals(AppTab.MORE, tab)
    }

    @Test fun `koło z plusem otwiera krótką listę najczęstszych wpisów`() {
        assertEquals(listOf("Tankowanie", "Myjnia", "Parking", "OC/AC", "Serwis", "Inny wydatek"), quick.map { it.label })
        open(entries = emptyList())
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Inny wydatek").assertIsDisplayed()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/zrzuty/lista-plus.png")
        rule.onNodeWithText("Myjnia").performClick()
        rule.waitForIdle()
        assertEquals(QuickAdd("Myjnia", EntryKind.EXPENSE, 3), picked)
    }
}
