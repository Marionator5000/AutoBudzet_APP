package pl.autobudzet.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder

/** Przeprowadzka na nową nazwę aplikacji, gdy nowa nie widzi kopii starej na Dysku. */
class RestoreFromFileTest : FlowTest() {
    private val uri = Uri.parse("content://com.google.android.apps.docs.storage/kopia")
    private val day = LocalDate.of(2026, 12, 1)

    private fun copy(id: Long, uid: String, name: String): ByteArray {
        val refuel = Refuel(1, id, day, 80100, 24000, 6000, 40000, FuelType.BENZYNA, "Orlen", full = true, missedPrevious = false)
        val fee = Expense(2, id, day, null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500, "1 z 60")))
        return BackupFormat.write(
            Car(id, name, FuelType.BENZYNA, 80000, uid = uid), BuiltInCategories.all, listOf(refuel, fee), 24, Instant.parse("2026-12-24T17:00:00Z"),
            listOf(Reminder(1, id, "Przegląd $name", LocalDate.of(2027, 5, 1), null, 12, null)),
            Loan(id, 124500, YearMonth.of(2026, 12), 1, 60, 1, Credit(6000000, day)),
        )
    }

    /** Wybiera plik tak, jak zrobiłby to menedżer plików telefonu. */
    private fun choose(bytes: ByteArray?) {
        rule.onNodeWithText("Wybierz plik kopii").performScrollTo().performClick()
        rule.waitForIdle()
        val question = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, question.intent.action)
        if (bytes != null) shadowOf(app.contentResolver).registerInputStream(uri, bytes.inputStream())
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(question.intent, if (bytes == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, bytes?.let { Intent().setData(uri) }) }
    }

    @Test fun `na nowym telefonie auto wraca z pliku w całości, także bez połączenia z Dyskiem`() {
        app.token = { AuthResult.NeedsConsent(null) }
        waitFor("Odtwórz z kopii")
        tap("Odtwórz z kopii")
        waitFor("Połącz z Dyskiem")
        rule.photo("odtwarzanie-z-pliku")
        choose(null)
        choose("to nie kopia".toByteArray())
        waitFor("To nie jest kopia AutoBudżetu albo plik jest uszkodzony. Twoje wpisy się nie zmieniły.")
        choose(copy(7, "a", "Pierwsze"))
        waitForPlus()
        waitFor("Pierwsze")

        tap("Więcej")
        waitFor("Odtwórz")
        rule.onNodeWithText("Odtwórz").performScrollTo().performClick()
        waitFor("Wybierz plik kopii")
        choose(copy(7, "b", "Drugie"))
        waitForPlus()
        waitFor("Drugie")
        val cars = runBlocking { app.repository.cars.first() }
        assertEquals(listOf("a" to "Pierwsze", "b" to "Drugie"), cars.map { it.uid to it.name })
        cars.forEach { car ->
            val copy = runBlocking { app.repository.snapshot(car.id)!! }
            assertEquals("wpisy, terminy, raty, kredyt", listOf<Any>(2, 1, 60, 6000000L).toString(), listOf<Any>(copy.entries.size, copy.reminders.size, copy.loan!!.count, copy.loan!!.credit!!.amountGr).toString())
        }
    }

    @Test fun `plik auta, które ma wpisy, najpierw pyta`() {
        setUpCar()
        addRefuel("80100", "200,00")
        tap("Więcej")
        waitFor("Odtwórz")
        rule.onNodeWithText("Odtwórz").performScrollTo().performClick()
        waitFor("Wybierz plik kopii")
        val uid = runBlocking { app.repository.car.first()!!.uid }
        choose(copy(1, uid, "Moje auto"))
        waitFor("Zastąpić wpisy auta Moje auto?")
        tap("Zastąp")
        waitForPlus()
        assertEquals(2, runBlocking { app.repository.entriesOf(1).size })
        assertEquals("obecny stan odłożony", 1, app.backups.localCopies().size)
    }
}
