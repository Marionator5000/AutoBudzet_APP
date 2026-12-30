package pl.autobudzet.app.ui.history

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.QuickAdd
import pl.autobudzet.app.ui.actions
import pl.autobudzet.app.ui.categories
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.refuel
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BackupNotice
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Refuel

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = A41)
class HistoryScreenTest {
    @get:Rule val rule = createComposeRule()
    private var opened: Entry? = null
    private var picked: QuickAdd? = null

    private fun open(entries: List<Entry> = sampleEntries, day: LocalDate = today, fontScale: Float = 1f) =
        rule.show(fontScale) {
            HistoryScreen(historyState(entries, categories, day), actions(onAdd = { picked = it }), onOpen = { opened = it })
        }

    /** Tak jak na ekranie: odstępy w środku nie dają się złamać. */
    private fun line(vararg parts: String) = parts.joinToString(" · ") { it.replace(' ', '\u00A0') }

    @Test fun `tankowanie mieści się w jednym wierszu`() {
        open()
        fun height(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().size.height
        assertEquals(height("21 gru"), height(line("84 320 km", "6,9 l/100 km", "44,10 l")))
    }

    @Test fun `tankowanie nie do pełna i pierwsze, bez spalania`() {
        open(listOf(refuel(1, LocalDate.of(2026, 12, 1), 84000, 40000, 24000, 6000), refuel(2, LocalDate.of(2026, 12, 5), 84300, 20000, 12000, 6000).copy(full = false)))
        rule.onNodeWithText(line("84 000 km", "40,00 l")).assertIsDisplayed()
        rule.onNodeWithText(line("84 300 km", "nie do pełna", "20,00 l")).assertIsDisplayed()
    }

    @Test fun `na górze jest suma bieżącego miesiąca`() {
        open()
        rule.onNodeWithText("Grudzień 2026").assertIsDisplayed()
        rule.onNodeWithText("612,43 zł").assertIsDisplayed()
        rule.onNodeWithText("Listopad 2026").assertIsDisplayed()
        rule.onNodeWithText("639\u00A0km  ·  cały rok 2\u00A0272,43\u00A0zł").assertIsDisplayed()
        rule.onNodeWithText("522,40\u00A0zł  ·  1\u00A0192\u00A0km").assertIsDisplayed()
        rule.onNodeWithText("Wydano 54% mniej niż w październiku").assertIsDisplayed()
        rule.photo("historia")
    }

    @Test fun `po lewej przebieg, a przy tankowaniu też spalanie i litry, po prawej kwota i data`() {
        open()
        rule.onNodeWithText(line("84 320 km", "6,9 l/100 km", "44,10 l")).assertIsDisplayed()
        rule.onNodeWithText("21 gru").assertIsDisplayed()
        rule.onNodeWithText("268,13").assertIsDisplayed()
        rule.onNodeWithText("Olej i filtr").assertIsDisplayed()
        rule.onNodeWithText(line("83 790 km")).assertIsDisplayed()
        rule.onNodeWithText("3 gru").assertIsDisplayed()
        rule.onNodeWithText("14 gru").assertIsDisplayed()
    }

    @Test fun `godziny nie widać, ale układa wpisy z jednego dnia od najpóźniejszego`() {
        val day = LocalDate.of(2026, 12, 22)
        open(listOf(refuel(30, day, 84400, 5000, 3040, 6080).copy(time = LocalTime.of(9, 5)), expense(31, day, 3500, 6005).copy(time = LocalTime.of(17, 42))))
        rule.onAllNodesWithText("22 gru").assertCountEquals(2)
        rule.onAllNodesWithText("17:42", substring = true).assertCountEquals(0)
        val top = { text: String -> rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(true, top("Myjnia") < top("Tankowanie"))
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

    @Test fun `cztery zakładki`() {
        open()
        rule.onNodeWithText("Historia").assertIsDisplayed()
        rule.onNodeWithText("Więcej").assertIsDisplayed()
        rule.onNodeWithText("Statystyki").assertIsDisplayed()
        rule.onNodeWithText("Terminy").assertIsDisplayed()
    }

    /** Te same wpisy rok wcześniej i dwa z bieżącego roku. */
    private val twoYears = listOf(
        refuel(50, LocalDate.of(2026, 1, 6), 84900, 42000, 25575, 6090), expense(51, LocalDate.of(2026, 1, 13), 23000, 8001), expense(52, LocalDate.of(2026, 1, 27), 2200, 6005),
    ) + sampleEntries.map { if (it is Refuel) it.copy(date = it.date.minusYears(1)) else (it as Expense).copy(date = it.date.minusYears(1)) }

    @Test fun `zakończony rok ma kartę nad swoim ostatnim miesiącem`() {
        open(twoYears, LocalDate.of(2026, 1, 28))
        rule.onNodeWithText("Rok 2025").assertIsDisplayed()
        rule.onNodeWithText("2\u00A0272,43\u00A0zł  ·  1\u00A0831\u00A0km").assertIsDisplayed()
        rule.onNodeWithText("Grudzień 2025").assertIsDisplayed()
        assertEquals("styczeń to na razie cały rok, więc nie powtarza sumy", 0, rule.onAllNodesWithText("cały rok", substring = true).fetchSemanticsNodes().size)
        rule.photo("historia-rok")
    }

    @Test fun `karta roku z dużą czcionką`() {
        open(twoYears, LocalDate.of(2026, 2, 3), fontScale = 1.3f)
        rule.photo("historia-rok-duza-czcionka")
    }

    @Test fun `lista aut przy dużej czcionce`() {
        rule.show(1.3f) { HistoryScreen(historyState(sampleEntries, categories, today), actions(), onOpen = {}) }
        rule.onNodeWithText("84 320 km").performClick()
        rule.onNodeWithText("Diesel, od 14.06.2024").assertIsDisplayed()
        rule.photo("auta-lista-duza-czcionka")
    }

    @Test fun `na górze jest auto z przebiegiem, a na dole menu z plusem, także na jego wystającej części`() {
        var car = 0L
        rule.show { HistoryScreen(historyState(sampleEntries, categories, today), actions(onCar = { car = it }), onOpen = {}) }
        rule.onNodeWithText("Moje auto").assertIsDisplayed()
        rule.onNodeWithText("84 320 km").performClick()
        rule.onNodeWithText("Diesel, od 14.06.2024").performClick()
        assertEquals(2L, car)
        rule.onNodeWithText("Diesel, od 14.06.2024").assertDoesNotExist()
        val plus = rule.onNodeWithContentDescription("Dodaj wpis")
        val menu = rule.onNodeWithText("Statystyki").fetchSemanticsNode().boundsInRoot
        assertEquals("koło wystaje nad menu", true, plus.fetchSemanticsNode().boundsInRoot.top < menu.top)
        plus.performTouchInput { click(Offset(centerX, 6f)) }
        rule.onNodeWithText("Pozostałe").assertIsDisplayed()
    }

    @Test fun `dotknięcie podsumowania mówi, jaki miesiąc albo rok pokazać`() {
        val asked = mutableListOf<Pair<YearMonth, Boolean>>()
        rule.show { HistoryScreen(historyState(sampleEntries, categories, today), actions(), onOpen = {}, onPeriod = { month, year -> asked += month to year }) }
        rule.onNodeWithText("612,43 zł").performClick()
        rule.onNodeWithText("639\u00A0km  ·  cały rok 2\u00A0272,43\u00A0zł").performClick()
        rule.onNodeWithText("Listopad 2026").performClick()
        assertEquals(listOf(YearMonth.of(2026, 12) to false, YearMonth.of(2026, 12) to true, YearMonth.of(2026, 11) to false), asked)
    }

    @Test fun `dotknięcie minionego roku pokazuje cały ten rok`() {
        var asked: Pair<YearMonth, Boolean>? = null
        rule.show { HistoryScreen(historyState(sampleEntries, categories, LocalDate.of(2027, 1, 5)), actions(), onOpen = {}, onPeriod = { month, year -> asked = month to year }) }
        rule.onNodeWithText("Rok 2026").performClick()
        assertEquals(YearMonth.of(2026, 12) to true, asked)
    }

    @Test fun `powiększona czcionka`() {
        open(fontScale = 1.3f)
        rule.onNodeWithContentDescription("Dodaj wpis").assertIsDisplayed()
        rule.photo("historia-duza-czcionka")
    }

    @Test fun `przypomnienie o kopii prowadzi do Więcej`() {
        var tab: AppTab? = null
        val state = historyState(sampleEntries, categories, today)
        rule.show { HistoryScreen(state.copy(notice = BackupNotice.STALE), actions(onTab = { tab = it }), onOpen = {}) }
        rule.onNodeWithText("Kopia czeka od kilku dni").assertIsDisplayed()
        rule.photo("historia-kopia")
        rule.onNodeWithText("Przejdź do kopii").performClick()
        assertEquals(AppTab.MORE, tab)
    }

    @Test fun `koło z plusem otwiera półkole z czterema przyciskami`() {
        open(entries = emptyList())
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        val places = listOf("Myjnia", "Tankowanie", "Parking", "Pozostałe").map { rule.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        assertEquals("od lewej do prawej", places.sortedBy { it.left }, places)
        assertEquals("nie zachodzą na siebie", 0, places.indices.sumOf { i -> places.drop(i + 1).count { it.overlaps(places[i]) } })
        assertEquals("środkowe są wyżej, a skrajne na tej samej wysokości", listOf(true, true, true), listOf(places[1].top < places[0].top, places[1].top == places[2].top, places[0].top == places[3].top))
        rule.photo("polkole")
        rule.onNodeWithContentDescription("Zamknij").performClick()
        for (item in QuickAdd.entries) {
            rule.onNodeWithContentDescription("Dodaj wpis").performClick()
            rule.onNodeWithText(item.label).performClick()
            assertEquals(item, picked)
            rule.onAllNodesWithText("Pozostałe").assertCountEquals(0)
        }
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        rule.onNodeWithContentDescription("Zamknij").performClick()
        rule.onAllNodesWithText("Pozostałe").assertCountEquals(0)
    }

    @Test fun `półkole nad wpisami i z powiększoną czcionką`() {
        open(fontScale = 1.3f)
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        rule.onNodeWithText("Pozostałe").assertIsDisplayed()
        rule.photo("polkole-duza-czcionka")
    }

    @Test fun `półkole nad wpisami`() {
        open()
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        rule.onNodeWithText("Pozostałe").assertIsDisplayed()
        rule.photo("polkole-wpisy")
    }

    @Test fun `propozycje kategorii są na górze historii`() {
        var opened = false
        val state = historyState(sampleEntries, categories, today)
        rule.show { HistoryScreen(state.copy(toReview = 5), actions(), onOpen = {}, onReview = { opened = true }) }
        rule.onNodeWithText("Mam propozycje dokładniejszych kategorii dla 5 wpisów.").assertIsDisplayed()
        rule.photo("historia-kategorie")
        rule.onNodeWithText("Sprawdź propozycje").performClick()
        assertEquals(true, opened)
    }

}
