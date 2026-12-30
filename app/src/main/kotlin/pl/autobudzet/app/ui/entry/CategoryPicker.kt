package pl.autobudzet.app.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.more.ScreenTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.NameQuestion
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.app.ui.theme.TextLine
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Category
import pl.autobudzet.core.CategorySuggester
import pl.autobudzet.core.Frequent

/** Wszystkie kategorie na jednym ekranie i podpowiedzi u góry; dotknięcie głównej pokazuje jej podkategorie. Paliwa tu nie ma, bo od niego są tankowania. */
@Composable
fun CategoryPicker(
    categories: List<Category>,
    suggester: CategorySuggester,
    picked: Long?,
    /** Drugi argument to opis, gdy wpisany tekst mówi więcej niż sama kategoria. */
    onPick: (Long, String?) -> Unit,
    onAdd: (String, Long) -> Unit,
    onBack: () -> Unit,
    /** Kategoria główna rozwinięta od razu, gdy żadna nie jest jeszcze wybrana. */
    startOpen: Long? = null,
    /** Otwiera listę prac z faktury z warsztatu. */
    onJobs: (() -> Unit)? = null,
    /** Dlaczego nie udało się dodać podkategorii. */
    problem: String? = null,
) {
    BackHandler(onBack = onBack)
    var naming by rememberSaveable { mutableStateOf<Long?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    val current = categories.find { it.id == picked }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Wybierz kategorię", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN)) {
            TextLine("Szukaj", text, { text = it }, placeholder = "np. klocki, winieta", last = true)
            val suggestions = remember(text, suggester) { suggester.suggest(text) }
            if (suggestions.isNotEmpty()) {
                Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                    SectionTitle(if (suggestions.size > 1) "Które z nich?" else "Pasuje do")
                    suggestions.forEach { SuggestionCard(it) { onPick(it.category.id, it.description) } }
                }
            }
            CategoryTree(categories.filter { it.id != BuiltInCategories.FUEL }, startOpen = current?.let { it.parentId ?: it.id } ?: startOpen) { main, parts ->
                val color = CategoryLook.of(main.id).back
                if (main.id == BuiltInCategories.SERVICE && onJobs != null) PillButton("Kilka rzeczy z faktury", onJobs, Modifier.padding(top = 2.dp, bottom = 10.dp), primary = false, minHeight = 48.dp, icon = AppIcons.Rows)
                FlowRow(
                    Modifier.padding(top = 2.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp),
                ) {
                    parts.forEach { part ->
                        val on = part.id == picked
                        Chip(part.name, on, Modifier.semantics { selected = on }, color) { onPick(part.id, null) }
                    }
                    val whole = main.id == picked
                    Chip("Bez szczegółów", whole, Modifier.semantics { selected = whole }, color) { onPick(main.id, null) }
                    Chip("+ Własna", selected = false, color = color) { naming = main.id }
                }
            }
        }
        FieldNote(hint = null, warning = problem)
    }
    naming?.let { parent ->
        NameQuestion("Nowa podkategoria", "Nazwa", "", "Dodaj", onDone = { onAdd(it, parent); naming = null }) { naming = null }
    }
}

/** Kategorie i podpowiedzi dla listy otwieranej przed formularzem. */
class PickerViewModel(repository: EntryRepository) : ViewModel() {
    data class State(val categories: List<Category>, val suggester: CategorySuggester)

    val state: StateFlow<State> = combine(repository.categories, repository.entries) { categories, entries ->
        State(categories, CategorySuggester(categories, Frequent.used(entries)))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, State(emptyList(), CategorySuggester(emptyList(), emptyList())))
}

/** Lista kategorii głównych, z których jedna może być rozwinięta. */
@Composable
fun CategoryTree(categories: List<Category>, startOpen: Long? = null, content: @Composable (main: Category, parts: List<Category>) -> Unit) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    categories.filter { it.parentId == null }.forEach { main ->
        val on = main.id == open
        Row(
            Modifier.fillMaxWidth().clickable { open = if (on) null else main.id }.heightIn(min = 57.dp)
                .semantics { stateDescription = if (on) "rozwinięta" else "zwinięta" },
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            CategoryIcon(main, 40.dp)
            Text(main.name, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
            Icon(AppIcons.Forward, contentDescription = null, Modifier.size(20.dp).rotate(if (on) 90f else 0f), App.colors.secondary)
        }
        if (on) content(main, categories.filter { it.parentId == main.id })
    }
}
