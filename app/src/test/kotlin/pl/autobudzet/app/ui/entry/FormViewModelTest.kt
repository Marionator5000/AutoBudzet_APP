package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Test

class FormViewModelTest : FormTest() {
    private class Form(private val answers: MutableList<Boolean>) : FormViewModel<String>(SavedStateHandle(), String.serializer()) {
        val state: StateFlow<EntrySaveState> get() = saving
        fun save() = submitIf { answers.removeFirst() }
    }

    @Test fun `gdy w ostatniej chwili nie da się zapisać, formularz zostaje otwarty i można spróbować znowu`() {
        val form = Form(mutableListOf(false, true))
        form.save()
        assertEquals(EntrySaveState.Editing, form.state.value)
        form.save()
        assertEquals(EntrySaveState.Saved, form.state.value)
    }
}
