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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.autobudzet.app.BuildConfig
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.PLUS_SPACE
import pl.autobudzet.app.ui.TabActions
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.purchase.PurchaseUiState
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.app.ui.theme.open
import pl.autobudzet.app.update.UpdateState
import pl.autobudzet.app.update.UpdateViewModel
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.plural

@Composable
fun MoreScreen(
    updates: UpdateViewModel,
    backup: BackupViewModel,
    onRestore: () -> Unit,
    actions: TabActions,
    onCarData: () -> Unit,
    onAddCar: () -> Unit,
    purchase: PurchaseUiState?,
    onPurchase: () -> Unit,
    onCategories: () -> Unit,
    onCrashes: () -> Unit,
    export: ExportViewModel,
    onImport: () -> Unit,
    onReport: () -> Unit,
) {
    val update by updates.state.collectAsStateWithLifecycle()
    val exported by export.message.collectAsStateWithLifecycle()
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(export::save) }
    var csvOpen by rememberSaveable { mutableStateOf(false) }
    TabScaffold(AppTab.MORE, actions) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, top = MARGIN, bottom = PLUS_SPACE)) {
            UpdateBanner(updates, Modifier.padding(bottom = 12.dp))
            BackupCard(backup, onRestore)
            MoreRow(AppIcons.Car, BuiltInCategories.SERVICE, "Dane auta", "Nazwa, paliwo, przebieg początkowy", onCarData)
            MoreRow(AppIcons.Plus, BuiltInCategories.FUEL, "Dodaj auto", "Następne auto obok obecnego", onAddCar)
            MoreRow(AppIcons.Wallet, BuiltInCategories.PURCHASE, "Zakup auta i raty", loanText(purchase), onPurchase)
            MoreRow(AppIcons.Page, BuiltInCategories.ACCESSORIES, "Raport do sprzedaży", "PDF dla kupującego: historia i koszty", onReport)
            MoreRow(AppIcons.Tag, BuiltInCategories.ROADS, "Kategorie", "Podkategorie i własne nazwy", onCategories)
            MoreRow(AppIcons.File, BuiltInCategories.INSURANCE, "Plik CSV", exported ?: "Zapisz albo wczytaj wpisy", { csvOpen = !csvOpen }, open = csvOpen)
            if (csvOpen) {
                Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
                    PillButton("Zapisz", { if (!saveTo.open(export.fileName())) export.noFiles() }, Modifier.weight(1f), primary = false, minHeight = 48.dp)
                    PillButton("Wczytaj", onImport, Modifier.weight(1f), primary = false, minHeight = 48.dp)
                }
                HorizontalDivider(color = App.colors.line)
            }
            MoreRow(AppIcons.File, BuiltInCategories.OTHER, "Opis błędów", "Gdy aplikacja sama się wyłącza", onCrashes)
            MoreRow(AppIcons.Up, BuiltInCategories.OTHER, "Aktualizacja", updateText(update), updates::checkNow)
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

private fun loanText(purchase: PurchaseUiState?): String {
    val loan = purchase?.loan ?: return "Wpłaty, raty i ile zostało do spłaty"
    if (purchase.repaid?.leftGr == 0L) return "Kredyt spłacony"
    if (purchase.stopped && loan.nextDate != null) return "Raty zatrzymane, bo to dawne auto"
    val next = loan.nextDate?.let { "następna ${Dates.full(it)}" } ?: "spłacone"
    return if (purchase.sooner == null) "${loan.added} z ${plural(loan.count, "raty", "rat", "rat")}, $next" else "${purchase.progress}, $next"
}

/** [color] to kategoria, od której wiersz pożycza kolor. */
@Composable
private fun MoreRow(icon: ImageVector, color: Long, title: String, text: String, onClick: () -> Unit, open: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 68.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        RoundIcon(icon, CategoryLook.of(color))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        }
        Icon(AppIcons.Forward, contentDescription = null, Modifier.size(20.dp).rotate(if (open) 90f else 0f), App.colors.secondary)
    }
    HorizontalDivider(color = App.colors.line)
}

/** Nagłówek ekranu otwieranego z „Więcej”. */
@Composable
fun ScreenTitle(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 3.dp, top = 12.dp, end = MARGIN, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(AppIcons.Back, "Wróć", tint = App.colors.ink) }
        Text(title, color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
    }
}
