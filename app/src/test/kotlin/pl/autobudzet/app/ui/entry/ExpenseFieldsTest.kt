package pl.autobudzet.app.ui.entry

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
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
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.scan.FakeCamera
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.app.ui.voice.FakeSpeech
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.ScannedLine

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class ExpenseFieldsTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val speech = FakeSpeech()
    private val camera = FakeCamera()

    private fun open(category: Long? = null, id: Long? = null, fontScale: Float = 1f, jobs: Boolean = false): ExpenseViewModel {
        val model = ExpenseViewModel(SavedStateHandle(), repo, id, category) { today.atTime(NOW) }
        model.state.await { it.ready }
        rule.show(fontScale) { EntryScreen(EntryKind.EXPENSE, model, camera, speech, onLeave = {}, onDelete = if (id == null) null else ({}), today, jobs) }
        if (jobs) rule.waitUntil(5_000) { rule.countText("Części i płyny") == 1 } else rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Data").fetchSemanticsNodes().isNotEmpty() }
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

    @Test fun `zapisana faktura - suma u góry, kwoty w wierszach, a opis po dotknięciu nazwy`() {
        val model = open(id = 6)
        rule.onNodeWithText("Serwis i naprawy").assertIsDisplayed()
        rule.onNodeWithContentDescription("Razem, zł (policzone)").assertIsDisplayed()
        rule.onNodeWithText("309,30").assertIsDisplayed()
        rule.onNodeWithContentDescription("Kwota: Filtr").assertTextContains("40,30")
        rule.photo("wydatek-pozycje")
        assertEquals(0, rule.countText("Zmień"))
        rule.onNodeWithText("Filtr").performClick()
        rule.waitUntil(5_000) { rule.countText("Zmień") == 1 }
        rule.photo("wydatek-pozycje-otwarta")
        rule.onAllNodesWithText("Filtr")[0].performClick()
        rule.waitUntil(5_000) { rule.countText("Zmień") == 0 }
        rule.onNodeWithContentDescription("Usuń: Filtr").performClick()
        rule.waitUntil(5_000) { model.currentForm!!.single }
        rule.onNodeWithContentDescription("Kwota, zł").assertTextContains("269,00")
    }

    @Test fun `faktura z serwisu jak na makietach - najpierw lista, potem kwoty`() {
        val model = open(jobs = true)
        rule.onNodeWithText("Zaznacz, co było zrobione").assertIsNotEnabled()
        listOf("Olej", "Filtr oleju", "Filtr powietrza", "Klocki", "Akumulator", "Robocizna").forEach { rule.onNodeWithContentDescription(it).performScrollTo().performClick() }
        rule.photo("serwis-lista")
        rule.onNodeWithText("Dalej, 6 pozycji").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Data").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Razem, zł (policzone)").assertIsFocused().performTextInput("1640")
        listOf("Olej" to "180", "Filtr oleju" to "35", "Filtr powietrza" to "45", "Klocki" to "320", "Akumulator" to "480").forEach { (name, gr) ->
            rule.onNodeWithContentDescription("Kwota: $name").performScrollTo().performTextInput(gr)
        }
        type("Przebieg, km", "84105")
        type("Gdzie", "Auto Serwis")
        rule.waitForIdle()
        rule.waitUntil(5_000) { model.state.value.canSave && model.currentForm!!.place == "Auto Serwis" }
        rule.onNodeWithText("reszta z sumy, policzona").assertExists()
        rule.onNodeWithText("Przebieg").performScrollTo()
        rule.photo("serwis-kwoty")
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().maxBy { it.id } as Expense
        assertEquals(164000L to 58000L, saved.amountGr to saved.items.last().amountGr)
        assertEquals("Auto Serwis", saved.place)
    }

    @Test fun `lista prac - własna pozycja, wyszukiwanie i powrót do formularza z kwotami`() {
        val model = open(jobs = true)
        rule.onNodeWithContentDescription("Klocki").performScrollTo().performClick()
        type("Szukaj albo dopisz własną", "filtr")
        rule.waitUntil(5_000) { rule.countText("Pasuje do") == 1 }
        assertEquals("tylko pasujące", 0, rule.countText("Robocizna"))
        rule.photo("serwis-szukanie")
        rule.onNodeWithContentDescription("Filtr kabinowy").performClick()
        type("Szukaj albo dopisz własną", "łożysko")
        rule.waitUntil(5_000) { rule.countText("Dopisz „łożysko”") == 1 }
        rule.onNodeWithText("Dopisz „łożysko”").performClick()
        rule.waitUntil(5_000) { rule.countText("Dopisane") == 1 }
        rule.onNodeWithText("✓ Łożysko").assertIsDisplayed()
        rule.onNodeWithText("Dalej, 3 pozycje").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Data").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(4004L to "Klocki", 4003L to "Filtr kabinowy", 4007L to "Łożysko"), model.currentForm!!.items.map { it.categoryId to it.text })
        rule.onNodeWithContentDescription("Kwota: Klocki").performTextInput("320")
        rule.waitForIdle()
        rule.onNodeWithText("Dodaj pozycję").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Tarcze").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Filtr kabinowy").performScrollTo().performClick()
        rule.onNodeWithText("Dalej, 3 pozycje").performClick()
        rule.waitUntil(5_000) { model.currentForm!!.items.map { it.text } == listOf("Klocki", "Łożysko", "Tarcze") }
        assertEquals("kwota została", "320", model.currentForm!!.items[0].amount)
        // Nieznane słowo jest na fakturze z warsztatu serwisem, a nie „Inne”
        rule.onNodeWithText("Dodaj pozycję").performScrollTo().performClick()
        type("Szukaj albo dopisz własną", "wahacz")
        rule.waitUntil(5_000) { rule.countText("Dopisz „wahacz”") == 1 }
        rule.onNodeWithText("Dopisz „wahacz”").performClick()
        rule.onNodeWithContentDescription("Wróć").performClick()
        rule.onNodeWithText("Odrzucić zaznaczenie?").assertIsDisplayed()
        rule.onNodeWithText("Wróć").performClick()
        rule.onNodeWithText("Dalej, 4 pozycje").performClick()
        rule.waitUntil(5_000) { model.currentForm!!.items.size == 4 }
        assertEquals(BuiltInCategories.SERVICE to "Wahacz", model.currentForm!!.items.last().run { categoryId to text })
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

    private fun speak() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.RECORD_AUDIO)
        rule.onNodeWithContentDescription("Powiedz").performClick()
        rule.waitUntil(5_000) { rule.countText("Słucham…") == 1 && speech.on }
    }

    @Test fun `wydatek powiedziany jednym zdaniem`() {
        val model = open(BuiltInCategories.PARKING)
        speak()
        speech.say("12 złotych gdzie parking przy dworcu przebieg 84105")
        rule.waitUntil(5_000) { rule.countText("Parking przy dworcu") == 1 }
        rule.photo("glos-wydatek")
        rule.onNodeWithText("Gotowe").performClick()
        rule.waitUntil(5_000) { model.state.value.canSave }
        assertEquals(listOf("12,00", "Parking przy dworcu", "84105"), model.currentForm!!.run { listOf(items.single().amount, place, odometer) })
        assertEquals("kategoria zostaje", BuiltInCategories.PARKING, model.currentForm!!.items.single().categoryId)
    }

    @Test fun `faktura podyktowana od razu, bez zaznaczania listy`() {
        val model = open(jobs = true)
        speak()
        speech.say("Olej 180, filtr oleju 35, klocki 320", "Olej 180, filtr oleju 35, kocki 320")
        speech.say("akumulator 480 wahacz 100 robocizna razem 1740 gdzie Auto Serwis")
        rule.waitUntil(5_000) { rule.countText("reszta z sumy, policzona") == 1 }
        rule.photo("glos-faktura")
        rule.onNodeWithText("Gotowe").performClick()
        rule.waitUntil(5_000) { model.state.value.canSave }
        val form = model.currentForm!!
        assertEquals(listOf("Olej" to "180,00", "Filtr oleju" to "35,00", "Klocki" to "320,00", "" to "480,00", "Wahacz" to "100,00", "Robocizna" to ""), form.items.map { it.text to it.amount })
        assertEquals(listOf(4002L, 4003L, 4004L, 4005L, 4000L, 4000L), form.items.map { it.categoryId })
        assertEquals("1 740,00" to 62500L, form.total to form.restGr)
        assertEquals("Auto Serwis", form.place)
        // Drugie mówienie poprawia to, co już jest, zamiast dopisywać
        speak()
        speech.say("klocki 330 wahacz 90")
        rule.waitUntil(5_000) { rule.countText("330,00 zł") == 1 }
        rule.onNodeWithText("Gotowe").performClick()
        rule.waitUntil(5_000) { model.currentForm!!.items.map { it.amount } == listOf("180,00", "35,00", "330,00", "480,00", "90,00", "") }
    }

    @Test fun `bez podyktowania wraca do listy prac, a przy jednej pozycji sama kwota wystarczy`() {
        val model = open(jobs = true)
        speak()
        rule.onNodeWithText("Anuluj").performClick()
        rule.waitUntil(5_000) { rule.countText("Co było zrobione?") == 1 }
        rule.onNodeWithContentDescription("Klocki").performScrollTo().performClick()
        speak()
        speech.say("tarcze 400")
        rule.onNodeWithText("Anuluj").performClick()
        rule.waitUntil(5_000) { rule.countText("Anuluj") == 0 }
        rule.onNodeWithText("Dalej, 1 pozycja").assertIsDisplayed()
        assertEquals("zaznaczone nie trafiło jeszcze do wydatku", true, model.currentForm!!.items.single().isBlank)
        speak()
        speech.say("320 złotych")
        rule.waitUntil(5_000) { rule.countText("320,00 zł") == 1 }
        rule.onNodeWithText("Gotowe").performClick()
        rule.waitUntil(5_000) { model.state.value.canSave }
        assertEquals(ItemForm("Klocki", "320,00", 4004), model.currentForm!!.items.single())
    }

    @Test fun `bilet parkingowy z aparatu wypełnia formularz jak na makiecie`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        val model = open(BuiltInCategories.PARKING)
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        rule.waitUntil(5_000) { rule.countText("Pokaż cały bilet albo paragon.") == 1 }
        camera.see(listOf("STREFA PŁATNEGO PARKOWANIA", "ul. Przykładowa 12", "Data 21.12.2026", "Początek 14:20", "WAŻNY DO", "16:20", "OPŁATA 12,00 zł").mapIndexed { i, text -> ScannedLine(text, 50, 60 * i, 40) })
        rule.waitUntil(5_000) { rule.countText("12,00 zł") == 1 }
        rule.onNodeWithText("Zatwierdź").performClick()
        rule.waitUntil(5_000) { model.state.value.canSave && rule.countText("Zapisz") == 1 }
        rule.onNodeWithText("21 grudnia 2026, 14:20").assertIsDisplayed()
        rule.onNodeWithText("ul. Przykładowa 12").assertIsDisplayed()
        rule.onNodeWithText("Postój 14:20–16:20").assertIsDisplayed()
        rule.photo("parking-z-biletu")
        assertEquals("nic się nie zapisuje samo", EntrySaveState.Editing, model.state.value.save)
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
    }

    @Test fun `przy innym wydatku aparat czyta tylko licznik`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        open(BuiltInCategories.CAR_WASH)
        rule.onNodeWithContentDescription("Odczytaj aparatem").performClick()
        rule.waitUntil(5_000) { rule.countText("Nakieruj ramkę na przebieg albo zrób zdjęcie.") == 1 }
        assertEquals(0, rule.countText("Bilet"))
    }
}
