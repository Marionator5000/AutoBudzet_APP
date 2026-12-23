package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pl.autobudzet.app.ui.reminders.ReminderViewModel
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder

/** Wpis albo termin pierwszego auta otwarty, gdy wybrane jest już drugie, na przykład tuż po przełączeniu. */
@RunWith(RobolectricTestRunner::class)
class OtherCarFormTest : FormTest() {
    private var second = 0L

    @Before fun addSecond() {
        second = runBlocking { repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 150000, uid = "b")) }
    }

    @Test fun `poprawiony wydatek zostaje w swoim aucie`() {
        val model = ExpenseViewModel(SavedStateHandle(), repo, 4)
        model.state.await { it.ready }
        model.setAmount("60")
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(1L to 6000L, runBlocking { repo.entry(4)!!.run { carId to amountGr } })
        assertEquals(emptyList<Any>(), entries())
    }

    @Test fun `poprawione tankowanie zostaje w swoim aucie i przy swoim paliwie`() {
        val before = runBlocking { repo.entry(1) } as Refuel
        val model = RefuelViewModel(SavedStateHandle(), repo, 1)
        model.state.await { it.ready && it.form.odometer.isNotEmpty() }
        model.setStation("Inna")
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(before.copy(station = "Inna"), runBlocking { repo.entry(1) })
    }

    @Test fun `poprawiony termin zostaje w swoim aucie`() {
        val id = runBlocking { repo.save(Reminder(0, 1, "Przegląd auta", LocalDate.of(2027, 1, 5), null, 12, null)) }
        val model = ReminderViewModel(SavedStateHandle(), repo, id)
        model.state.await { it.ready }
        model.change { it.copy(name = "Badanie") }
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(1L to "Badanie", runBlocking { repo.reminder(id)!!.run { carId to name } })
    }
}
