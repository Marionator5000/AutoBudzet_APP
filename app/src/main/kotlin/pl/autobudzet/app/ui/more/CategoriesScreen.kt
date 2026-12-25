package pl.autobudzet.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.CategoryTree
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.NameQuestion
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Category

/** Wbudowanych podkategorii nie da się zmieniać; własne można nazwać inaczej, a nieużywane usunąć. */
@Composable
fun CategoriesScreen(repository: EntryRepository, onBack: () -> Unit) {
    val categories by repository.categories.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf<Category?>(null) }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Kategorie", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN)) {
            CategoryTree(categories.filter { it.id != BuiltInCategories.FUEL }) { main, parts ->
                Column(Modifier.padding(bottom = 12.dp)) {
                    parts.forEach { part ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(part.name, Modifier.weight(1f), color = if (part.builtIn) App.colors.secondary else App.colors.ink, fontSize = 16.sp)
                            if (!part.builtIn) {
                                TextButton({ renaming = part }) { Text("Zmień", color = App.colors.ink) }
                                TextButton({
                                    scope.launch {
                                        problem = if (repository.deleteCategory(part.id)) null else "„${part.name}” jest używana w historii, więc nie można jej usunąć."
                                    }
                                }) { Text("Usuń", color = App.colors.accentInk) }
                            }
                        }
                    }
                    PillButton("Dodaj podkategorię", { adding = main }, Modifier.padding(top = 6.dp), primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
                }
            }
        }
        FieldNote(hint = null, warning = problem)
    }
    fun store(action: suspend () -> Boolean) = scope.launch { problem = if (action()) null else "Taka podkategoria już jest." }
    adding?.let { main ->
        NameQuestion("Nowa podkategoria", "Nazwa", "", "Dodaj", { store { repository.addCategory(it, main.id) != null }; adding = null }) { adding = null }
    }
    renaming?.let { category ->
        NameQuestion("Zmień nazwę", "Nazwa", category.name, "Zapisz", { store { repository.renameCategory(category.id, it) }; renaming = null }) { renaming = null }
    }
}
