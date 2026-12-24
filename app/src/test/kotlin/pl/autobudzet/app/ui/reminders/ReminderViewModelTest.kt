package pl.autobudzet.app.ui.reminders

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import java.time.LocalDate

/** Ostatni odczyt w danych: 3.12.2026, 83 790 km; tempo 1301 km w 42 dni. */
class ReminderViewModelTest : FormTest() {
    private val hidden = mutableListOf<Long>()
    private fun model(id: Long? = null) = ReminderViewModel(SavedStateHandle(), repo, id, { hidden += it }) { today }.also { it.state.await { s -> s.ready } }
    private fun reminders() = runBlocking { repo.reminders.first() }
    private fun stored(reminder: Reminder) = runBlocking { repo.save(reminder) }
    private fun ReminderViewModel.problem(what: (String?) -> Boolean) = state.await { what(it.problem) }.problem

    private val oil = Reminder(0, 1, "Olej i filtr", LocalDate.of(2026, 12, 28), 90000, 12, 15000, ReminderStage.EARLY)

    @Test fun `gotowy wzór uzupełnia powtarzanie, a zapis wymaga daty albo przebiegu`() {
        val model = model()
        assertEquals("Wybierz, czego dotyczy termin", model.problem { it != null })
        model.pick(ReminderTemplate.OIL)
        assertEquals("Wpisz datę albo przebieg", model.problem { it?.startsWith("Wpisz datę") == true })
        assertEquals("12" to "15000", model.currentForm!!.run { months to km })
        model.setDate(LocalDate.of(2027, 12, 3))
        assertEquals("Wpisz przebieg, przy którym minie termin", model.problem { it?.startsWith("Wpisz przebieg") == true })
        model.change { it.copy(odometer = "98 790") }
        model.problem { it == null }
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(listOf(Reminder(1, 1, "Olej i filtr", LocalDate.of(2027, 12, 3), 98790, 12, 15000)), reminders())
    }

    @Test fun `własny termin bez powtarzania`() {
        val model = model()
        model.pick(ReminderTemplate.INSURANCE)
        model.pick(ReminderTemplate.OWN)
        assertEquals("Wpisz nazwę terminu", model.problem { it?.startsWith("Wpisz nazwę") == true })
        model.change { it.copy(name = " Gaśnica ") }
        model.setDate(today.plusYears(2))
        model.problem { it == null }
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(listOf(Reminder(1, 1, "Gaśnica", today.plusYears(2), null, null, null)), reminders())
    }

    @Test fun `złe liczby mają nazwane pole`() {
        val model = model()
        model.pick(ReminderTemplate.OIL)
        model.change { it.copy(odometer = "9x") }
        assertEquals("Popraw liczbę w polu „Przebieg”", model.problem { it?.startsWith("Popraw") == true })
        model.change { it.copy(odometer = "90000", months = "0") }
        assertEquals("Popraw liczbę miesięcy", model.problem { it?.contains("miesięcy") == true })
        model.change { it.copy(months = "", km = "abc") }
        assertEquals("Popraw liczbę kilometrów", model.problem { it?.contains("kilometrów") == true })
    }

    @Test fun `zmiana daty powiadamia od nowa, a zmiana nazwy nie`() {
        val id = stored(oil)
        model(id).run {
            change { it.copy(name = "Olej") }
            save()
            state.await { it.save == EntrySaveState.Saved }
        }
        assertEquals(ReminderStage.EARLY, reminders().single().notified)
        model(id).run {
            setDate(LocalDate.of(2027, 1, 4))
            save()
            state.await { it.save == EntrySaveState.Saved }
        }
        assertEquals(oil.copy(id = id, name = "Olej", date = LocalDate.of(2027, 1, 4), notified = ReminderStage.NONE), reminders().single())
    }

    @Test fun `zrobione ustawia następny termin od dziś i od przewidywanego przebiegu`() {
        val id = stored(oil)
        val model = model(id)
        model.done()
        model.done()
        val done = model.state.await { it.done != null }.done!!
        // 83 790 km i 20 dni po 30,976 km
        val next = oil.copy(id = id, date = LocalDate.of(2027, 12, 23), odometerKm = 84409 + 15000, notified = ReminderStage.NONE)
        assertEquals(DoneReminder(next, BuiltInCategories.OIL, null), done)
        assertEquals(listOf(next), reminders())
    }

    @Test fun `zrobione bez powtarzania usuwa termin, a polisa prowadzi do wydatku`() {
        val belt = stored(Reminder(0, 1, "Rozrząd", null, 90000, null, null))
        model(belt).run {
            done()
            assertEquals(DoneReminder(null, BuiltInCategories.TIMING_BELT, null), state.await { it.done != null }.done)
        }
        assertEquals(emptyList<Reminder>(), reminders())
        val policy = stored(Reminder(0, 1, "OC/AC", LocalDate.of(2027, 1, 2), null, 12, null))
        model(policy).run {
            done()
            val done = state.await { it.done != null }.done!!
            assertEquals("dawna nazwa terminu od razu zaznacza zakres", BuiltInCategories.POLICY to "OC, AC", done.categoryId to done.text)
            assertEquals(LocalDate.of(2028, 1, 2), done.next?.date)
        }
    }

    @Test fun `własny i dawny termin podpowiadają kategorię z nazwy`() {
        val old = stored(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 2), null, 12, null))
        model(old).run {
            done()
            assertEquals(null to "Przegląd", state.await { it.done != null }.done!!.run { categoryId to text })
        }
        assertEquals("powiadomienie znika razem z załatwionym terminem", listOf(old), hidden)
    }

    @Test fun `usuwanie`() {
        val id = stored(oil)
        val model = model(id)
        model.delete()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(emptyList<Reminder>(), reminders())
    }
}
