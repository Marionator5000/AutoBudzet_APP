package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Service
import pl.autobudzet.core.ServiceItem

class ServiceViewModelTest : FormTest() {
    private fun model(saved: SavedStateHandle = SavedStateHandle(), id: Long? = null) =
        ServiceViewModel(saved, repo, id) { today }.also { it.state.await { state -> state.ready } }

    private fun ServiceViewModel.now() = state.await { it.ready && it.form == currentForm }

    @Test fun `suma liczy się z pozycji`() {
        val model = model().apply {
            setOdometer("84400")
            setItem(0, name = "Olej 5W-30", amount = "189")
            addItem()
            setItem(1, name = "Filtr oleju", amount = "40,30")
            addItem()
            setItem(2, name = "Robocizna", amount = "80")
        }
        assertEquals("309,30", model.now().total)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        val saved = entries().maxBy { it.id } as Service
        assertEquals(
            listOf(ServiceItem("Olej 5W-30", 18900), ServiceItem("Filtr oleju", 4030), ServiceItem("Robocizna", 8000)), saved.items,
        )
        assertEquals(30930L, saved.amountGr)
        assertNull(saved.workshop)
    }

    @Test fun `bez przebiegu albo pozycji nie da się zapisać`() {
        val model = model()
        assertEquals("Wpisz przebieg", model.now().problem)
        model.setOdometer("84400")
        assertEquals("Dodaj co najmniej jedną pozycję z nazwą i kwotą", model.now().problem)
        model.setItem(0, name = "Olej", amount = "")
        assertEquals("Wpisz kwotę pozycji „Olej”", model.now().problem)
        model.setItem(0, name = "", amount = "50")
        assertEquals("Wpisz nazwę pozycji za 50 zł", model.now().problem)
        model.setItem(0, name = "Olej", amount = "5,0,0")
        assertEquals("Popraw kwotę pozycji „Olej”", model.now().problem)
        model.setItem(0, name = "Olej", amount = "0")
        assertNull("pozycja za darmo jest w porządku", model.now().problem)
    }

    @Test fun `puste wiersze są pomijane, a pozycję można usunąć`() {
        val model = model().apply {
            setOdometer("84400")
            setItem(0, name = "Olej", amount = "100")
            addItem()
            addItem()
            setItem(2, name = "Filtr", amount = "50")
            removeItem(0)
        }
        assertEquals("50,00", model.now().total)
        assertNull(model.now().problem)
        model.save()
        model.state.await { it.save == EntrySaveState.Saved }
        assertEquals(listOf(ServiceItem("Filtr", 5000)), (entries().maxBy { it.id } as Service).items)
    }

    @Test fun `usunięcie ostatniej pozycji zostawia pusty wiersz`() {
        val model = model().apply { removeItem(0) }
        assertEquals(1, model.now().form.items.size)
    }

    @Test fun `edycja otwiera zapisane pozycje`() {
        val state = model(id = 6).state.await { it.ready }
        assertEquals(listOf(ItemForm("Olej", "269,00"), ItemForm("Filtr", "40,30")), state.form.items)
        assertEquals("83790", state.form.odometer)
        assertFalse(state.changed)
    }

    @Test fun `pozycja z listy wypełnia pusty wiersz albo dodaje nowy`() {
        val model = model()
        assertEquals("używana w historii jest pierwsza", "Filtr", model.now().suggestions.first { it.startsWith("F") })
        model.pickItem("Olej")
        assertEquals(listOf(ItemForm("Olej", "")), model.now().form.items)
        model.pickItem("Filtr oleju")
        assertEquals(listOf("Olej", "Filtr oleju"), model.now().form.items.map { it.name })
        assertFalse("wybrane znikają z podpowiedzi", "Olej" in model.now().suggestions)
    }
}
