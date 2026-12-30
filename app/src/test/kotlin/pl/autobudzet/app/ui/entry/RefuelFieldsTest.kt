package pl.autobudzet.app.ui.entry

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kotlinx.coroutines.flow.first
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
import pl.autobudzet.core.Dates

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class RefuelFieldsTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val speech = FakeSpeech()
    private var left = 0

    private fun open(fontScale: Float = 1f, id: Long? = null): RefuelViewModel {
        val model = RefuelViewModel(SavedStateHandle(), repo, id) { today.atTime(NOW) }
        model.state.await { it.ready }
        rule.show(fontScale) { EntryScreen(EntryKind.REFUEL, model, FakeCamera(), speech, onLeave = { left++ }, onDelete = if (id == null) null else ({}), today) }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Data").fetchSemanticsNodes().isNotEmpty() }
        return model
    }

    private fun type(label: String, text: String) = rule.onNodeWithContentDescription(label).performTextInput(text)
    private fun tank(ml: Long?) = runBlocking { repo.saveCar(repo.car.first()!!.copy(tankMl = ml)) }

    @Test fun `wypełnienie formularza jak na makiecie i zapis`() {
        tank(60_000)
        val model = open()
        rule.onNodeWithText("Zapisz").assertIsNotEnabled()
        rule.onNodeWithText("Wpisz dwie wartości: cenę, kwotę albo litry").assertIsDisplayed()
        rule.photo("tankowanie-puste-pole")
        type("Kwota, zł", "268,13")
        type("Cena za litr, zł", "6,08")
        rule.waitUntil(5_000) { rule.countText("Litry (policzone)") == 1 }
        type("Przebieg, km", "84320")
        rule.waitUntil(5_000) { model.state.value.canSave }
        rule.onNodeWithText("44,10").assertIsDisplayed()
        rule.onNodeWithText("74%").assertIsDisplayed()
        rule.onNodeWithText("44,10 l z 60 l baku").assertIsDisplayed()
        type("Stacja", "Przy obwodnicy")
        rule.waitUntil(5_000) { model.currentForm!!.station == "Przy obwodnicy" }
        rule.onNodeWithContentDescription("Data").assert(hasStateDescription("23 grudnia 2026, 14:18"))
        rule.photo("tankowanie")
        rule.onNodeWithText("Zapisz").assertIsEnabled().performClick()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(8, entries().size)
        rule.waitUntil(5_000) { left == 1 }
    }

    @Test fun `pisanie zaczyna się od kwoty, a „Dalej” omija policzone litry`() {
        val model = open()
        rule.onNodeWithContentDescription("Kwota, zł").assertIsFocused()
        rule.onNodeWithText("6,14").assertIsDisplayed()
        type("Kwota, zł", "268,13")
        rule.onNodeWithContentDescription("Kwota, zł").performImeAction()
        rule.onNodeWithContentDescription("Cena za litr, zł").assertIsFocused()
        type("Cena za litr, zł", "6,08")
        rule.waitUntil(5_000) { rule.countText("Litry (policzone)") == 1 }
        assertEquals("podpowiedź znika", 0, rule.countText("6,14"))
        rule.onNodeWithContentDescription("Cena za litr, zł").performImeAction()
        rule.onNodeWithContentDescription("Przebieg, km").assertIsFocused()
        rule.onNodeWithContentDescription("Przebieg, km").performImeAction()
        rule.onNodeWithContentDescription("Stacja").assertIsFocused()
        assertEquals("268,13" to "6,08", model.currentForm!!.run { amount to price })
    }

    @Test fun `kwota też może być policzona`() {
        open()
        type("Cena za litr, zł", "6,00")
        type("Litry", "40")
        rule.waitUntil(5_000) { rule.countText("Kwota policzona z ceny i litrów") == 1 }
        rule.onNodeWithText("240,00").assertIsDisplayed()
        rule.photo("tankowanie-kwota-policzona")
    }

    @Test fun `podpowiedź stacji wypełnia pole`() {
        val model = open()
        rule.waitUntil(5_000) { model.state.value.stations.isNotEmpty() }
        rule.onNodeWithText("Przy obwodnicy").performScrollTo().performClick()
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

    @Test fun `strzałki zmieniają dzień, ale nie na jutro`() {
        val model = open()
        rule.onNodeWithContentDescription("Dzień później").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Dzień wcześniej").performClick()
        rule.waitUntil(5_000) { rule.countText("22 grudnia 2026") == 1 }
        assertEquals("podpowiedziana godzina była z dzisiaj", "2026-12-22" to "", model.currentForm!!.run { date to time })
        rule.onNodeWithContentDescription("Dzień później").performClick()
        rule.waitUntil(5_000) { rule.countText("23 grudnia 2026, 14:18") == 1 }
        rule.onNodeWithContentDescription("Dzień później").assertIsNotEnabled()
    }

    @Test fun `z kalendarza można przejść do godziny i ją usunąć`() {
        val model = open()
        rule.onNodeWithContentDescription("Data").performClick()
        rule.onNodeWithText("Godzina 14:18").performClick()
        rule.onNodeWithText("Godzina wpisu").assertIsDisplayed()
        rule.onNodeWithText("Wybierz").performClick()
        assertEquals("14:18", model.currentForm!!.time)
        rule.onNodeWithContentDescription("Dzień wcześniej").performClick()
        rule.waitUntil(5_000) { rule.countText("22 grudnia 2026, 14:18") == 1 }
        rule.onNodeWithContentDescription("Dzień później").performClick()
        rule.waitUntil(5_000) { rule.countText("23 grudnia 2026, 14:18") == 1 }
        rule.onNodeWithContentDescription("Data").performClick()
        rule.onNodeWithText("Godzina 14:18").performClick()
        rule.onNodeWithText("Usuń godzinę").assertIsDisplayed()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/zrzuty/zegar.png")
        rule.onNodeWithText("Usuń godzinę").performClick()
        assertEquals("2026-12-23" to "", model.currentForm!!.run { date to time })
        rule.waitUntil(5_000) { rule.countText("23 grudnia 2026") == 1 }
        rule.onNodeWithContentDescription("Data").performClick()
        val buttons = listOf("Dodaj godzinę", "Anuluj", "Wybierz").map { rule.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        assertEquals("przyciski nie zachodzą na siebie", false, buttons.zipWithNext().any { (a, b) -> a.overlaps(b) })
    }

    @Test fun `powrót bez zmian nie pyta`() {
        open()
        rule.onNodeWithContentDescription("Wróć").performClick()
        assertEquals(1, left)
    }

    @Test fun `poprawiany wpis jest bez aparatu i bez kursora`() {
        val model = open(id = 5)
        rule.onNodeWithContentDescription("Odczytaj aparatem").assertDoesNotExist()
        rule.onNodeWithContentDescription("Powiedz").assertDoesNotExist()
        rule.onNodeWithContentDescription("Kwota, zł").assertIsNotFocused()
        rule.onNodeWithContentDescription("Usuń").assertIsDisplayed()
        rule.onNodeWithText("Do pełna").performScrollTo().performClick()
        rule.waitUntil(5_000) { !model.currentForm!!.full }
        rule.photo("tankowanie-poprawiane")
    }

    @Test fun `ostrzeżenie o przebiegu z dużą czcionką`() {
        open(fontScale = 1.3f)
        type("Kwota, zł", "123456,78")
        type("Przebieg, km", "83000")
        rule.waitUntil(5_000) { rule.countText("O 790 km mniej niż ostatnio (83 790 km). Możesz zapisać mimo to.") == 1 }
        rule.photo("tankowanie-ostrzezenie")
    }

    @Test fun `przy ogromnej czcionce liczby się zmniejszają, a pola dalej się wypełniają`() {
        val model = open(fontScale = 2f)
        type("Kwota, zł", "123456,78")
        type("Cena za litr, zł", "6,089")
        type("Przebieg, km", "184320")
        // Bez tego ostatnio wpisany tekst nie dociera do formularza przed sprawdzeniem
        rule.waitForIdle()
        rule.waitUntil(5_000) { model.state.value.canSave }
        rule.photo("tankowanie-ogromna-czcionka")
        assertEquals("184320" to "123456,78", model.currentForm!!.run { odometer to amount })
    }

    private fun allowMicrophone() = shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.RECORD_AUDIO)

    private fun speak(): RefuelViewModel {
        allowMicrophone()
        return open().also {
            rule.onNodeWithContentDescription("Powiedz").performClick()
            rule.waitUntil(5_000) { rule.countText("Słucham…") == 1 && speech.on }
        }
    }

    @Test fun `mówienie jak na makiecie - liczby w dowolnej kolejności, poprawka i zapis`() {
        val model = speak()
        rule.onNodeWithText("Gotowe").assertIsNotEnabled()
        speech.level(0.9f)
        speech.say("84320 kilometrów przebiegu, 6,08 za litr")
        speech.part("44,10 litra")
        rule.waitUntil(5_000) { rule.countText("44,10 l") == 1 }
        listOf("84 320 km", "6,08 zł", "„84320 kilometrów przebiegu, 6,08 za litr 44,10 litra”").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("glos")
        assertEquals("formularz jeszcze o niczym nie wie", "", model.currentForm!!.odometer)
        speech.say("44,10 litra kwota 286,13")
        speech.say("kwota 268,13 stacja Przy obwodnicy")
        rule.waitUntil(5_000) { rule.countText("268,13 zł") == 1 && rule.countText("Przy obwodnicy") == 1 }
        rule.onNodeWithText("Gotowe").performClick()
        rule.waitUntil(5_000) { model.state.value.canSave }
        assertEquals(listOf("84320", "6,08", "268,13", "44,10", "Przy obwodnicy"), model.currentForm!!.run { listOf(odometer, price, amount, volume, station) })
        assertEquals(null, model.state.value.voiceDoubt)
        rule.waitUntil(5_000) { !speech.on }
        rule.onNodeWithText("Zapisz").performClick()
        model.state.await { it.save == EntrySaveState.Saved }
    }

    @Test fun `zwykłe zdanie wypełnia też dzień i „do pełna”`() {
        val model = speak()
        rule.photo("glos-start")
        speech.say("wczoraj zatankowałem nie do pełna 19 litrów po 6,08 a przebieg miałem 84320")
        rule.waitUntil(5_000) { rule.countText("19,00 l") == 1 }
        val yesterday = LocalDate.parse(model.currentForm!!.date).minusDays(1)
        listOf("84 320 km", "6,08 zł", Dates.long(yesterday), "nie").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.photo("glos-zdanie")
        rule.onNodeWithText("Gotowe").performClick()
        rule.waitUntil(5_000) { model.state.value.canSave }
        assertEquals(listOf<Any>("84320", "6,08", "19,00", false, yesterday.toString(), ""), model.currentForm!!.run { listOf(odometer, price, volume, full, date, time) })
    }

    @Test fun `gdy powiedziane liczby się nie zgadzają, formularz ostrzega, dopóki ktoś ich nie poprawi`() {
        val model = speak()
        // Przykład właściciela: 46 litrów po 4,56 to 209,76 zł
        speech.say("2345 km przebiegu, 4,56 za litr, 46 litrów, 245 zł")
        rule.waitUntil(5_000) { rule.countText("245,00 zł") == 1 }
        rule.onNodeWithText("Gotowe").performClick()
        val doubt = "Cena razy litry daje 209,76 zł, a kwota to 245,00 zł. Sprawdź, czy liczby są dobrze usłyszane."
        rule.waitUntil(5_000) { rule.countText(doubt) == 1 }
        rule.photo("glos-niezgodne")
        rule.onNodeWithContentDescription("Kwota, zł").performTextReplacement("209,76")
        rule.waitUntil(5_000) { rule.countText(doubt) == 0 }
        assertEquals("209,76", model.currentForm!!.amount)
    }

    @Test fun `cisza zatrzymuje słuchanie, a „Anuluj” zostawia formularz bez zmian`() {
        val model = speak()
        speech.say("40 litrów")
        speech.silence()
        rule.waitUntil(5_000) { rule.countText("Dotknij mikrofonu, żeby mówić dalej.") == 1 }
        rule.photo("glos-pauza")
        rule.onNodeWithContentDescription("Mów dalej").performClick()
        assertEquals(true, speech.on)
        speech.problem("Nie ma połączenia, a rozpoznawanie mowy potrzebuje internetu.")
        rule.waitUntil(5_000) { rule.countText("Nie ma połączenia, a rozpoznawanie mowy potrzebuje internetu.") == 1 }
        rule.onNodeWithText("Anuluj").performClick()
        rule.waitUntil(5_000) { rule.countText("Anuluj") == 0 }
        assertEquals("", model.currentForm!!.volume)
        assertEquals(false, model.state.value.changed)
    }

    @Test fun `bez zgody i bez usługi mówi, co zrobić`() {
        open()
        rule.onNodeWithContentDescription("Powiedz").performClick()
        rule.waitUntil(5_000) { rule.countText("Pozwól na mikrofon") == 1 }
        rule.photo("glos-bez-zgody")
        rule.onNodeWithText("Gotowe").assertIsNotEnabled()
        assertEquals(0, speech.opened)
        rule.onNodeWithText("Anuluj").performClick()
        allowMicrophone()
        speech.available = false
        rule.onNodeWithContentDescription("Powiedz").performClick()
        rule.waitUntil(5_000) { rule.countText("W tym telefonie nie ma rozpoznawania mowy. Zainstaluj albo włącz aplikację Google.") == 1 }
    }
}
