package pl.autobudzet.app.ui.more

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.update.Release
import pl.autobudzet.app.update.UpdateState
import pl.autobudzet.app.update.UpdateViewModel
import pl.autobudzet.core.VersionNumber

/** Pasek „Jest nowa wersja”. Sam sprawdza przy starcie; gdy nie ma nic do powiedzenia, nie zajmuje miejsca. */
@Composable
fun UpdateBanner(model: UpdateViewModel, modifier: Modifier = Modifier) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(model) { model.checkIfDue() }
    LifecycleResumeEffect(model) {
        model.permissionMayHaveChanged()
        onPauseOrDispose { }
    }
    UpdateBanner(state, model::update, model::updateWithoutBackup, {
        val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        context.startActivity(settings)
    }, modifier)
}

@Composable
fun UpdateBanner(state: UpdateState, onUpdate: () -> Unit, onSkipBackup: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    when (state) {
        UpdateState.Idle, UpdateState.Checking, UpdateState.UpToDate, UpdateState.CheckFailed -> Unit
        is UpdateState.Available -> Banner("Jest nowa wersja ${state.release.number}", state.release.notes, modifier) {
            PillButton("Zaktualizuj", onUpdate, Modifier.fillMaxWidth(), minHeight = 52.dp)
        }
        is UpdateState.NeedsPermission -> Banner(
            "Potrzebna jednorazowa zgoda",
            "W ustawieniach włącz „Zezwalaj z tego źródła” dla AutoBudżetu i wróć tutaj. Aktualizacja ruszy sama.", modifier,
        ) { PillButton("Otwórz ustawienia", onOpenSettings, Modifier.fillMaxWidth(), minHeight = 52.dp) }
        is UpdateState.BackingUp -> Banner("Robię kopię przed aktualizacją…", "To potrwa chwilę.", modifier)
        is UpdateState.BackupFailed -> Banner("Nie udało się zrobić kopii", "${state.reason} Zaktualizować mimo to?", modifier) {
            PillButton("Spróbuj ponownie", onUpdate, Modifier.fillMaxWidth(), minHeight = 52.dp)
            PillButton("Zaktualizuj bez kopii", onSkipBackup, Modifier.fillMaxWidth(), primary = false, minHeight = 52.dp)
        }
        is UpdateState.Downloading -> Banner("Pobieram wersję ${state.release.number}…", "To potrwa chwilę.", modifier)
        is UpdateState.Installing -> Banner(
            "Instaluję wersję ${state.release.number}…", "Aplikacja za chwilę się zamknie. Otwórz ją wtedy ponownie.", modifier,
        )
        is UpdateState.Failed -> Banner("Aktualizacja się nie udała", state.reason, modifier) {
            PillButton("Spróbuj ponownie", onUpdate, Modifier.fillMaxWidth(), minHeight = 52.dp)
        }
    }
}

private val Release.number get() = VersionNumber.format(code)

@Composable
fun Banner(title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(
        modifier.fillMaxWidth().background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = App.colors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        if (text.isNotEmpty()) Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 22.sp)
        action()
    }
}
