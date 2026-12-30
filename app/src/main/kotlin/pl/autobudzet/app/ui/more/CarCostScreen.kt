package pl.autobudzet.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.CarCost
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.carCost

data class CarCostUiState(val name: String, val cost: CarCost)

class CarCostViewModel(repository: EntryRepository, id: Long) : ViewModel() {
    /** Null, dopóki baza nie odpowie, i gdy auto znowu jest w użyciu. */
    val state: StateFlow<CarCostUiState?> = combine(repository.cars, repository.allEntries, repository.categories, repository.loan(id)) { cars, entries, categories, loan ->
        cars.find { it.id == id }?.let { car -> carCost(car, entries.filter { it.carId == id }, categories, loan)?.let { CarCostUiState(car.name, it) } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

/** Ile naprawdę kosztowało auto, którego już nie ma. */
@Composable
fun CarCostScreen(state: CarCostUiState?, onBack: () -> Unit, onPurchase: () -> Unit) {
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Podsumowanie auta", onBack)
        val cost = state?.cost ?: return@Column
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, top = 8.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            // Twarda spacja, żeby liczba nie rozstała się z jednostką
            val driven = cost.km?.let { ", " + "${Numbers.km(it)} km".replace(' ', '\u00a0') }.orEmpty()
            Text("${state.name}, ${Dates.full(cost.from)} – ${Dates.full(cost.to)}$driven", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
            Column {
                SectionTitle(if (cost.priceGr != null) "Kosztowało Cię" else if (cost.interestGr > 0) "Jazda, utrzymanie i odsetki" else "Jazda i utrzymanie")
                BigNumber("${signed(cost.costGr)} zł", size = 52)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                cost.perMonthGr?.let { Figure(if (it < 0) "− ${Numbers.zloty(-it)} zł" else "${Numbers.zloty(it)} zł", "na miesiąc", Modifier.weight(1f)) }
                cost.perKmGr?.let { Figure("${signed(it)} zł", "na kilometr", Modifier.weight(1f)) }
            }
            if (cost.priceGr != null && cost.undivided) {
                Note("Nie znam kwoty kredytu, więc odsetki są tu policzone w przybliżeniu. Uzupełnij zakup, a policzę je dokładnie.")
                PillButton("Uzupełnij zakup", onPurchase, Modifier.fillMaxWidth(), primary = false, minHeight = 48.dp)
            }
            if (cost.priceGr == null) {
                Note("Podaj, za ile kupiono auto, a policzę też utratę wartości i cały koszt.")
                PillButton("Uzupełnij zakup", onPurchase, Modifier.fillMaxWidth(), minHeight = 48.dp)
            }
            Parts(cost)
            if (cost.priceGr != null) Sources(cost)
        }
    }
}

private val runningColor get() = CategoryLook.of(BuiltInCategories.INSURANCE).ink
private val feesColor get() = CategoryLook.of(BuiltInCategories.ACCESSORIES).ink

/** Znak minus z odstępem, żeby nie zlewał się z cyframi. */
private fun signed(gr: Long) = if (gr < 0) "− ${Numbers.money(-gr)}" else Numbers.money(gr)

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp)) {
        Text(title, color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        content()
    }
}

/** Na co poszły pieniądze; części sumują się do całego kosztu. */
@Composable
private fun Parts(cost: CarCost) = Card("Na co to poszło") {
    val parts = listOf(cost.lossGr to creditColor, cost.feesGr to feesColor, cost.interestGr to App.colors.interest, cost.runningGr to runningColor).filter { it.first > 0 }
    if (parts.size > 1) {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape), Arrangement.spacedBy(3.dp)) {
            parts.forEach { (gr, color) -> Box(Modifier.weight(gr.toFloat()).fillMaxHeight().background(color)) }
        }
    }
    cost.priceGr?.let { price ->
        Part(if (cost.lossGr < 0) "Wzrost wartości" else "Utrata wartości", cost.lossGr, creditColor)
        val sale = cost.saleGr
        val sold = if (sale == null) "Kupione za ${Numbers.money(price)} zł" else "Z ${Numbers.money(price)} zł na ${Numbers.money(sale)} zł"
        val taken = if (cost.takenOverGr > 0) ". Dług ${Numbers.money(cost.takenOverGr)} zł nie jest już Twój" + if (sale != null) " i jest częścią tej ceny" else "" else ""
        Detail(sold + taken)
    }
    if (cost.feesGr > 0) Part(if (cost.undivided) "Odsetki i opłaty" else "Opłaty przy zakupie", cost.feesGr, feesColor)
    if (cost.interestGr > 0) Part("Odsetki od kredytu", cost.interestGr, App.colors.interest)
    Part("Jazda i utrzymanie", cost.runningGr, runningColor)
    cost.running.forEach { Detail(it.name, Numbers.money(it.amountGr)) }
}

/** Jak ten koszt wynika z historii. */
@Composable
private fun Sources(cost: CarCost) = Card("Skąd ta kwota") {
    Sum("Wszystkie wydatki", cost.spentGr)
    if (cost.missingGr > 0) Sum("Część ceny, której nie ma w historii", cost.missingGr)
    if (cost.futureGr > 0) Sum("Raty, które jeszcze spłacisz", cost.futureGr)
    if (cost.soldDebtGr > 0) Sum("Dług przejęty w cenie auta", cost.soldDebtGr)
    cost.saleGr?.let { Sum("Cena sprzedaży", -it) }
    HorizontalDivider(color = App.colors.line)
    Sum("Koszt auta", cost.costGr, FontWeight.Bold)
}

@Composable
private fun Sum(label: String, gr: Long, weight: FontWeight = FontWeight.SemiBold) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp)
        Text("${signed(gr)} zł", color = App.colors.ink, fontSize = 17.sp, fontWeight = weight)
    }
}

@Composable
private fun Part(label: String, gr: Long, color: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Text(label, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp)
        Text("${signed(gr)} zł", color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Detail(text: String, value: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 22.dp), Arrangement.spacedBy(10.dp)) {
        Text(text, Modifier.weight(1f), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        if (value != null) Text(value, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        BigNumber(value, size = 26)
        Text(label, color = App.colors.secondary, fontSize = 15.sp)
    }
}
