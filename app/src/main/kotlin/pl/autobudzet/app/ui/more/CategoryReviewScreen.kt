package pl.autobudzet.app.ui.more

import android.database.SQLException
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.data.quietly
import pl.autobudzet.app.ui.entry.CategoryPicker
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.Category
import pl.autobudzet.core.CategoryChange
import pl.autobudzet.core.CategorySuggester
import pl.autobudzet.core.Frequent
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.applyChanges
import pl.autobudzet.core.reviewCategories

data class ReviewUiState(
    val changes: List<CategoryChange>, val categories: List<Category>, val suggester: CategorySuggester, val problem: String? = null, val saving: Boolean = false,
    val done: Boolean = false,
)

/** Propozycje dokładniejszych kategorii. Nic się nie zapisuje, dopóki użytkownik ich nie zatwierdzi. */
class CategoryReviewViewModel(private val repository: EntryRepository, private val settings: SettingsStore, private val putAside: suspend (Set<Long>) -> Unit) : ViewModel() {
    private val _state = MutableStateFlow<ReviewUiState?>(null)
    val state: StateFlow<ReviewUiState?> = _state

    init {
        viewModelScope.launch {
            val entries = repository.entries.first()
            val categories = repository.categories.first()
            _state.value = ReviewUiState(withContext(Dispatchers.Default) { reviewCategories(entries, categories) }, categories, CategorySuggester(categories, Frequent.used(entries)))
        }
    }

    fun change(index: Int, categoryId: Long) = update { state ->
        state.copy(changes = state.changes.mapIndexed { i, change -> if (i == index) change.copy(categoryId = categoryId) else change })
    }

    fun addCategory(index: Int, name: String, parentId: Long) {
        viewModelScope.launch {
            val id = quietly { repository.addOrFindCategory(name, parentId) }?.id ?: return@launch update { it.copy(problem = SAVE_FAILED) }
            val categories = repository.categories.first()
            update { it.copy(categories = categories) }
            change(index, id)
        }
    }

    fun save() {
        val state = _state.value?.takeIf { !it.saving && !it.done } ?: return
        update { it.copy(saving = true, problem = null) }
        viewModelScope.launch {
            try {
                putAside(setOf(repository.carId()))
                repository.saveAll(applyChanges(state.changes, state.categories))
                // Dawne własne kategorie, z których wszystko się wyprowadziło, tylko by przeszkadzały
                state.changes.map { it.item.categoryId }.distinct().forEach { repository.deleteCategory(it) }
                skip()
            } catch (_: IOException) {
                update { it.copy(saving = false, problem = SAVE_FAILED) }
            } catch (_: SQLException) {
                update { it.copy(saving = false, problem = SAVE_FAILED) }
            }
        }
    }

    /** Zostawia kategorie, jakie są, i więcej o to nie pyta. */
    fun skip() {
        viewModelScope.launch {
            repository.car.first()?.let { settings.of(it.uid).reviewCategories = false }
            update { it.copy(done = true) }
        }
    }

    private fun update(change: (ReviewUiState) -> ReviewUiState) {
        _state.value = _state.value?.let(change)
    }
}

@Composable
fun CategoryReviewScreen(model: CategoryReviewViewModel, onLeave: () -> Unit) {
    val state = model.state.collectAsStateWithLifecycle().value ?: return Waiting(Modifier.safeDrawingPadding())
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    var skipping by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.done) { if (state.done) onLeave() }
    picking?.let { index ->
        CategoryPicker(
            state.categories, state.suggester, state.changes[index].categoryId, onPick = { id, _ -> model.change(index, id); picking = null },
            onAdd = { name, parent -> model.addCategory(index, name, parent); picking = null }, onBack = { picking = null },
        )
        return
    }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Nowe kategorie", onLeave)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            Text(
                "Oto propozycje dokładniejszych kategorii. Dotknij, żeby wybrać inną. Kwoty, daty i przebiegi się nie zmienią.",
                color = App.colors.secondary, fontSize = 16.sp, lineHeight = 23.sp,
            )
            Changes("Sprawdź te, których nie jestem pewien", state, sure = false) { picking = it }
            Changes("Te pasują jednoznacznie", state, sure = true) { picking = it }
        }
        FieldNote(hint = null, warning = state.problem)
        Column(Modifier.padding(start = MARGIN, top = 10.dp, end = MARGIN, bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
            PillButton("Zapisz nowe kategorie", model::save, Modifier.fillMaxWidth(), enabled = !state.saving)
            PillButton("Zostaw, jak jest", { skipping = true }, Modifier.fillMaxWidth(), primary = false, enabled = !state.saving, minHeight = 52.dp)
        }
    }
    if (skipping) {
        Question("Zostawić dawne kategorie?", "Propozycje już się nie pojawią. Kategorię każdego wpisu nadal zmienisz, otwierając go.", "Zostaw", "Wróć", onYes = { skipping = false; model.skip() }) { skipping = false }
    }
}

@Composable
private fun Changes(title: String, state: ReviewUiState, sure: Boolean, onOpen: (Int) -> Unit) {
    val shown = state.changes.withIndex().filter { it.value.sure == sure }
    if (shown.isEmpty()) return
    SectionTitle(title)
    shown.forEach { (index, change) ->
        val before = state.categories.find { it.id == change.item.categoryId }
        val after = state.categories.find { it.id == change.categoryId }
        val main = state.categories.find { it.id == after?.parentId }
        Column {
            Row(Modifier.fillMaxWidth().clickable { onOpen(index) }.heightIn(min = 76.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                CategoryIcon(after, 42.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    val what = listOfNotNull(before?.name, change.item.description).joinToString(": ")
                    Text("$what, ${Numbers.money(change.item.amountGr)} zł", color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
                    Text((main ?: after)?.name.orEmpty(), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                    Text(if (main == null) "bez podkategorii" else after?.name.orEmpty(), color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
                }
                Icon(AppIcons.Forward, contentDescription = null, Modifier.size(20.dp), App.colors.secondary)
            }
            HorizontalDivider(color = App.colors.line)
        }
    }
}
