package pl.autobudzet.app.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton

/** Pierwsze uruchomienie: nowa historia albo odtworzenie z Dysku. */
@Composable
fun StartScreen(onNew: () -> Unit, onRestore: () -> Unit) {
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding().padding(MARGIN)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(110.dp))
            Odometer()
            Spacer(Modifier.height(8.dp))
            BigNumber("AutoBudżet", size = 52)
            Text(
                "Masz już kopię na Dysku Google? Odtwórz ją, a wszystkie wpisy wrócą.", color = App.colors.secondary, fontSize = 18.sp, lineHeight = 26.sp,
            )
        }
        PillButton("Zacznij od nowa", onNew, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        PillButton("Odtwórz z kopii", onRestore, Modifier.fillMaxWidth(), primary = false)
    }
}

/** Licznik ustawiony na zero; ozdoba, więc czytnik ekranu ją pomija. */
@Composable
private fun Odometer() {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, Arrangement.spacedBy(6.dp)) {
        repeat(6) { i ->
            val last = i == 5
            Box(
                Modifier.weight(1f).height(92.dp).background(if (last) App.colors.accent else App.colors.ink, AppShape),
                Alignment.Center,
            ) { Text("0", color = if (last) Color.White else App.colors.background, fontSize = 52.sp, fontWeight = FontWeight.Normal) }
        }
    }
}
