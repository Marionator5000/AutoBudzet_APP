package pl.autobudzet.app.ui.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.autobudzet.app.BuildConfig
import pl.autobudzet.app.data.Look
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.ui.QuickAdd
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.app.ui.theme.Segments
import pl.autobudzet.app.update.UpdateState
import pl.autobudzet.app.update.UpdateViewModel

@Composable
fun MoreScreen(
    updates: UpdateViewModel,
    backup: BackupViewModel,
    onRestore: () -> Unit,
    onTab: (AppTab) -> Unit,
    onAdd: (QuickAdd) -> Unit,
    onCar: () -> Unit,
    onPurchase: () -> Unit,
    onCategories: () -> Unit,
    onDrive: () -> Unit,
    settings: SettingsStore,
    export: ExportViewModel,
    onImport: () -> Unit,
) {
    val update by updates.state.collectAsStateWithLifecycle()
    val exported by export.message.collectAsStateWithLifecycle()
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(export::save) }
    TabScaffold(AppTab.MORE, onTab, onAdd) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
            UpdateBanner(updates, Modifier.padding(bottom = 12.dp))
            BackupCard(backup, onRestore)
            MoreRow("Dane auta", "Nazwa, paliwo, przebieg początkowy", onCar)
            MoreRow("Zakup auta i raty", "Wpłaty, raty i ile zostało do spłaty", onPurchase)
            MoreRow("Kategorie", "Podkategorie i własne nazwy", onCategories)
            MoreRow("Zapisz do pliku CSV", exported ?: "Wszystkie wpisy, do otwarcia w Excelu") { saveTo.launch(export.fileName()) }
            MoreRow("Wczytaj z pliku CSV", "Dodaje wpisy z pliku do obecnych", onImport)
            MoreRow("Dziennik połączenia z Dyskiem", "Do sprawdzenia 31 grudnia", onDrive)
            Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
                val changes by settings.changes.collectAsStateWithLifecycle()
                Text("Wygląd", color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Segments(Look.entries, remember(changes) { settings.look }, Look::label, { settings.look = it })
            }
            HorizontalDivider(color = App.colors.line)
            MoreRow("Aktualizacja", updateText(update), updates::checkNow)
        }
    }
}

private fun updateText(state: UpdateState): String = when (state) {
    UpdateState.Checking -> "Sprawdzam…"
    UpdateState.UpToDate -> "Masz najnowszą wersję ${BuildConfig.VERSION_NAME}"
    UpdateState.CheckFailed -> "Nie udało się sprawdzić. Czy jest internet?"
    UpdateState.Idle -> "Masz wersję ${BuildConfig.VERSION_NAME}. Sprawdź nową"
    else -> "Masz wersję ${BuildConfig.VERSION_NAME}, nowsza czeka na górze"
}

@Composable
private fun MoreRow(title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 68.dp).padding(vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(title, color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(text, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 19.sp)
        }
        Icon(AppIcons.Forward, contentDescription = null, Modifier.size(20.dp), App.colors.secondary)
    }
    HorizontalDivider(color = App.colors.line)
}

/** Nagłówek ekranu otwieranego z „Więcej”. */
@Composable
fun ScreenTitle(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp, end = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(AppIcons.Back, "Wróć", tint = App.colors.ink) }
        Text(title, color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
    }
}
