package pl.autobudzet.app.ui

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder

/** Kilka aut: dodawanie, przełączanie, powiadomienia i kopie. */
class CarsFlowTest : FlowTest() {
    /** Wiersz auta na liście pod paskiem. */
    private val details = "Benzyna"

    private fun addSecondCar() {
        tap("Więcej")
        waitFor("Dodaj auto")
        tap("Dodaj auto")
        waitFor("Nowe auto")
        newCar("Drugie auto", "150000")
        waitFor("150 000 km")
    }

    @Test fun `dodanie drugiego auta i przełączanie między nimi`() {
        setUpCar()
        addRefuel("80100", "240")
        waitFor("240,00")
        addSecondCar()
        assertEquals("nowe auto ma pustą historię", 0, rule.countText("240,00"))
        addRefuel("150200", "300")
        waitFor("300,00")
        tap("Drugie auto")
        waitFor("80 100 km")
        rule.photo("auta-lista")
        rule.onNodeWithText("Moje auto").performClick()
        waitFor("240,00")
        waitGone("300,00")
        tap("Statystyki")
        waitFor("240,00 zł")
        tap("Więcej")
        waitFor("Dane auta")
        tap("Dane auta")
        waitFor("80000")
        assertEquals("każdy wpis jest przy swoim aucie", listOf(1, 1), runBlocking { listOf(1L, 2L).map { app.repository.entriesOf(it).size } })
    }

    @Test fun `kreator pamięta kroki, a „wstecz” cofa po jednym`() {
        setUpCar()
        tap("Więcej")
        waitFor("Dodaj auto")
        tap("Dodaj auto")
        waitFor("Wpisz nazwę auta")
        type("Nazwa", "moje auto")
        waitFor("Masz już auto o tej nazwie")
        rule.onNodeWithContentDescription("Nazwa").performTextClearance()
        type("Nazwa", "Drugie auto")
        waitGone("Masz już auto o tej nazwie")
        waitGone("Wpisz nazwę auta")
        rule.photo("auto-krok-1")
        tap("Dalej")
        type("Na początku, przy zakupie, km", "62100")
        type("Teraz, km", "100")
        waitFor("Teraz nie może być mniej niż na początku")
        type("Teraz, km", "000")
        waitGone("Teraz nie może być mniej niż na początku")
        rule.photo("auto-krok-2")
        tap("Dalej")
        waitFor("Wpisz cenę auta")
        assertEquals("aktualizacja nie może przerwać", true, app.formOpen.value)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Teraz, km")
        rule.onNodeWithContentDescription("Teraz, km").assertTextContains("100000")
        rule.onNodeWithContentDescription("Wróć").performClick()
        rule.waitUntil(5_000) { rule.countText("Drugie auto") == 1 }
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Odrzucić zmiany?")
        tap("Odrzuć")
        waitForPlus()
        assertEquals(1, runBlocking { app.repository.cars.first().size })
    }

    @Test fun `ponowne dotknięcie paska zamyka listę`() {
        setUpCar()
        tap("Moje auto")
        waitFor(details)
        rule.onNodeWithContentDescription("Dodaj wpis").assertExists()
        rule.onAllNodesWithText("Moje auto").onFirst().performClick()
        waitGone(details)
    }

    @Test fun `lista zamyka się po dotknięciu plusa i po przejściu na inną zakładkę`() {
        setUpCar()
        tap("Moje auto")
        waitFor(details)
        rule.onNodeWithContentDescription("Dodaj wpis").performClick()
        waitGone(details)
        waitFor("Pozostałe")
        rule.onNodeWithContentDescription("Zamknij").performClick()
        waitGone("Pozostałe")
        tap("Moje auto")
        waitFor(details)
        tap("Statystyki")
        waitGone(details)
        tap("Historia")
        waitFor("0,00 zł")
        assertEquals(0, rule.countText(details))
    }

    @Test fun `po zmianie auta nie da się już cofnąć usunięcia w poprzednim`() {
        setUpCar()
        addSecondCar()
        addRefuel("150200", "300")
        waitFor("300,00")
        tap("300,00")
        waitFor("150200")
        tap("Usuń")
        waitFor("Usunąć ten wpis?")
        rule.onAllNodesWithText("Usuń")[1].performClick()
        waitFor("Cofnij")
        tap("Drugie auto")
        waitFor("80 000 km")
        tap("Moje auto")
        waitGone("Cofnij")
        assertEquals(0, runBlocking { app.repository.allEntries.first().size })
    }

    @Test fun `powiadomienie o drugim aucie przełącza na nie`() {
        setUpCar()
        addSecondCar()
        val (reminder, entry) = runBlocking {
            app.repository.save(Reminder(0, 2, "Przegląd auta", LocalDate.of(2027, 1, 5), null, 12, null))
            val entry = app.repository.save(expense(0, LocalDate.of(2026, 1, 10), 124500, BuiltInCategories.INSTALLMENT, "13 z 60").copy(carId = 2))
            app.repository.select(1)
            Notifications.REMINDERS + 2 to entry
        }
        waitFor("80 000 km")
        app.openFromNotification.value = "terminy"
        waitFor("Dodaj termin")
        assertEquals("powiadomienie z wersji 0.015 zostaje przy wybranym aucie", 1L, app.settings.selectedCar)
        app.openFromNotification.value = reminder
        waitFor("Przegląd auta")
        waitFor("150 000 km")
        app.repository.select(1)
        waitFor("80 000 km")
        app.openFromNotification.value = Notifications.ENTRY + entry
        waitFor("Rata 13 z 60")
        assertEquals(2L, app.settings.selectedCar)
    }

    private fun openRestore() {
        tap("Więcej")
        waitFor("Odtwórz")
        rule.onNodeWithText("Odtwórz").performScrollTo().performClick()
    }

    @Test fun `kopie każdego auta osobno i wszystkie naraz`() {
        setUpCar()
        addRefuel("80100", "240")
        addSecondCar()
        addRefuel("150200", "300")
        tap("Więcej")
        waitFor("Zrób teraz")
        rule.photo("wiecej-dwa-auta")
        tap("Zrób teraz")
        waitFor("Kopia gotowa.")
        app.drive.addFile(
            "autobudzet-stara.json", "DZIENNA", Instant.now().minusSeconds(90_000), BackupFormat.write(Car(1, "Dawne", FuelType.BENZYNA, 0), categories, sampleEntries, 4, Instant.now()), 8,
        )
        runBlocking { app.repository.allEntries.first().forEach { app.repository.delete(it.id) } }

        openRestore()
        waitFor("Odtwórz wszystkie auta")
        rule.photo("odtwarzanie-auta")
        tap("Moje auto")
        waitFor("Wybierz kopię. Najnowsza jest na górze.")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Starsze kopie")
        tap("Moje auto")
        waitFor("Wybierz kopię. Najnowsza jest na górze.")
        rule.onNodeWithText("dziś, ", substring = true).performClick()
        waitFor("240,00")
        assertEquals("drugie auto nie wróciło samo", listOf(1, 0), runBlocking { listOf(1L, 2L).map { app.repository.entriesOf(it).size } })

        openRestore()
        waitFor("Odtwórz wszystkie auta")
        tap("Odtwórz wszystkie auta")
        waitFor("Zastąpić wpisy auta Moje auto?")
        tap("Zastąp")
        waitForPlus()
        assertEquals("stara kopia to osobne auto", listOf(1, 1, 8), runBlocking { app.repository.cars.first().map { app.repository.entriesOf(it.id).size } })
    }

    @Test fun `nowy telefon - auto sprzed kilku aut wraca raz, z najnowszej kopii`() {
        app.backups
        val car = Car(1, "Moje auto", FuelType.BENZYNA, 80000)
        val now = Instant.now()
        fun copy(car: Car, entries: List<Entry>) = BackupFormat.write(car, categories, entries, 16, now)
        app.drive.addFile("autobudzet-1.json", "DZIENNA", now.minusSeconds(200_000), copy(car, sampleEntries.take(3)), 3)
        app.drive.addFile("autobudzet-2.json", "DZIENNA", now.minusSeconds(100_000), copy(car, sampleEntries), 8, car.uid, car.name)
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
        waitFor("Starsze kopie")
        tap("Odtwórz najnowszą kopię")
        waitFor("268,13")
        assertEquals(listOf("Moje auto" to 8), runBlocking { app.repository.cars.first().map { it.name to app.repository.entriesOf(it.id).size } })

        app.drive.addFile("autobudzet-3.json", "DZIENNA", now, copy(Car(2, "Drugie auto", FuelType.DIESEL, 0, uid = "b"), sampleEntries.map { (it as? Refuel)?.copy(carId = 2) ?: (it as Expense).copy(carId = 2) }.take(2)), 2, "b", "Drugie auto")
        openRestore()
        waitFor("Odtwórz wszystkie auta")
        tap("Odtwórz wszystkie auta")
        waitFor("Zastąpić wpisy auta Moje auto?")
        tap("Zastąp")
        waitForPlus()
        assertEquals(listOf("Moje auto" to 8, "Drugie auto" to 2), runBlocking { app.repository.cars.first().map { it.name to app.repository.entriesOf(it.id).size } })
    }

    private fun openCarData(km: String) {
        tap("Więcej")
        waitFor("Dane auta")
        tap("Dane auta")
        waitFor(km)
    }

    private fun press(text: String) {
        waitFor(text)
        rule.onNodeWithText(text).performScrollTo().performClick()
    }

    @Test fun `sprzedane auto przechodzi do dawnych, zachowuje historię i może wrócić`() {
        setUpCar()
        addSecondCar()
        addRefuel("150200", "300")
        waitFor("300,00")
        openCarData("150000")
        press("Nie mam już tego auta")
        waitFor("Wpisz cenę sprzedaży")
        assertEquals("bez rat nie pyta o kredyt", 0, rule.countText("Co z kredytem?"))
        type("Cena sprzedaży, zł", "20000")
        waitGone("Wpisz cenę sprzedaży")
        tap("Zapisz")
        waitFor("Podsumowanie auta")
        waitFor("Podaj, za ile kupiono auto, a policzę też utratę wartości i cały koszt.")
        tap("Uzupełnij zakup")
        waitFor("Cena auta, zł")
        assertEquals("zakup dotyczy sprzedanego auta", "Drugie auto", runBlocking { app.repository.car.first() }!!.name)
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Podsumowanie auta")
        rule.waitUntil(5_000) { runBlocking { app.repository.car.first() }!!.name == "Moje auto" }
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("Mam je znowu")
        waitFor("20000,00 zł")
        waitFor("Cena sprzedaży zniknie, a auto wróci na górę listy.")
        rule.onNodeWithText("Usuń auto").performScrollTo()
        rule.photo("auto-dawne")
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitFor("80 000 km")
        rule.onNodeWithText("Moje auto").performClick()
        waitFor("Dawne auta")
        waitFor("Sprzedane za 20 000 zł")
        rule.photo("auta-lista-dawne")
        rule.onNodeWithText("Drugie auto").performClick()
        waitFor("dawne auto")
        tap("Historia")
        waitFor("300,00")
        tap("Terminy")
        waitFor("To dawne auto, od ${Dates.full(LocalDate.now())}. O jego terminach już nie przypominam.")
        openCarData("150000")
        press("Mam je znowu")
        waitFor("Nie mam już tego auta")
        assertEquals(null, runBlocking { app.repository.cars.first()[1].former })
    }

    @Test fun `usunięcie auta pyta, zostawia drugie, a po ostatnim aplikacja zaczyna od początku i można je odzyskać`() {
        setUpCar()
        addRefuel("80100", "240")
        addSecondCar()
        openCarData("150000")
        press("Usuń auto")
        waitFor("Usunąć auto Drugie auto?")
        waitFor("To auto nie ma jeszcze żadnych wpisów. Obecny stan odłożę w telefonie, a kopie na Dysku zostaną, więc auto wróci przez „Więcej” → „Odtwórz”.")
        tap("Wróć")
        waitGone("Usunąć auto Drugie auto?")
        assertEquals(2, runBlocking { app.repository.cars.first().size })
        press("Usuń auto")
        waitFor("Usunąć auto Drugie auto?")
        rule.onAllNodesWithText("Usuń auto").onLast().performClick()
        waitFor("240,00")
        waitFor("Moje auto")
        assertEquals(1, runBlocking { app.repository.cars.first().size })

        openCarData("80000")
        press("Usuń auto")
        waitFor("Z telefonu zniknie cała jego historia: 1 wpis. Obecny stan odłożę w telefonie, a kopie na Dysku zostaną, więc auto wróci przez „Więcej” → „Odtwórz”.")
        rule.photo("auto-usun")
        rule.onAllNodesWithText("Usuń auto").onLast().performClick()
        waitFor("Zacznij od nowa")
        app.openFromNotification.value = Notifications.ENTRY + 1
        rule.waitForIdle()
        assertEquals("powiadomienie po usuniętym aucie niczego nie otwiera", 1, rule.countText("Zacznij od nowa"))
        tap("Odtwórz z kopii")
        val copy = "1 wpis, Moje auto. Stan z telefonu, sprzed odtworzenia lub importu"
        waitFor(copy)
        tap(copy)
        waitFor("240,00")
        assertEquals(listOf("Moje auto"), runBlocking { app.repository.cars.first().map { it.name } })
    }
}
