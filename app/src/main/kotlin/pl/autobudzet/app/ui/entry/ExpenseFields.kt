package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.autobudzet.app.ui.car.SplitBar
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.purchase.SplitRow
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryBand
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.NumberLine
import pl.autobudzet.app.ui.theme.NumberRow
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.app.ui.theme.TextLine
import pl.autobudzet.core.Category
import pl.autobudzet.core.Cover
import pl.autobudzet.core.Dates
import pl.autobudzet.core.InstallmentChange
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Suggestion
import pl.autobudzet.core.isDivided
import pl.autobudzet.core.plural

/** [onList] otwiera listę wszystkich kategorii dla otwartej pozycji, a [amount] to pole kwoty, od którego zaczyna się pisanie. */
@Composable
fun ExpenseFields(state: ExpenseUiState, today: LocalDate, on: ExpenseInput, amount: FocusRequester = remember { FocusRequester() }, onList: () -> Unit) {
    if (state.plan != null || state.form.stored != null) InstallmentFields(state, today, on) else Column(verticalArrangement = Arrangement.spacedBy(FIELD_GAP)) { ItemsFields(state, today, on, amount, onList) }
}

@Composable
private fun ItemsFields(state: ExpenseUiState, today: LocalDate, on: ExpenseInput, amount: FocusRequester, onList: () -> Unit) {
    val form = state.form
    val item = form.items.first()
    val category = state.categories.find { it.id == item.categoryId }
    DayField(LocalDate.parse(form.date), form.time, today, on::setDate, on::setTime)
    AmountRow({ CategoryIcon(category) }) { all ->
        when {
            form.whole != null -> AmountLine(form.whole, on::setWhole, all, amount, error = form.whole.isNotBlank() && Numbers.parse(form.whole, 2) == null)
            form.single -> AmountLine(item.amount, on::setAmount, all, amount, error = item.amount.isNotBlank() && item.amountGr == null)
            else -> Box(all.semantics(mergeDescendants = true) { contentDescription = "Razem, zł"; stateDescription = state.total }, Alignment.CenterEnd) { BigNumber("${state.total} zł", size = 50) }
        }
    }
    val mileage = @Composable { MileageRow(form.odometer, on::setOdometer, state.odometerNotice) }
    if (form.whole != null) {
        mileage()
        DividedInstallment(form, state.early, on)
        return
    }
    if (state.installment != null) {
        mileage()
        FieldNote(
            if (state.early) "Gdy zmienisz kwotę albo datę, podział późniejszych rat na kredyt i odsetki policzy się od nowa. Kwoty rat zostaną, także przyszłej." else "Kwotę można poprawić tylko w tej racie. Pozostałe się nie zmienią, a nadpłatę zapiszesz w „Zakup auta i raty”.",
            warning = null, inset = 10.dp,
        )
        return
    }
    if (form.single) {
        // Podkategoria jest w tytule, a tu jej kategoria główna; bez podkategorii byłaby to dwa razy ta sama nazwa
        if (category != null) {
            CategoryBand(state.categories.find { it.id == category.parentId }?.name.orEmpty(), CategoryLook.of(category.parentId ?: category.id), onChange = onList)
            if (item.isPolicy) Covers(item.covers, on::toggleCover)
        } else {
            Unplaced(item, state, on, onList)
        }
    }
    mileage()
    TextLine("Gdzie", form.place, on::setPlace, last = form.single && category == null)
    if (!form.single) {
        form.items.forEachIndexed { i, it -> if (i == form.open) OpenItem(it, state, on, onList) else ItemRow(it, state.categories, { on.openItem(i) }) { on.removeItem(i) } }
    } else if (category != null) {
        TextLine("Opis", item.text, on::setText, last = true)
    }
    PillButton("Dodaj pozycję", on::addItem, Modifier.padding(horizontal = 10.dp), primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
}

/** Pozycja, która nie ma jeszcze kategorii: opis własnymi słowami i propozycje do niego. */
@Composable
private fun Unplaced(item: ItemForm, state: ExpenseUiState, on: ExpenseInput, onList: () -> Unit) {
    TextLine("Co to było?", item.text, on::setText, placeholder = "np. klocki, myjnia")
    if (state.suggestions.isNotEmpty()) SectionTitle(if (state.suggestions.size > 1) "Które z nich?" else "Pasuje do")
    state.suggestions.forEach { SuggestionCard(it) { on.pick(it) } }
    PillButton("Wybierz z listy", onList, primary = false, minHeight = 48.dp)
}

/** Rata obecnego planu. Kwota jest pierwsza, bo przy zmiennej stopie to ona się zmienia. */
@Composable
private fun InstallmentFields(state: ExpenseUiState, today: LocalDate, on: ExpenseInput) {
    val form = state.form
    val plan = state.plan
    FieldBox("Kwota, zł", form.whole ?: form.items[0].amount, if (form.whole != null) on::setWhole else on::setAmount, keyboard = KeyboardType.Decimal, big = true)
    plan?.change?.let { change ->
        if (change.isLast || change.following > 0) LastingRow(form.lasting, plan, change, on::setLasting) else FieldNote("Zmieni się tylko ta rata, bo następne mają inną kwotę.", warning = null)
        if (change.others.any { it.isDivided && it.date > change.entry.date }) FieldNote("Podział późniejszych rat na kredyt i odsetki policzy się od nowa, także poprawiony ręcznie.", warning = null)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField("Data", LocalDate.parse(form.date), today, on::setDate, Modifier.weight(1f))
        FieldBox("Przebieg, km", form.odometer, on::setOdometer, Modifier.weight(1f), KeyboardType.Number)
    }
    OdometerNote(state.odometerHint, state.odometerNotice)
    if (form.whole == null) return
    FieldBox("W tym odsetki, zł", form.items[1].amount, on::setInterest, keyboard = KeyboardType.Decimal, computed = plan?.interestGr?.let(Numbers::money), last = true)
    val gr = Numbers.parse(form.whole, 2) ?: return
    val interest = plan?.interestGr ?: return
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp)) {
        SplitRow("Kredyt", gr - interest, creditColor)
        SplitRow("Odsetki", interest, App.colors.accent)
        SplitBar(gr - interest, interest)
    }
    plan.leftGr?.let { left ->
        Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(5.dp)) {
            Text("Po tej racie zostanie", color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            BigNumber("${Numbers.money(left)} zł", size = 32)
            plan.lastDate?.let { Text("${plural(plan.remaining, "rata", "raty", "rat")}, do ${Dates.full(it)}", color = App.colors.secondary, fontSize = 15.sp) }
        }
    }
    FieldNote("Kredyt i odsetki liczą się same z kwoty raty. Gdy bank podał inny podział, popraw odsetki.", warning = null)
}

@Composable
private fun LastingRow(lasting: Boolean, plan: InstallmentPlan, change: InstallmentChange, onChange: (Boolean) -> Unit) {
    // Twarda spacja, żeby kwota nie łamała się w połowie
    fun zl(gr: Long) = "${Numbers.money(gr)} zł".replace(' ', '\u00a0')
    val before = zl(plan.beforeGr)
    val detail = when {
        !lasting -> "Zmieni się tylko ta rata." + if (plan.nextDate != null) " Następna, ${Dates.full(plan.nextDate)}, będzie za ${zl(plan.nextGr)}." else ""
        change.following > 0 -> "Zmienią się też późniejsze raty z historii: ${change.following}. Dotąd $before."
        plan.nextDate != null -> "Dotąd $before. Następna, ${Dates.full(plan.nextDate)}, będzie za ${zl(plan.nextGr)}."
        else -> "Dotąd $before."
    }
    CheckRow(if (change.following > 0) "Następne raty też takie" else "Od teraz taka rata co miesiąc", lasting, onChange, detail = detail)
}

/** Przy spłacie całości, w formularzu i w podglądzie. */
const val PAID_OFF_NOTE = "Kredyt jest spłacony, więc raty nie dochodzą. Po usunięciu tego wpisu zaczną znowu dochodzić."

/** Rata podzielona na kredyt i odsetki. */
@Composable
private fun DividedInstallment(form: ExpenseForm, early: Boolean, on: ExpenseInput) {
    val (credit, interest) = form.items
    NumberRow("W tym odsetki") {
        NumberLine("W tym odsetki, zł", interest.amount, on::setInterest, "zł", it, hint = "0,00", error = interest.amount.isNotBlank() && interest.amountGr == null, last = true)
    }
    val creditGr = credit.amountGr
    if (creditGr != null) {
        val interestGr = interest.amountGr ?: 0
        Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp)) {
            SplitRow("Kredyt", creditGr, creditColor)
            SplitRow("Odsetki", interestGr, App.colors.accent)
            SplitBar(creditGr, interestGr)
        }
    }
    FieldNote(
        if (early) PAID_OFF_NOTE else "Podział liczy się sam. Gdy bank podał inny, popraw odsetki, a następne raty policzą się od nowa.",
        warning = null,
    )
}

/** Pozycja otwarta do pisania, jedna z kilku. */
@Composable
private fun OpenItem(item: ItemForm, state: ExpenseUiState, on: ExpenseInput, onList: () -> Unit) {
    val category = state.categories.find { it.id == item.categoryId }
    if (category != null) {
        CategoryCard(category, state.categories.find { it.id == category.parentId }?.name, "Zmień", picked = true, onClick = onList)
        if (item.isPolicy) Covers(item.covers, on::toggleCover)
        TextLine("Opis", item.text, on::setText)
    } else {
        Unplaced(item, state, on, onList)
    }
    NumberRow("Kwota", trailing = { IconButton({ on.removeItem(state.form.open) }) { Icon(AppIcons.Close, "Usuń pozycję", tint = App.colors.secondary) } }) {
        NumberLine("Kwota, zł", item.amount, on::setAmount, "zł", it, error = item.amount.isNotBlank() && item.amountGr == null, last = true)
    }
}

/** Co obejmuje ubezpieczenie; można zaznaczyć kilka, a cena jest jedna. */
@Composable
private fun Covers(picked: Set<Cover>, onToggle: (Cover) -> Unit) {
    SectionTitle("Co obejmuje?")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Cover.entries.forEach { cover ->
            val on = cover in picked
            Chip(if (on) "✓ ${cover.label}" else cover.label, on, Modifier.semantics { selected = on; contentDescription = cover.label }) { onToggle(cover) }
        }
    }
}

@Composable
fun SuggestionCard(suggestion: Suggestion, onPick: () -> Unit) {
    val main = suggestion.main.name.takeIf { suggestion.main.id != suggestion.category.id }
    // Dawny opis zastąpi wpisany tekst, więc widać go przed wyborem
    val before = suggestion.description?.takeIf { suggestion.remembered }?.let { "Opis: $it" }
    CategoryCard(suggestion.category, listOfNotNull(main, suggestion.hint, before).joinToString("\n").ifEmpty { null }, action = null, picked = false, onPick)
}

@Composable
private fun CategoryCard(category: Category, text: String?, action: String?, picked: Boolean, onClick: () -> Unit) {
    val look = CategoryLook.of(category.parentId ?: category.id)
    Row(
        Modifier.fillMaxWidth().clip(AppShape).background(if (picked) look.back else App.colors.card).clickable(onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        RoundIcon(AppIcons.of(category.id, category.parentId), look, back = if (picked) App.colors.background else look.back)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(category.name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
            if (text != null) Text(text, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 19.sp)
        }
        if (action != null) Text(action, color = App.colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Zwinięta pozycja; dotknięcie otwiera ją do poprawy. */
@Composable
private fun ItemRow(item: ItemForm, categories: List<Category>, onOpen: () -> Unit, onRemove: () -> Unit) {
    val category = categories.find { it.id == item.categoryId }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Popraw pozycję", onClick = onOpen).heightIn(min = 64.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            CategoryIcon(category, 40.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(itemName(item, categories) ?: "Pusta pozycja", color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                val main = categories.find { it.id == category?.parentId } ?: category
                Text(main?.name ?: "bez kategorii", color = if (main == null) App.colors.accentInk else App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
            }
            Text(item.amountGr?.let(Numbers::money) ?: "–", color = App.colors.ink, fontSize = 24.sp, letterSpacing = (-0.02).em)
            IconButton(onRemove) { Icon(AppIcons.Close, "Usuń: ${itemName(item, categories) ?: "pusta pozycja"}", tint = App.colors.secondary) }
        }
        HorizontalDivider(color = App.colors.line)
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 6.dp), color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
