package pl.autobudzet.app.ui.stats

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.actions
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Period

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class StatsScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()

    private fun model(saved: SavedStateHandle = SavedStateHandle()): StatsViewModel {
        runBlocking { repo.save(sampleEntries.last()) }
        return StatsViewModel(saved, repo) { today }.also { it.state.await { s -> s != null } }
    }

    private fun open(model: StatsViewModel, fontScale: Float = 1f) = rule.show(fontScale) {
        val state by model.state.collectAsState()
        StatsScreen(state, today, model, actions())
    }

    private fun StatsViewModel.await(what: (StatsUiState) -> Boolean) = state.await { it != null && what(it) }!!

    @Test fun `domyślnie bieżący rok`() {
        val state = model().await { true }
        assertEquals(StatsMode.YEAR, state.mode)
        assertEquals("2026", state.label)
        assertEquals(Period.year(2026), state.period)
        assertEquals(false, state.hasNext)
    }

    @Test fun `strzałki zmieniają okres, ale nie dalej niż dziś`() {
        val model = model()
        model.setMode(StatsMode.MONTH)
        assertEquals("Grudzień 2026", model.await { it.mode == StatsMode.MONTH }.label)
        model.previous()
        val november = model.await { it.label == "Listopad 2026" }
        assertEquals(true, november.hasNext)
        assertEquals(52240L, november.stats.totalGr)
        model.next()
        model.await { it.label == "Grudzień 2026" }
        model.next()
        assertEquals("Grudzień 2026", model.await { true }.label)
    }

    @Test fun `zakres zamienia daty podane odwrotnie i przetrwa zamknięcie aplikacji`() {
        val saved = SavedStateHandle()
        val model = model(saved)
        model.setMode(StatsMode.RANGE)
        model.setFrom(LocalDate.of(2026, 12, 1))
        model.setTo(LocalDate.of(2026, 11, 1))
        val state = model.await { it.mode == StatsMode.RANGE && it.period.from == LocalDate.of(2026, 11, 1) }
        assertEquals(Period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), state.period)
        val restored = StatsViewModel(SavedStateHandle(saved.keys().associateWith { saved[it] }), repo) { today }
        assertEquals(state.period, restored.await { true }.period)
    }

    @Test fun `pokazuje liczby i cztery wykresy`() {
        open(model())
        rule.onNodeWithText("2 272,43 zł").assertIsDisplayed()
        rule.onNodeWithText("6,9").assertIsDisplayed()
        rule.onNodeWithText("1,24").assertIsDisplayed()
        rule.onNodeWithText("1 831").assertIsDisplayed()
        rule.onNodeWithContentDescription("Następny okres").assertIsNotEnabled()
        rule.photo("statystyki")
        rule.onNodeWithContentDescription("Spalanie: 3 pomiary, od 6,8 do 7,1, ostatni 6,9").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Cena paliwa: 4 pomiary, od 6,08 do 6,19, ostatni 6,08").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Paliwo i ładowanie").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("1 026,13 zł").assertIsDisplayed()
        rule.photo("statystyki-dol")
    }

    @Test fun `kategoria rozwija podkategorie`() {
        runBlocking {
            repo.save(Expense(20, 1, LocalDate.of(2026, 12, 5), null, listOf(ExpenseItem(6001, 3600), ExpenseItem(BuiltInCategories.TYRE_CHANGE, 20000))))
        }
        open(model())
        rule.onAllNodesWithText("Płyn do spryskiwaczy").assertCountEquals(0)
        // Ostatni wiersz przewinięty do końca nie chowa się pod kołem z plusem
        rule.onNodeWithText("Parkingi i opłaty drogowe").performScrollTo()
        rule.onNodeWithText("Eksploatacja i czystość").performClick()
        rule.onNodeWithText("Płyn do spryskiwaczy").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("71,00 zł").assertIsDisplayed()
        rule.onNodeWithText("Opony i koła").performScrollTo()
        rule.photo("statystyki-podkategorie")
    }

    @Test fun `zakup auta jest osobno, a przełącznik go dolicza`() {
        runBlocking { repo.save(Expense(20, 1, LocalDate.of(2026, 12, 5), null, listOf(ExpenseItem(2002, 2000000)))) }
        open(model())
        rule.onNodeWithText("2 272,43 zł").assertIsDisplayed()
        rule.onNodeWithText("1 831 km").assertIsDisplayed()
        rule.onNodeWithText("1,24").assertIsDisplayed()
        rule.onNodeWithText("12,16").assertIsDisplayed()
        rule.photo("statystyki-zakup")
        rule.onNodeWithText("Licz też zakup auta").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("22 272,43 zł").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("1,24").assertIsDisplayed()
    }

    @Test fun `okres bez danych mówi to wprost`() {
        val model = model()
        repeat(2) { model.previous() }
        model.await { it.label == "2024" }
        open(model)
        rule.onNodeWithText("0,00 zł").assertIsDisplayed()
        rule.onNodeWithText("Brak wpisów w tym okresie.").assertIsDisplayed()
        rule.onAllNodesWithText("–").assertCountEquals(3)
        rule.photo("statystyki-pusto")
    }

    @Test fun `wykres miesięcy rysuje się dla każdej ich liczby`() {
        val model = model()
        model.setMode(StatsMode.RANGE)
        open(model)
        for (months in listOf(1, 2, 3, 5, 6, 14, 40)) {
            val from = today.minusMonths(months - 1L).withDayOfMonth(1)
            model.setFrom(from)
            model.setTo(today)
            model.await { it.period.from == from }
            rule.waitForIdle()
            rule.photo("statystyki-miesiace-$months")
        }
    }

    @Test fun `powiększona czcionka`() {
        open(model(), fontScale = 1.3f)
        rule.photo("statystyki-duza-czcionka")
    }
}
