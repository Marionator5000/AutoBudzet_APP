package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Category
import pl.autobudzet.core.Cover
import pl.autobudzet.core.Dates
import pl.autobudzet.core.InstallmentChange
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Suggestion
import pl.autobudzet.core.isDivided
import pl.autobudzet.core.mainId
import pl.autobudzet.core.plural

/** [onList] otwiera listę wszystkich kategorii dla otwartej pozycji, [onJobs] listę prac z faktury, a [amount] to pole kwoty, od którego zaczyna się pisanie. */
@Composable
fun ExpenseFields(state: ExpenseUiState, today: LocalDate, on: ExpenseInput, amount: FocusRequester = remember { FocusRequester() }, onJobs: () -> Unit = {}, onList: () -> Unit) {
    if (state.plan != null || state.form.stored != null) InstallmentFields(state, today, on) else Column(verticalArrangement = Arrangement.spacedBy(FIELD_GAP)) { ItemsFields(state, today, on, amount, onJobs, onList) }
}

@Composable
private fun ItemsFields(state: ExpenseUiState, today: LocalDate, on: ExpenseInput, amount: FocusRequester, onJobs: () -> Unit, onList: () -> Unit) {
    val form = state.form
    val item = form.items.first()
    val category = state.categories.find { it.id == item.categoryId }
    DayField(LocalDate.parse(form.date), form.time, today, on::setDate, on::setTime)
    AmountRow({ CategoryIcon(category) }) { all ->
        when {
            form.whole != null -> AmountLine(form.whole, on::setWhole, all, amount, error = form.whole.isNotBlank() && Numbers.parse(form.whole, 2) == null)
            form.single -> AmountLine(item.amount, on::setAmount, all, amount, error = item.amount.isNotBlank() && item.amountGr == null)
            else -> {
                val typed = form.total.isNotBlank()
                AmountLine(
                    form.total, on::setTotal, all, amount, error = typed && Numbers.parse(form.total, 2) == null, label = if (typed) "Razem, zł" else "Razem, zł (policzone)",
                    computed = state.total.takeIf { !typed && form.items.any { it.amountGr != null } },
                )
            }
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
    if (form.single) {
        mileage()
        TextLine("Gdzie", form.place, on::setPlace, last = category == null)
        if (category != null) TextLine("Opis", item.text, on::setText, last = true)
    } else {
        Column {
            mileage()
            NumberRow("Gdzie") { NumberLine("Gdzie", form.place, on::setPlace, "", it, size = 20, keyboard = KeyboardType.Text) }
        }
        Items(state, on, onList)
    }
    // Części i prace z faktury zaznacza się z listy, a przy innych wydatkach pozycję opisuje się własnymi słowami
    val service = form.items.any { mainId(it.categoryId ?: return@any false, state.categories) == BuiltInCategories.SERVICE }
    PillButton("Dodaj pozycję", if (service) onJobs else on::addItem, Modifier.padding(horizontal = 10.dp), primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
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

/** Wszystkie pozycje z kwotami, jedna pod drugą; dotknięcie nazwy pokazuje pod nią opis i kategorię. */
@Composable
private fun Items(state: ExpenseUiState, on: ExpenseInput, onList: () -> Unit) {
    val form = state.form
    val rest = form.restGr
    val unpriced = form.items.count { it.isUnpriced }
    Column {
        form.items.forEachIndexed { i, item ->
            val open = i == form.open && (form.expanded || item.categoryId == null)
            ItemRow(
                item, state.categories, open, restGr = rest.takeIf { item.isUnpriced && unpriced == 1 }, last = i == form.items.lastIndex, onAmount = { on.setAmountOf(i, it) },
                onOpen = { on.openItem(i) }, onRemove = { on.removeItem(i) },
            )
            if (open) Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(FIELD_GAP)) { OpenItem(item, state, on, onList) }
        }
        if (rest != null && rest > 0 && unpriced > 1) {
            Text("Zostaje ${Numbers.money(rest)} zł bez podziału na pozycje", Modifier.padding(vertical = 6.dp), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

/** Opis i kategoria pozycji. */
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

/** Nazwa pozycji i jej kwota na kresce. [restGr] to kwota policzona z sumy na fakturze. */
@Composable
private fun ItemRow(
    item: ItemForm, categories: List<Category>, open: Boolean, restGr: Long?, last: Boolean, onAmount: (String) -> Unit, onOpen: () -> Unit, onRemove: () -> Unit,
) {
    val name = jobName(item, categories) ?: "Nowa pozycja"
    val detail = if (restGr != null) "reszta z sumy, policzona" else if (open) null else jobDetail(item, categories)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).clip(AppShape).clickable(onClickLabel = if (open) "Schowaj opis i kategorię" else "Pokaż opis i kategorię", onClick = onOpen).heightIn(min = 48.dp).padding(vertical = 4.dp),
            Arrangement.Center,
        ) {
            Text(name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp)
            if (detail != null) Text(detail, color = App.colors.secondary, fontSize = 13.sp, lineHeight = 16.sp)
        }
        NumberLine(
            "Kwota: $name", item.amount, onAmount, "zł", Modifier.weight(0.75f), size = 22, minWidth = 96.dp, computed = restGr?.let(Numbers::money),
            error = item.amount.isNotBlank() && item.amountGr == null, last = last,
        )
        IconButton(onRemove, Modifier.size(40.dp)) { Icon(AppIcons.Close, "Usuń: $name", Modifier.size(20.dp), App.colors.secondary) }
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 6.dp), color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
