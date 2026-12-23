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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.NameQuestion
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.core.Category

/** Wbudowanych kategorii nie da się zmieniać; własne można nazwać inaczej, a nieużywane usunąć. */
@Composable
fun CategoriesScreen(repository: EntryRepository, onBack: () -> Unit) {
    val categories by repository.categories.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Kategorie wydatków", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            categories.forEach { category ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(category.name, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    if (!category.builtIn) {
                        TextButton({ renaming = category }) { Text("Zmień", color = App.colors.ink) }
                        TextButton({
                            scope.launch {
                                problem = if (repository.deleteCategory(category.id)) null else "„${category.name}” jest używana w historii, więc nie można jej usunąć."
                            }
                        }) { Text("Usuń", color = App.colors.accentInk) }
                    }
                }
                HorizontalDivider(color = App.colors.line)
            }
        }
        FieldNote(hint = null, warning = problem)
        PillButton("Dodaj kategorię", { adding = true }, Modifier.fillMaxWidth().padding(20.dp), icon = AppIcons.Plus)
    }
    fun store(action: suspend () -> Boolean) = scope.launch { problem = if (action()) null else "Taka kategoria już jest." }
    if (adding) {
        NameQuestion("Nowa kategoria", "Nazwa kategorii", "", "Dodaj", { store { repository.addCategory(it) != null }; adding = false }) { adding = false }
    }
    renaming?.let { category ->
        NameQuestion("Zmień nazwę", "Nazwa kategorii", category.name, "Zapisz", { store { repository.renameCategory(category.id, it) }; renaming = null }) { renaming = null }
    }
}
