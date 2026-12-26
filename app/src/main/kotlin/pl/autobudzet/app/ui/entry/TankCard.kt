package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.Canister
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.tankPercent

/**
 * Jaką część baku zatankowano; bez pojemności baku zostają same litry i podpowiedź, gdzie ją podać, a bez [volumeMl] kreska.
 * [status] mówi, czy tankowano do pełna, i ma 44 dp wysokości, a [help] stoi pod podpowiedzią.
 */
@Composable
internal fun TankCard(volumeMl: Long?, tankMl: Long?, status: @Composable () -> Unit, help: @Composable () -> Unit = {}) {
    val percent = if (volumeMl != null && tankMl != null) tankPercent(volumeMl, tankMl) else null
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Zatankowano", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
                val litres = volumeMl?.let(Numbers::litres)
                if (tankMl != null) {
                    BigNumber(percent?.let { "$it%" } ?: "–", Modifier.padding(vertical = 4.dp), size = 50)
                    val tank = "z ${Numbers.price(tankMl).removeSuffix(",00")} l baku"
                    Text(if (litres == null) tank else "$litres l $tank", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 19.sp)
                } else {
                    BigNumber(litres?.let { "$it l" } ?: "–", Modifier.padding(vertical = 4.dp), size = 40)
                }
                status()
            }
            Canister(percent?.let { it / 100f } ?: 0f)
        }
        if (tankMl == null) {
            Text("Podaj w „Danych auta” pojemność baku, a pokażę, jaką jego część zatankowano.", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp)
            help()
        }
    }
}
