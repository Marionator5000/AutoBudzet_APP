package pl.autobudzet.app.ui.entry

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Refuel

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class PreviewScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private var back = 0

    @Before fun lastRefuelToo() { runBlocking { repo.save(sampleEntries.last()) } }

    private fun open(id: Long, fontScale: Float = 1f): PreviewViewModel {
        val model = PreviewViewModel(SavedStateHandle(), repo, id)
        rule.show(fontScale) {
            val state = model.state.collectAsStateWithLifecycle().value
            PreviewScreen(state, onBack = { back++ }, onShow = model::show, onEdit = {}, onDelete = { runBlocking { repo.delete(it) } }, onTank = {})
        }
        // Sam stan nie wystarczy: na wolnym komputerze ekran rysuje się chwilę później
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Popraw").fetchSemanticsNodes().isNotEmpty() }
        return model
    }

    private fun tank(ml: Long?) = runBlocking { repo.saveCar(repo.car.first()!!.copy(tankMl = ml)) }
    private fun lastRefuel() = entries().filterIsInstance<Refuel>().maxBy { it.date }
    private fun shown(vararg texts: String) = texts.forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }

    @Test fun `tankowanie jak na makiecie`() {
        tank(60_000)
        runBlocking { repo.save(lastRefuel().copy(time = LocalTime.of(17, 42))) }
        open(lastRefuel().id)
        assertEquals("kwota jest u góry i w tabelce", 2, rule.countText("268,13 zł"))
        shown("21 grudnia 2026, 17:42", "6,08 zł", "44,10 l", "84 320 km", "74%", "44,10 l z 60 l baku", "Do pełna", "Przy obwodnicy", "639 km", "6,9 l/100 km", "0,42 zł")
        rule.onNodeWithContentDescription("Nowszy wpis").assertIsNotEnabled()
        rule.onNodeWithText("Tankowanie").assertIsDisplayed()
        rule.photo("podglad-tankowanie")
    }

    @Test fun `tankowanie przy dużej czcionce`() {
        tank(60_000)
        open(lastRefuel().id, fontScale = 1.3f)
        rule.photo("podglad-tankowanie-duza-czcionka")
        shown("Cena za kilometr")
    }

    @Test fun `dolanie nie do pełna nie ma spalania ani ceny kilometra`() {
        tank(60_000)
        val id = runBlocking { repo.save(lastRefuel().copy(id = 0, date = LocalDate.of(2026, 12, 22), odometerKm = 84500, amountGr = 12160, volumeMl = 20000, full = false)) }
        open(id)
        shown("33%", "Nie do pełna", "180 km")
        assertEquals("spalanie i cena kilometra", 2, rule.countText("–"))
        rule.photo("podglad-tankowanie-nie-do-pelna")
    }

    @Test fun `pominięte tankowanie tłumaczy brak odległości i zużycia`() {
        tank(60_000)
        runBlocking { repo.save(lastRefuel().copy(missedPrevious = true)) }
        open(lastRefuel().id)
        shown("Przy obwodnicy", "Pominięto poprzednie tankowanie")
        assertEquals("odległość, zużycie i cena kilometra", 3, rule.countText("–"))
        rule.photo("podglad-tankowanie-pominiete")
    }

    @Test fun `bardzo duża czcionka na wąskim telefonie zmniejsza liczby zamiast je ucinać`() {
        tank(60_000)
        runBlocking { repo.save(lastRefuel().copy(amountGr = 123456)) }
        open(lastRefuel().id, fontScale = 2f)
        shown("Cena za kilometr")
        rule.photo("podglad-tankowanie-ogromna-czcionka")
        for (text in listOf("1 234,56 zł", "6,9 l/100 km", "6,08 zł", "84 320 km", "44,10 l", "0,42 zł")) {
            val results = mutableListOf<TextLayoutResult>()
            rule.onAllNodesWithText(text).fetchSemanticsNodes().forEach { it.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
            assertEquals("cała liczba się mieści: $text", List(results.size) { false }, results.map { it.hasVisualOverflow })
        }
    }

    @Test fun `długi opis jedynej pozycji widać w całości`() {
        val text = "Wymiana uszczelki pod głowicą i planowanie głowicy razem z nowymi śrubami i płynem"
        val id = runBlocking { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 4), null, listOf(ExpenseItem(BuiltInCategories.SERVICE, 180000, text)))) }
        open(id)
        val results = mutableListOf<TextLayoutResult>().also { list -> rule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(list) }
        assertEquals(false, results.single().hasVisualOverflow)
    }

    @Test fun `wydatek z kilku pozycji`() {
        val id = runBlocking {
            repo.save(Expense(0, 1, LocalDate.of(2026, 12, 3), 83790, listOf(
                ExpenseItem(BuiltInCategories.SERVICE, 21430, "Olej silnikowy"), ExpenseItem(BuiltInCategories.SERVICE, 3500, "Filtr oleju"), ExpenseItem(BuiltInCategories.SERVICE, 6000, "Robocizna"),
            ), "Auto Serwis", LocalTime.of(9, 15)))
        }
        val model = open(id)
        shown("3 grudnia 2026, 9:15", "309,30 zł", "83 790 km", "Serwis i naprawy", "Olej silnikowy", "214,30", "Filtr oleju", "35,00", "Robocizna", "60,00")
        rule.photo("podglad-wydatek")
        rule.onNodeWithContentDescription("Starszy wpis").performClick()
        rule.waitUntil(5_000) { model.state.value.preview?.entry?.id != id }
        rule.onNodeWithContentDescription("Nowszy wpis").performClick()
        rule.waitUntil(5_000) { rule.countText("309,30 zł") == 1 }
    }

    @Test fun `jedna pozycja nie powtarza kwoty`() {
        val id = runBlocking { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 4), null, listOf(ExpenseItem(BuiltInCategories.CAR_WASH, 3500, "z woskiem")))) }
        open(id)
        rule.onNodeWithText("Myjnia").assertIsDisplayed()
        shown("4 grudnia 2026", "35,00 zł", "Eksploatacja i czystość", "z woskiem")
        assertEquals(0, rule.countText("35,00") + rule.countText("Przebieg"))
        rule.photo("podglad-myjnia")
    }

    @Test fun `rata jak na makiecie`() {
        runBlocking { repo.save(Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10))), today) }
        val rate = entries().single { it.date == LocalDate.of(2026, 12, 10) } as Expense
        runBlocking { repo.save(rate.copy(odometerKm = 84105)) }
        open(rate.id)
        rule.onNodeWithText("Rata 12 z 60").assertIsDisplayed()
        shown("10 grudnia 2026", "1 245,00 zł", "84 105 km", "Zakup i finansowanie", "Z czego się składa", "863,90 zł", "381,10 zł", "50 046,50 zł")
        rule.photo("podglad-rata")
    }

    @Test fun `usuwa dopiero po pytaniu, a potem zamyka się raz`() {
        open(lastRefuel().id)
        val before = entries().size
        rule.onNodeWithContentDescription("Usuń").performClick()
        rule.onNodeWithText("Wróć").performClick()
        assertEquals(before, entries().size)
        rule.onNodeWithContentDescription("Usuń").performClick()
        rule.onNodeWithText("Usuń").performClick()
        rule.waitUntil(5_000) { back == 1 }
        assertEquals(before - 1, entries().size)
    }
}
