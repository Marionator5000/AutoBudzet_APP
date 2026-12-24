package pl.autobudzet.app.ui

import android.content.ClipboardManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.autobudzet.app.MainActivity
import pl.autobudzet.app.update.CheckResult
import pl.autobudzet.app.update.Release

/** Po błędzie użytkownik widzi, co się stało, i może skopiować opis. */
class CrashFlowTest : FlowTest() {
    private fun crash(message: String = "Zepsuło się") = app.crashes.write(Thread.currentThread(), IllegalStateException(message))
    private fun copied() = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString()

    private fun texts(view: View): List<TextView> =
        if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else listOfNotNull(view as? TextView)

    @Test fun `pasek w historii prowadzi do opisu i potem znika`() {
        setUpCar()
        assertEquals(0, rule.countText("Aplikacja wyłączyła się przez błąd"))
        crash()
        runBlocking { app.crashes.refresh() }
        waitFor("Aplikacja wyłączyła się przez błąd")
        rule.photo("pasek-po-bledzie")
        tap("Pokaż opis")
        waitFor("Skopiuj")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Zepsuło się", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.photo("opis-bledow")
        tap("Skopiuj")
        waitFor("Skopiowano")
        assertTrue(copied(), "IllegalStateException: Zepsuło się" in copied() && "ekran HistoryRoute" in copied())
        rule.onNodeWithContentDescription("Wróć").performClick()
        waitForPlus()
        waitGone("Aplikacja wyłączyła się przez błąd")
    }

    @Test fun `opis można otworzyć w każdej chwili`() {
        setUpCar()
        tap("Więcej")
        waitFor("Opis błędów")
        rule.onNodeWithText("Opis błędów").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Telefon nie pamięta żadnego błędu aplikacji.", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `po dwóch błędach na starcie otwiera się ekran awaryjny, a potem znowu zwykły`() {
        waitFor("Zacznij od nowa")
        repeat(2) {
            crash()
            // Nazwa pliku to czas z dokładnością do milisekundy
            Thread.sleep(5)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val texts = texts(activity.findViewById(android.R.id.content))
                assertEquals(1, texts.count { it.text == "AutoBudżet wyłączył się dwa razy z rzędu" })
                texts.single { it.text == "Skopiuj opis błędu" }.performClick()
                assertTrue(copied(), "Zepsuło się" in copied())
                texts.single { it.text == "Pobierz najnowszą wersję" }.performClick()
                assertEquals("https://github.com/Marionator5000/AutoBudzet_APP/releases/latest", shadowOf(activity).nextStartedActivity.dataString)
                texts.single { it.text == "Otwórz aplikację mimo to" }.performClick()
                assertEquals(MainActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> assertNull(texts(activity.findViewById(android.R.id.content)).find { "dwa razy z rzędu" in it.text }) }
        }
    }

    @Test fun `gdy usługi Google zawodzą, aktualizacja proponuje instalację bez kopii`() {
        app.token = { throw SecurityException("GoogleCertificatesRslt: not allowed") }
        app.release = CheckResult.Newer(Release(99, "- „Nowość” → „Druga”", "https://x/plik.apk", "abc"))
        setUpCar()
        addRefuel("80100", "200,00")
        tap("Więcej")
        waitFor("Aktualizacja")
        rule.onNodeWithText("Aktualizacja").performScrollTo().performClick()
        tap("Historia")
        waitFor("Jest nowa wersja 0.099")
        tap("Zaktualizuj")
        waitFor("Nie udało się zrobić kopii")
        rule.photo("aktualizacja-bez-kopii")
        tap("Zaktualizuj bez kopii")
        waitFor("Aktualizacja się nie udała")
    }
}
