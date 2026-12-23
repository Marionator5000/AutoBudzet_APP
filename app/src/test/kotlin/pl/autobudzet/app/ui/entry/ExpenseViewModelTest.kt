package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Expense
import java.time.LocalDate

class ExpenseViewModelTest : FormTest() {
    private fun model(saved: SavedStateHandle = SavedStateHandle(), id: Long? = null) =
        ExpenseViewModel(saved, repo, id) { today }.also { it.state.await { state -> state.ready } }

    private fun ExpenseViewModel.now() = state.await { it.ready && it.form == currentForm }

    @Test fun `wymaga kwoty i kategorii, reszta jest opcjonalna`() {
        val model = model()
        assertEquals("Wpisz kwotę", model.now().problem)
        model.setAmount("35")
        assertEquals("Wybierz kategorię", model.now().problem)
        model.setCategory(3)
        assertNull(model.now().problem)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().maxBy { it.id }
        assertEquals(Expense(saved.id, 1, today, null, 3500, 3, null, NOW), saved)
    }

    @Test fun `zapisuje opis i przebieg`() {
        val model = model().apply { setAmount("12,50"); setCategory(2); setDescription(" Lotnisko "); setOdometer("84400") }
        model.now()
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().maxBy { it.id } as Expense
        assertEquals("Lotnisko", saved.description)
        assertEquals(84400, saved.odometerKm)
        assertEquals(1250L, saved.amountGr)
    }

    @Test fun `zła kwota i zły przebieg blokują zapis`() {
        val model = model().apply { setCategory(3); setAmount("0") }
        assertEquals("Kwota musi być większa od zera", model.now().problem)
        model.setAmount("3x")
        assertEquals("Popraw liczbę w polu „Kwota”", model.now().problem)
        model.setAmount("35")
        model.setOdometer("12,5")
        assertEquals("Przebieg wpisz bez miejsc po przecinku", model.now().problem)
    }

    @Test fun `własna kategoria jest od razu wybrana`() {
        val model = model().apply { setAmount("35"); addCategory("Winiety") }
        val state = model.state.await { s -> s.categories.any { it.id == s.form.categoryId } }
        assertEquals("Winiety", state.categories.single { it.id == state.form.categoryId }.name)
        assertTrue(model.now().canSave)
    }

    @Test fun `powtórzona nazwa kategorii jest odrzucana`() {
        val model = model().apply { addCategory("myjnia") }
        assertEquals("Taka kategoria już jest", model.state.await { it.categoryProblem != null }.categoryProblem)
        assertNull(model.currentForm!!.categoryId)
    }

    @Test fun `edycja otwiera zapisane wartości`() {
        val state = model(id = 7).state.await { it.ready }
        assertEquals("35,00", state.form.amount)
        assertEquals(3L, state.form.categoryId)
        assertEquals(LocalDate.of(2026, 12, 14).toString(), state.form.date)
        assertFalse(state.changed)
    }

    @Test fun `kategoria wybrana z listy jest zaznaczona i nie liczy się jako zmiana`() {
        val model = ExpenseViewModel(SavedStateHandle(), repo, null, presetCategory = 3) { today }
        val state = model.state.await { it.ready }
        assertEquals(3L, state.form.categoryId)
        assertFalse(state.changed)
    }

    @Test fun `podpowiada opisy użyte w tej kategorii`() {
        model().apply { setAmount("12"); setCategory(2); setDescription("Lotnisko"); now(); save() }.state.await { it.save == EntrySaveState.Saved }
        val next = model()
        assertEquals(emptyList<String>(), next.now().descriptions)
        next.setCategory(2)
        assertEquals(listOf("Lotnisko"), next.now().descriptions)
    }
}
