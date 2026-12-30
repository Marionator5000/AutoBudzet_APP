package pl.autobudzet.app.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import pl.autobudzet.app.ui.more.ScreenTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.app.ui.theme.TextLine
import pl.autobudzet.core.Category
import pl.autobudzet.core.CategorySuggester
import pl.autobudzet.core.ServiceJob
import pl.autobudzet.core.ServiceJobs
import pl.autobudzet.core.plural

private fun ServiceJob.item() = ItemForm(text = description.orEmpty(), categoryId = categoryId)

private fun ItemForm.isSame(other: ItemForm) = categoryId == other.categoryId && text.trim().equals(other.text.trim(), ignoreCase = true)

/**
 * Co było na fakturze: zaznacza się wszystko naraz, a kwoty wpisuje dopiero potem. [items] to pozycje, które już są w formularzu; zostają razem z kwotami.
 * Zamiast zaznaczać można od razu podyktować całą fakturę ([onVoice]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JobsPicker(items: List<ItemForm>, categories: List<Category>, suggester: CategorySuggester, onBack: () -> Unit, onVoice: (List<ItemForm>) -> Unit, onDone: (List<ItemForm>) -> Unit) {
    val before = Json.encodeToString(items.filterNot { it.isBlank })
    var stored by rememberSaveable { mutableStateOf(before) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val leave = { if (stored != before) asking = true else onBack() }
    BackHandler(onBack = leave)
    val picked = Json.decodeFromString<List<ItemForm>>(stored)
    fun toggle(item: ItemForm) {
        stored = Json.encodeToString(if (picked.any { it.isSame(item) }) picked.filterNot { it.isSame(item) } else picked + item)
    }
    var text by rememberSaveable { mutableStateOf("") }
    val typed = text.trim()
    val known = ServiceJobs.groups.flatMap { it.second }

    @Composable
    fun Jobs(title: String, jobs: List<Pair<String, ItemForm>>) {
        if (jobs.isEmpty()) return
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionTitle(title)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                jobs.forEach { (name, item) ->
                    val on = picked.any { it.isSame(item) }
                    Chip(if (on) "✓ $name" else name, on, Modifier.semantics { selected = on; contentDescription = name }) { toggle(item); text = "" }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding().imePadding()) {
        ScreenTitle("Co było zrobione?", leave)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN, vertical = 12.dp), Arrangement.spacedBy(14.dp)) {
            TextLine("Szukaj albo dopisz własną", text, { text = it }, last = true)
            if (typed.isNotEmpty()) {
                val matching = known.filter { it.name.contains(typed, ignoreCase = true) }
                Jobs("Pasuje do", matching.map { it.name to it.item() })
                if (known.none { it.name.equals(typed, ignoreCase = true) }) {
                    PillButton("Dopisz „$typed”", {
                        val item = ItemForm(text = typed.replaceFirstChar(Char::uppercase), categoryId = jobPlace(typed, suggester))
                        if (picked.none { it.isSame(item) }) toggle(item)
                        text = ""
                    }, primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
                }
            } else {
                // Własne są na górze, bo na końcu listy nie byłoby ich widać
                Jobs("Dopisane", picked.filter { item -> known.none { it.item().isSame(item) } }.map { (jobName(it, categories) ?: "Bez nazwy") to it })
                ServiceJobs.groups.forEach { (title, jobs) -> Jobs(title, jobs.map { it.name to it.item() }) }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp), Alignment.Center) { RoundButton(AppIcons.Microphone, "Powiedz", if (WindowInsets.isImeVisible) 56.dp else 64.dp) { onVoice(picked) } }
        val next = if (picked.isEmpty()) "Zaznacz, co było zrobione" else "Dalej, ${plural(picked.size, "pozycja", "pozycje", "pozycji")}"
        PillButton(next, { onDone(picked) }, Modifier.fillMaxWidth().padding(start = MARGIN, top = 10.dp, end = MARGIN, bottom = 16.dp), enabled = picked.isNotEmpty())
    }
    if (asking) {
        Question("Odrzucić zaznaczenie?", "To, co zaznaczono na tej liście, nie trafi do wpisu.", "Odrzuć", danger = true, onYes = { asking = false; onBack() }) { asking = false }
    }
}
