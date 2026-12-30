package pl.autobudzet.app.ui.scan

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Point
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.countText
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.theme.AppTheme
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.ParkingTicket
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.ReceiptReader
import pl.autobudzet.core.ScannedLine
import pl.autobudzet.core.TicketReader

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = A41)
class ScanScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val camera = FakeCamera()
    private var km: Int? = null
    private var read: Receipt? = null
    private var ended = 0
    private var left = 0

    private fun open(receipts: Boolean = true, allowed: Boolean = true) {
        if (allowed) shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        val scan = Scan(83790, if (receipts) ReceiptReader(today, listOf("Przy obwodnicy")) else null, onKm = { km = it }, onReceipt = { read = it }, onEnd = { ended++ })
        rule.setContent { AppTheme { ScanScreen(scan, camera, 83790) { left++ } } }
        rule.waitForIdle()
    }

    /** Wiersz na wskazanej wysokości podglądu, od 0 do 1. */
    private fun at(height: Float, text: String): ScannedLine {
        val view = rule.onNodeWithContentDescription("Podgląd").fetchSemanticsNode().size
        return ScannedLine(text, view.width / 3, (view.height * height).toInt() - 20, 40)
    }

    private val receipt = listOf("STACJA PRZY OBWODNICY", "2026-12-21 17:42", "BENZYNA 95", "44,10 l x6,08 268,13A", "SUMA PLN 268,13").mapIndexed { i, text -> ScannedLine(text, 50, 60 * i, 40) }

    @Test fun `licznik, zatwierdzenie, od razu paragon, zatwierdzenie i wynik`() {
        open()
        rule.onNodeWithText("Krok 1 z 2. Nakieruj ramkę na przebieg.").assertIsDisplayed()
        rule.onNodeWithText("Zatwierdź").assertIsNotEnabled()
        assertEquals("cyfry przebiegu są małe", 2f, camera.zoom)
        rule.photo("skan-start")
        camera.see(listOf(at(0.1f, "14:18"), at(0.2f, "zasięg 540 km"), at(0.5f, "84320 km")))
        rule.onNodeWithText("84 320 km").assertIsDisplayed()
        rule.onNodeWithText("530 km od ostatniego wpisu").assertIsDisplayed()
        rule.photo("skan-licznik")
        rule.onNodeWithText("Zatwierdź").performClick()

        assertEquals("zatwierdzony przebieg jest w formularzu od razu, także gdy dalej się wycofa", 84320, km)
        rule.onNodeWithText("Krok 2 z 2. Pokaż cały paragon.").assertIsDisplayed()
        rule.onNodeWithText("Zatwierdź").assertIsNotEnabled()
        camera.see(receipt)
        rule.onNodeWithText("Odczytano 21.12.2026, 17:42").assertIsDisplayed()
        rule.onNodeWithText("268,13 zł").assertIsDisplayed()
        rule.onNodeWithText("44,10 l × 6,08 zł, zgadza się\nPrzy obwodnicy").assertIsDisplayed()
        assertEquals("cały paragon ma się zmieścić", 1f, camera.zoom)
        rule.photo("skan-paragon")
        assertEquals("bez zatwierdzenia nic się nie dzieje", null to 0, read to ended)
        rule.onNodeWithText("Zatwierdź").performClick()
        assertEquals(Receipt(44100, 6080, 26813, LocalDate.of(2026, 12, 21), LocalTime.of(17, 42), "Przy obwodnicy"), read)
        assertEquals(1, ended)
    }

    @Test fun `liczba poza ramką się nie liczy`() {
        open()
        camera.see(listOf(at(0.1f, "84320 km"), at(0.9f, "84500 km")))
        rule.onNodeWithText("Szukam przebiegu…").assertIsDisplayed()
    }

    @Test fun `pominięty krok nie wpisuje odczytanej liczby`() {
        open()
        camera.see(listOf(at(0.5f, "84320 km")))
        rule.onNodeWithText("Pomiń").performClick()
        rule.onNodeWithText("Pomiń").performClick()
        assertEquals(listOf(null, null, 1), listOf(km, read, ended))
    }

    @Test fun `szybkie drugie dotknięcie „Pomiń” nie przeskakuje paragonu`() {
        val scan = Scan(83790, ReceiptReader(today, emptyList()), {}, {}, { ended++ })
        scan.skip(ScanStep.ODOMETER)
        scan.skip(ScanStep.ODOMETER)
        assertEquals(ScanStep.RECEIPT to 0, scan.step to ended)
    }

    @Test fun `liczba, która nie pasuje do ostatniego przebiegu, jest wyjaśniona`() {
        open()
        camera.see(listOf(at(0.5f, "95000 km")))
        rule.onNodeWithText("To nie pasuje do ostatniego wpisu").assertIsDisplayed()
        rule.onNodeWithText("Ostatnio było 83 790 km. Jeśli się zgadza, pomiń i wpisz ręcznie.").assertIsDisplayed()
        rule.onNodeWithText("Zatwierdź").assertIsNotEnabled()
        rule.photo("skan-nie-pasuje")
    }

    @Test fun `ekran się nie obraca w czasie skanowania, a potem znowu może`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        var scanning by mutableStateOf(true)
        rule.setContent { AppTheme { if (scanning) ScanScreen(Scan(null, null, {}, {}, {}), camera, null) {} } }
        rule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LOCKED, rule.activity.requestedOrientation)
        scanning = false
        rule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, rule.activity.requestedOrientation)
    }

    @Test fun `przekrzywiony wiersz ma wymiary liter, a nie całej ramki`() {
        val line = scannedLine("SUMA", arrayOf(Point(100, 100), Point(500, 120), Point(498, 160), Point(98, 140)))
        assertEquals(listOf(400, 40, 299, 130), listOf(line.width, line.height, line.center, line.middle))
        assertEquals(0.05, line.slope, 0.001)
    }

    @Test fun `rabat jest nazwany`() {
        open()
        rule.onNodeWithText("Pomiń").performClick()
        camera.see(receipt.dropLast(1) + ScannedLine("OPUST -17,64", 50, 240, 40) + ScannedLine("SUMA PLN 250,49", 50, 300, 40))
        rule.onNodeWithText("250,49 zł").assertIsDisplayed()
        rule.onNodeWithText("44,10 l × 6,08 zł, po rabacie\nPrzy obwodnicy").assertIsDisplayed()
    }

    @Test fun `przy wydatku jest tylko licznik`() {
        open(receipts = false)
        rule.onNodeWithText("Nakieruj ramkę na przebieg.").assertIsDisplayed()
        camera.see(listOf(at(0.5f, "84320 km")))
        rule.onNodeWithText("Zatwierdź").assertIsEnabled().performClick()
        assertEquals(84320 to 1, km to ended)
    }

    @Test fun `lampa i wyjście`() {
        open()
        rule.onNodeWithContentDescription("Włącz lampę").performClick()
        rule.waitForIdle()
        assertEquals(true, camera.torch)
        rule.onNodeWithContentDescription("Zgaś lampę").assertIsDisplayed()
        rule.onNodeWithContentDescription("Wróć").performClick()
        assertEquals(1 to 0, left to ended)
    }

    private val refusal = Intent().putExtra(ActivityResultContracts.RequestMultiplePermissions.EXTRA_PERMISSIONS, arrayOf(Manifest.permission.CAMERA))
        .putExtra(ActivityResultContracts.RequestMultiplePermissions.EXTRA_PERMISSION_GRANT_RESULTS, intArrayOf(PackageManager.PERMISSION_DENIED))

    @Test fun `bez zgody na aparat mówi, co zrobić, i nadal pozwala pominąć`() {
        open(allowed = false)
        rule.onNodeWithText("Aplikacja nie ma zgody na aparat. Zdjęcia nigdzie się nie zapisują.").assertIsDisplayed()
        assertEquals("zapytało od razu", listOf(Manifest.permission.CAMERA), shadowOf(rule.activity).lastRequestedPermission.requestedPermissions.toList())
        rule.photo("skan-bez-zgody")
        // Odmowa: system oddaje odpowiedź na ostatnie pytanie o zgodę
        rule.runOnUiThread { rule.activity.activityResultRegistry.dispatchResult(shadowOf(rule.activity).lastRequestedPermission.requestCode, Activity.RESULT_OK, refusal) }
        rule.onNodeWithText("Pozwól na aparat").performClick()
        val intent: Intent = shadowOf(rule.activity).nextStartedActivityForResult?.intent ?: shadowOf(rule.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        rule.onNodeWithText("Uprawnienia, Aparat, Zezwalaj", substring = true).assertIsDisplayed()
        assertEquals(0, rule.countText("Szukam litrów, ceny i kwoty…"))
    }

    private var ticket: ParkingTicket? = null

    private fun openParking() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        val scan = Scan(83790, null, onKm = { km = it }, onReceipt = {}, onEnd = { ended++ }, tickets = TicketReader(today), onTicket = { ticket = it })
        rule.setContent { AppTheme { ScanScreen(scan, camera, 83790) { left++ } } }
        rule.waitForIdle()
    }

    private fun printed(vararg rows: String) = rows.mapIndexed { i, text -> ScannedLine(text, 50, 60 * i, 40) }

    @Test fun `bilet z parkomatu jak na makiecie`() {
        openParking()
        rule.onNodeWithText("Pokaż cały bilet albo paragon.").assertIsDisplayed()
        rule.onNodeWithText("Zatwierdź").assertIsNotEnabled()
        rule.photo("bilet-start")
        camera.see(printed("STREFA PŁATNEGO PARKOWANIA", "ul. Przykładowa 12", "Data 21.12.2026", "Początek 14:20", "WAŻNY DO", "16:20", "OPŁATA 12,00 zł"))
        rule.onNodeWithText("Odczytano 21.12.2026, 14:20").assertIsDisplayed()
        rule.onNodeWithText("12,00 zł").assertIsDisplayed()
        rule.onNodeWithText("ul. Przykładowa 12, postój 14:20–16:20").assertIsDisplayed()
        rule.photo("bilet")
        rule.onNodeWithText("Zatwierdź").performClick()
        assertEquals(ParkingTicket(1200, LocalDate.of(2026, 12, 21), LocalTime.of(14, 20), LocalDate.of(2026, 12, 21), LocalTime.of(16, 20), "ul. Przykładowa 12"), ticket)
        assertEquals("jedno skanowanie, bez drugiego kroku", 1, ended)
    }

    @Test fun `bilet wjazdowy bez kwoty i licznik w drugiej zakładce`() {
        openParking()
        camera.see(printed("GALERIA PRZYKŁAD", "Parking podziemny", "BILET WJAZDOWY", "Wjazd 21.12.2026", "14:20"), frames = 5)
        rule.onNodeWithText("Bez kwoty").assertIsDisplayed()
        rule.onNodeWithText("Galeria Przykład. Na bilecie wjazdowym nie ma kwoty, wpiszesz ją w formularzu.").assertIsDisplayed()
        rule.photo("bilet-bez-kwoty")
        rule.onNodeWithText("Licznik").performClick()
        rule.onNodeWithText("Gdy się nie uda, wpisz go ręcznie.").assertIsDisplayed()
        rule.onNodeWithText("Zatwierdź").assertIsNotEnabled()
        camera.see(listOf(at(0.5f, "84320 km")))
        rule.photo("bilet-licznik")
        rule.onNodeWithText("Zatwierdź").performClick()
        assertEquals("bilet niezatwierdzony, więc go nie ma", listOf(84320, null, 1), listOf(km, ticket, ended))
    }

    @Test fun `„Anuluj” wychodzi bez wpisywania`() {
        openParking()
        camera.see(printed("PARKING", "21.12.2026 14:20", "OPŁATA 12,00 zł"))
        rule.onNodeWithText("Anuluj").performClick()
        assertEquals(listOf(null, 0, 1), listOf(ticket, ended, left))
    }
}
