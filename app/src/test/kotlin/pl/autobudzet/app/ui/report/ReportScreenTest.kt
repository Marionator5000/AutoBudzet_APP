package pl.autobudzet.app.ui.report

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.report.ReportFiles
import pl.autobudzet.app.report.reportDay
import pl.autobudzet.app.report.sendReport
import pl.autobudzet.app.report.soldCar
import pl.autobudzet.app.report.viewReport
import pl.autobudzet.app.report.yearsOfEntries
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.CarLine
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.show
import pl.autobudzet.core.SaleReport

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class ReportScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val made = mutableListOf<SaleReport>()
    private val file = Uri.parse("content://pl.autobudzet5000.app.pliki/raport/1/raport.pdf")
    private var left = 0

    private fun model(saved: SavedStateHandle = SavedStateHandle(), write: suspend (SaleReport) -> Uri? = { made += it; file }) = ReportViewModel(saved, repo, write) { reportDay }

    private fun fill() = runBlocking {
        entries().forEach { repo.delete(it.id) }
        repo.saveCar(soldCar)
        yearsOfEntries().forEach { repo.save(it) }
    }

    private fun open(model: ReportViewModel, fontScale: Float = 1f) {
        rule.show(fontScale) { ReportScreen(CarLine(1, "Moje auto", 84320, ""), model) { left++ } }
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("W raporcie")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun switch(label: String) = rule.onNodeWithText(label, substring = false).performScrollTo()

    @Test fun `wybór jak na makiecie, a prywatne rzeczy są wyłączone`() {
        fill()
        open(model())
        rule.photo("raport-wybor")
        rule.onNodeWithText("15 wpisów z datą i przebiegiem").assertIsDisplayed()
        rule.onNodeWithText("Z ostatniego roku: 24 tankowania").assertIsDisplayed()
        for (on in listOf("Serwis, opony i przeglądy", "Koszty jazdy", "Spalanie", "Kwoty przy naprawach")) switch(on).assertIsOn()
        for (off in listOf("Rejestracja i VIN", "Warsztaty i miejsca", "Notatki przy wpisach")) switch(off).assertIsOff().assertIsEnabled()
        rule.onNodeWithText("Cena zakupu, kredyt i raty nigdy nie trafiają do raportu.").performScrollTo().assertIsDisplayed()
    }

    @Test fun `do pliku trafia tylko to, co włączono, a telefon dostaje go z prawem do odczytu`() {
        fill()
        open(model())
        switch("Warsztaty i miejsca").performClick()
        switch("Koszty jazdy").performClick()
        rule.onNodeWithText("Wyślij PDF").performClick()
        rule.waitUntil(5_000) { shadowOf(app).peekNextStartedActivity() != null }
        assertEquals(1, made.size)
        assertEquals(null, made[0].costs)
        assertTrue(made[0].works.any { it.place == "Warsztat przy obwodnicy" })
        assertTrue("numery auta są wyłączone", made[0].ids.isEmpty())
        assertFalse("notatki są wyłączone", made[0].works.any { it.notes != null })
        val chooser = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Wyślij PDF")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Zobacz").performClick()
        rule.waitUntil(5_000) { shadowOf(app).peekNextStartedActivity() != null }
        assertEquals(2, made.size)
        val view = shadowOf(app).nextStartedActivity
        assertEquals(Triple(Intent.ACTION_VIEW, file, "application/pdf"), Triple(view.action, view.data, view.type))
    }

    @Test fun `zgoda dotyczy jednego pliku i tylko odczytu`() {
        for (intent in listOf(viewReport(file), sendReport(file).getParcelableExtra(Intent.EXTRA_INTENT)!!)) {
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, intent.flags and (Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
        }
        // Poza folderem raportów niczego nie da się podać dalej: ani bazy, ani ustawień
        val authority = "${app.packageName}.pliki"
        for (secret in listOf(app.getDatabasePath("autobudzet.db"), File(app.filesDir, "kopia.json"), File(app.cacheDir, "inny.pdf"))) {
            assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(app, authority, secret) }
        }
        assertEquals("content://$authority/raport/1/a.pdf", FileProvider.getUriForFile(app, authority, File(app.cacheDir, "raport/1/a.pdf")).toString())
    }

    @Test fun `gdy brakuje danych, przełącznik jest wyłączony i mówi dlaczego`() {
        runBlocking { entries().forEach { repo.delete(it.id) } }
        open(model())
        for (label in listOf("Serwis, opony i przeglądy", "Koszty jazdy", "Spalanie", "Kwoty przy naprawach", "Rejestracja i VIN", "Warsztaty i miejsca", "Notatki przy wpisach")) switch(label).assertIsNotEnabled().assertIsOff()
        rule.onNodeWithText("Najpierw wpisz je w „Danych auta”").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Wyślij PDF").assertIsEnabled().assertHasClickAction()
    }

    @Test fun `bez prac znikają też kwoty, miejsca i notatki przy nich`() {
        fill()
        open(model())
        switch("Serwis, opony i przeglądy").performClick()
        for (label in listOf("Kwoty przy naprawach", "Warsztaty i miejsca", "Notatki przy wpisach")) switch(label).assertIsNotEnabled().assertIsOff()
        switch("Serwis, opony i przeglądy").performClick()
        switch("Kwoty przy naprawach").assertIsOn()
    }

    @Test fun `w czasie tworzenia pliku przyciski czekają, a błąd jest wyjaśniony`() {
        fill()
        val waiting = CompletableDeferred<Uri?>()
        open(model { waiting.await() })
        rule.onNodeWithText("Wyślij PDF").performClick()
        rule.onNodeWithText("Tworzę plik…").assertIsNotEnabled()
        rule.onNodeWithText("Zobacz").assertIsNotEnabled()
        waiting.complete(null)
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Nie udało się zapisać raportu.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Wyślij PDF").assertIsEnabled()
        rule.photo("raport-blad")
    }

    @Test fun `wybór przetrwa zamknięcie aplikacji`() {
        val saved = SavedStateHandle()
        model(saved).choose { copy(fuel = false, ids = true) }
        val again = model(SavedStateHandle(saved.keys().associateWith { saved[it] })).choice.value
        assertEquals(false to true, again.fuel to again.ids)
        assertTrue(again.works && !again.notes)
    }

    @Test fun `duża czcionka`() {
        fill()
        open(model(), fontScale = 1.8f)
        rule.photo("raport-wybor-duza-czcionka")
        switch("Notatki przy wpisach").assertIsDisplayed()
        rule.onNodeWithText("Wyślij PDF").assertIsDisplayed()
    }

    @Test fun `prawdziwy zapis nie zostawia starych raportów`() {
        val folder = File(app.cacheDir, "raport")
        val old = File(folder, "1/stary.pdf").apply { parentFile!!.mkdirs(); writeText("x"); parentFile!!.setLastModified(System.currentTimeMillis() - 2 * 86_400_000L) }
        runBlocking { runCatching { ReportFiles(app).write(pl.autobudzet.app.report.sampleReport()) } }
        assertFalse("raport sprzed dwóch dni znika", old.exists())
    }
}
