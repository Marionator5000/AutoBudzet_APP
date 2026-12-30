package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.quietly
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Category
import pl.autobudzet.core.CategorySuggester
import pl.autobudzet.core.Cover
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Frequent
import pl.autobudzet.core.History
import pl.autobudzet.core.InstallmentChange
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.ParkingTicket
import pl.autobudzet.core.Policy
import pl.autobudzet.core.ServiceJobs
import pl.autobudzet.core.SpokenExpense
import pl.autobudzet.core.SpokenInvoice
import pl.autobudzet.core.SpokenItem
import pl.autobudzet.core.Suggestion
import pl.autobudzet.core.changeInstallment
import pl.autobudzet.core.installment
import pl.autobudzet.core.installmentsAfter
import pl.autobudzet.core.isDivided
import pl.autobudzet.core.isEarly
import pl.autobudzet.core.isPayOff
import pl.autobudzet.core.mainId
import pl.autobudzet.core.numberOf
import pl.autobudzet.core.retyped
import pl.autobudzet.core.schedule
import pl.autobudzet.core.withCurrentCount

/** [text] to pole „Co to było?”, a po wybraniu kategorii zostaje opisem. */
@Serializable
data class ItemForm(
    val text: String = "", val amount: String = "", val categoryId: Long? = null,
    /** Co obejmuje ubezpieczenie; przy innej kategorii bez znaczenia. */
    val covers: Set<Cover> = emptySet(),
) {
    val isBlank get() = text.isBlank() && amount.isBlank() && categoryId == null
    val amountGr: Long? get() = Numbers.parse(amount, 2)
    /** Pozycja z faktury, przy której nie wpisano ceny. */
    val isUnpriced get() = !isBlank && amount.isBlank()
    val isPolicy get() = categoryId == BuiltInCategories.POLICY
    val description: String? get() = if (isPolicy) Policy(covers, text).text else text.trim().ifEmpty { null }

    /** Kategoria razem z opisem; w opisie ubezpieczenia jest też jego zakres. */
    fun placed(categoryId: Long, description: String?): ItemForm {
        if (categoryId != BuiltInCategories.POLICY) return copy(categoryId = categoryId, text = description ?: text)
        val policy = Policy.of(description ?: text)
        return copy(categoryId = categoryId, text = policy.note, covers = policy.covers.ifEmpty { covers })
    }
}

@Serializable
data class ExpenseForm(
    val date: String,
    val time: String = "",
    /** Godzina podpowiedziana przy otwarciu nowego wpisu; w poprawianym jest pusta. */
    val suggestedTime: String = "",
    val odometer: String = "",
    val place: String = "",
    val items: List<ItemForm> = listOf(ItemForm()),
    /** Pozycja, której dotyczą opis i kategoria; przy kilku widać je dopiero, gdy jest [expanded]. */
    val open: Int = 0,
    val expanded: Boolean = false,
    /** Suma z faktury przy kilku pozycjach; pusta, gdy wynika z ich kwot. */
    val total: String = "",
    /** Kwota całej raty; pusta we wpisie, który nie jest ratą podzieloną na kredyt i odsetki. */
    val whole: String? = null,
    /** Kredyt z wpisu o spłacie całości: poprawka kwoty zmienia odsetki, a nie jego. */
    val principal: String? = null,
    /** Kwota i odsetki raty sprzed poprawek; wypełnione w racie obecnego planu. */
    val stored: String? = null,
    val storedInterest: String = "",
    /** Bank zmienił ratę na stałe, a nie tylko tę jedną. */
    val lasting: Boolean = true,
) {
    /** Zwykły wydatek ma jedną pozycję i jej kwota jest na górze formularza. */
    val single get() = items.size == 1

    /** Ile z sumy zostaje na pozycje bez kwoty; puste, gdy nie ma sumy, takich pozycji albo któraś liczba jest nieczytelna. */
    val restGr: Long?
        get() {
            val all = Numbers.parse(total, 2) ?: return null
            if (single || items.none { it.isUnpriced } || items.any { it.amount.isNotBlank() && it.amountGr == null }) return null
            return (all - items.sumOf { it.amountGr ?: 0 }).takeIf { it >= 0 }
        }
}

data class ExpenseUiState(
    val form: ExpenseForm,
    val ready: Boolean = false,
    val changed: Boolean = false,
    /** Podkategoria, a przy kilku pozycjach ich kategoria główna albo, gdy jest więcej niż jedna, nazwy jak potem w historii; [installment] ma pierwszeństwo. */
    val title: String = "",
    val categories: List<Category> = emptyList(),
    val suggester: CategorySuggester = CategorySuggester(emptyList(), emptyList()),
    /** Propozycje do otwartej pozycji, dopóki nie ma ona kategorii. */
    val suggestions: List<Suggestion> = emptyList(),
    val odometerNotice: OdometerNotice? = null,
    val lastKm: Int? = null,
    /** Miejsca z wcześniejszych opłat za parking. */
    val parkings: List<String> = emptyList(),
    /** Suma pozycji, gdy nikt nie wpisał jej z faktury. */
    val total: String = "0,00",
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
    /** „Rata 13 z 60”, gdy to rata dodana automatycznie; formularz pyta wtedy tylko o przebieg i kwotę. */
    val installment: String? = null,
    /** Nadpłata albo spłata całości, a nie zwykła rata. */
    val early: Boolean = false,
    /** Rata obecnego planu: co się zmieni razem z jej kwotą i co po niej zostanie. */
    val plan: InstallmentPlan? = null,
) {
    val canSave get() = ready && problem == null
}

/**
 * [interestGr] to odsetki tej raty, a [leftGr], [remaining] i [lastDate] mówią, ile po niej zostanie; bez kwoty kredytu są puste.
 * [nextGr] i [nextDate] to następna rata, a [change] jest puste, dopóki kwota jest taka jak zapisana.
 */
data class InstallmentPlan(
    val interestGr: Long?, val leftGr: Long?, val remaining: Int, val lastDate: LocalDate?, val beforeGr: Long, val nextGr: Long, val nextDate: LocalDate?, val change: InstallmentChange?,
)

interface ExpenseInput {
    fun setDate(date: LocalDate)
    fun setTime(time: LocalTime?)
    fun setOdometer(text: String)
    fun setPlace(text: String)

    /** Tekst, kwota i kategoria dotyczą otwartej pozycji. */
    fun setText(text: String)
    fun setAmount(text: String)

    /** Dotyczą raty podzielonej na kredyt i odsetki: kredyt to zawsze reszta. */
    fun setWhole(text: String)
    fun setInterest(text: String)

    /** Czy zmieniona kwota dotyczy też następnych rat. */
    fun setLasting(lasting: Boolean)
    fun pick(suggestion: Suggestion)
    /** [description] puste zostawia dotychczasowy opis. */
    fun setCategory(id: Long, description: String? = null)

    /** Zaznacza albo odznacza część ubezpieczenia. */
    fun toggleCover(cover: Cover)

    /** Dodaje własną podkategorię i od razu ją wybiera; gdy taka już jest, wybiera istniejącą. */
    fun addCategory(name: String, parentId: Long)
    fun addItem()

    /** Pokazuje opis i kategorię pozycji albo je chowa. */
    fun openItem(index: Int)
    fun setAmountOf(index: Int, text: String)
    fun setTotal(text: String)

    /** Pozycje zaznaczone na liście prac; te, które już były, przychodzą ze swoimi kwotami. */
    fun setJobs(items: List<ItemForm>)
    fun removeItem(index: Int)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val entryId: Long?,
    private val presetCategory: Long? = null,
    /** Tekst, od którego zaczyna się nowy wpis, na przykład nazwa terminu. */
    private val presetText: String? = null,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : FormViewModel<ExpenseForm>(saved, ExpenseForm.serializer()), ExpenseInput {
    private class Data(val categories: List<Category>, val suggester: CategorySuggester, val loan: Loan?)

    private val data = repository.currentFor(entryId).filterNotNull().flatMapLatest { (car, entries) ->
        combine(repository.categories, repository.loan(car.id)) { categories, loan -> Data(categories, CategorySuggester(categories, Frequent.used(entries)), loan) }
    }

    val state: StateFlow<ExpenseUiState> = combine(form, repository.currentFor(entryId), data, saving) { form, current, data, saving ->
        val car = current?.car
        val entries = current?.entries.orEmpty()
        if (form == null) return@combine ExpenseUiState(ExpenseForm(now().toLocalDate().toString()))
        val km = OdometerInput.parse(form.odometer)
        val date = LocalDate.parse(form.date)
        // Zapisany wpis pokazuje się bez podpowiedzi, dopóki nikt go nie poprawia
        val kept = entryId != null && isAsBefore(form) { it.odometer to it.date }
        val open = form.items[form.open]
        val stored = entries.find { it.id == entryId } as? Expense
        ExpenseUiState(
            form = form, ready = true, changed = isChanged(form), title = title(form, data.categories), categories = data.categories, suggester = data.suggester,
            suggestions = if (open.categoryId == null) data.suggester.suggest(open.text) else emptyList(),
            odometerNotice = if (kept) null else OdometerInput.notice(km, date, entryId, entries, car)?.takeIf { it.suspicious },
            lastKm = OdometerInput.last(date, entryId, entries, car),
            parkings = entries.filterIsInstance<Expense>().filter { entry -> entry.items.any { isParking(it.categoryId) } }.mapNotNull { it.place }.distinct(),
            total = Numbers.money(form.items.sumOf { it.amountGr ?: 0 }), problem = problem(form, data.categories), save = saving,
            installment = stored?.let { data.loan?.withCurrentCount(entries)?.get(it.id) ?: it }?.installment(), early = stored?.isEarly == true,
            plan = if (stored == null || form.stored == null) null else data.loan?.takeIf { it.carId == stored.carId }?.let { plan(form, stored, it, entries, stopped = car?.former?.repaying == false) },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ExpenseUiState(ExpenseForm(now().toLocalDate().toString())))

    init {
        start {
            val expense = entryId?.let { repository.entry(it) } as? Expense
            val loan = expense?.let { repository.loan(it.carId).first() }
            val planned = loan?.numberOf(expense, repository.entriesOf(expense.carId)) != null && (expense.items.size == 1 || expense.isDivided)
            expense?.run {
                ExpenseForm(
                    date.toString(), time?.toString().orEmpty(), odometer = odometerKm?.toString().orEmpty(), place = place.orEmpty(),
                    items = items.map { ItemForm(amount = Numbers.money(it.amountGr)).placed(it.categoryId, it.description.orEmpty()) }.ifEmpty { listOf(ItemForm()) },
                    whole = Numbers.money(amountGr).takeIf { isDivided }, principal = Numbers.money(items[0].amountGr).takeIf { isDivided && isPayOff },
                    stored = Numbers.money(amountGr).takeIf { planned }, storedInterest = if (isDivided) Numbers.money(items[1].amountGr) else "",
                    // Na przyszłość umówiono już inną ratę, więc poprawka tej zwykle jej nie dotyczy
                    lasting = loan == null || loan.amountGr == amountGr || loan.installmentsAfter(date, repository.entriesOf(carId)) > 0,
                ).withUnpriced()
            } ?: ExpenseForm(now().toLocalDate().toString(), EntryTime.suggested(now()), EntryTime.suggested(now()), items = listOf(ItemForm(presetText.orEmpty()).let { if (presetCategory == null) it else it.placed(presetCategory, null) }))
        }
    }

    override fun setDate(date: LocalDate) =
        edit { it.copy(date = date.toString(), time = EntryTime.after(date, now().toLocalDate(), it.time, it.suggestedTime)) }

    /** Wybrana godzina ma zostać po zmianie daty, a usunięta nie wracać, więc podpowiedź już się nie liczy. */
    override fun setTime(time: LocalTime?) = edit { it.copy(time = time?.toString().orEmpty(), suggestedTime = "") }

    override fun setOdometer(text: String) = edit { it.copy(odometer = text) }

    override fun setPlace(text: String) = edit { it.copy(place = text) }

    override fun setText(text: String) = editOpen { it.copy(text = text) }

    override fun setAmount(text: String) = editOpen { it.copy(amount = text) }

    override fun setWhole(text: String) = edit { form ->
        val principal = form.principal?.let { Numbers.parse(it, 2) }
        val whole = Numbers.parse(text, 2)
        form.divided(
            text,
            when {
                principal != null && whole != null -> Numbers.money((whole - principal).coerceAtLeast(0))
                // Odsetki, których nikt nie poprawił, liczą się z nowej kwoty raty
                form.stored != null && form.items[1].amount in listOf("", form.storedInterest) -> if (whole == Numbers.parse(form.stored, 2)) form.storedInterest else ""
                else -> form.items[1].amount
            },
        )
    }

    override fun setInterest(text: String) = edit { it.divided(it.whole.orEmpty(), text) }

    override fun setLasting(lasting: Boolean) = edit { it.copy(lasting = lasting) }

    private fun ExpenseForm.divided(whole: String, interest: String): ExpenseForm {
        val credit = Numbers.parse(whole, 2)?.let { all -> Numbers.parse(interest.ifBlank { "0" }, 2)?.let { all - it } }?.takeIf { it >= 0 }
        return copy(whole = whole, items = listOf(items[0].copy(amount = credit?.let(Numbers::money).orEmpty()), items[1].copy(amount = interest)))
    }

    override fun pick(suggestion: Suggestion) = place { it.placed(suggestion.category.id, suggestion.description.orEmpty()) }

    override fun setCategory(id: Long, description: String?) = place { it.placed(id, description) }

    /** Pozycja z kategorią zwija się do nazwy i kwoty. */
    private fun place(change: (ItemForm) -> ItemForm) {
        editOpen(change)
        edit { it.copy(expanded = false) }
    }

    override fun toggleCover(cover: Cover) = editOpen { it.copy(covers = if (cover in it.covers) it.covers - cover else it.covers + cover) }

    override fun addCategory(name: String, parentId: Long) {
        viewModelScope.launch {
            quietly { repository.addOrFindCategory(name, parentId) }?.let { setCategory(it.id) } ?: failed()
        }
    }

    override fun addItem() = edit { it.copy(items = it.items + ItemForm(), open = it.items.size, expanded = false) }

    override fun openItem(index: Int) = edit { it.copy(open = index, expanded = it.open != index || !it.expanded) }

    override fun setAmountOf(index: Int, text: String) = edit { form -> form.copy(items = form.items.mapIndexed { i, item -> if (i == index) item.copy(amount = text) else item }) }

    override fun setTotal(text: String) = edit { it.copy(total = text) }

    override fun setJobs(items: List<ItemForm>) = edit { it.copy(items = items.ifEmpty { listOf(ItemForm()) }, open = 0, expanded = false).withoutTotal() }

    /** Wypełnia pola tym, co jest na bilecie; czego na nim nie widać, zostaje bez zmian. */
    fun fill(ticket: ParkingTicket) = edit { form ->
        val date = ticket.date ?: LocalDate.parse(form.date)
        form.copy(
            date = date.toString(), time = ticket.start?.toString() ?: EntryTime.after(date, now().toLocalDate(), form.time, form.suggestedTime), place = ticket.place ?: form.place,
            items = form.items.mapIndexed { i, item ->
                // Opis wpisany ręcznie zostaje, a ten z poprzedniego biletu się zmienia
                val text = if (item.text.isBlank() || ParkingTicket.isDescription(item.text)) ticket.description.orEmpty() else item.text
                if (i != form.open) item else item.copy(amount = ticket.amountGr?.let(Numbers::money) ?: item.amount, text = text)
            },
        )
    }

    /** Wypełnia pola tym, co powiedziano; o czym nie było mowy, zostaje bez zmian. [day] to dzień, gdy nie dzisiejszy. */
    fun speak(spoken: SpokenExpense, day: LocalDate? = null) = edit { form ->
        form.copy(
            odometer = spoken.km?.toString() ?: form.odometer, place = spoken.place ?: form.place,
            date = day?.toString() ?: form.date, time = if (day == null) form.time else EntryTime.after(day, now().toLocalDate(), form.time, form.suggestedTime),
            items = form.items.mapIndexed { i, item -> if (i != form.open) item else item.copy(amount = spoken.amountGr?.let(Numbers::money) ?: item.amount, text = spoken.description ?: item.text) },
        )
    }

    /** To samo dla faktury z serwisu: znane pozycje dostają kwoty, a nowe się dopisują. */
    fun speak(spoken: SpokenInvoice) = edit { form ->
        val before = form.items.filterNot { it.isBlank }
        val names = before.map { jobName(it, state.value.categories).orEmpty() }
        val items = before.toMutableList()
        val free = before.indices.toMutableSet()
        spoken.items.forEach { said ->
            val new = said.item(state.value.suggester).copy(amount = said.amountGr?.let(Numbers::money).orEmpty())
            val at = said.rowOf(new, before, names, free)
            if (at == null) items += new else {
                free -= at
                val row = before[at]
                items[at] = if (row.amount.isNotBlank()) row.copy(amount = new.amount.ifEmpty { row.amount }) else {
                    // „Klocki przednie” mówi więcej niż zaznaczone „Klocki”, a „świece” więcej niż sama kategoria „Serwis i naprawy”
                    row.copy(amount = new.amount, text = new.text.ifEmpty { row.text }, categoryId = if (row.text.isBlank()) new.categoryId else row.categoryId)
                }
            }
        }
        val typed = free.find { form.total.isBlank() && spoken.items.isNotEmpty() && before[it].text.isBlank() && before[it].amount.isNotBlank() && before[it].categoryId in WHOLE_INVOICE }
        val sum = typed?.let { wholeOf(items, it, spoken) }
        val all = (spoken.totalGr ?: spoken.plainGr)?.let(Numbers::money)
        val filled = form.copy(
            odometer = spoken.km?.toString() ?: form.odometer, place = spoken.place ?: form.place, items = items.ifEmpty { listOf(ItemForm()) }, total = sum ?: form.total, open = 0, expanded = false,
        ).withoutTotal()
        if (all == null) filled else if (filled.single) filled.copy(items = listOf(filled.items[0].copy(amount = all))) else filled.copy(total = all)
    }

    /**
     * Kwota wpisana, zanim wiadomo było za co ([row]), to zwykle suma całej faktury, a nie jeszcze jedna pozycja. Oddaje tę sumę, a na to, co z niej zostaje
     * po powiedzianych pozycjach, zostawia wiersz bez kwoty. Null, gdy jest mniejsza od nich, więc sumą być nie może.
     */
    private fun wholeOf(items: MutableList<ItemForm>, row: Int, spoken: SpokenInvoice): String? {
        val whole = items[row]
        val others = items.filterIndexed { i, _ -> i != row }
        val sum = others.sumOf { Numbers.parse(it.amount, 2) ?: 0 }
        val typed = Numbers.parse(whole.amount, 2) ?: 0
        val all = spoken.totalGr ?: typed
        val unnamed = whole.categoryId == null || whole.categoryId == BuiltInCategories.SERVICE
        if (spoken.totalGr == null && typed < sum) {
            // Jedna rzecz powiedziana po wpisaniu mniejszej kwoty poprawia tę kwotę
            if (unnamed && others.size == 1) items.removeAt(row)
            return null
        }
        items.removeAt(row)
        if (!unnamed || all > sum && others.none { it.amount.isBlank() }) items += whole.copy(amount = "")
        return Numbers.money(all)
    }

    /** Gdy została jedna pozycja, jej kwota jest na górze, więc suma z faktury nie jest już osobno. */
    private fun ExpenseForm.withoutTotal() = if (!single || total.isBlank()) this else copy(items = listOf(items[0].let { if (it.amount.isBlank()) it.copy(amount = total) else it }), total = "")

    override fun removeItem(index: Int) = edit { form ->
        val left = form.items.filterIndexed { i, _ -> i != index }.ifEmpty { listOf(ItemForm()) }
        form.copy(items = left, open = (if (form.open > index) form.open - 1 else form.open).coerceAtMost(left.lastIndex), expanded = form.expanded && form.open != index && left.size > 1).withoutTotal()
    }

    private fun editOpen(change: (ItemForm) -> ItemForm) =
        edit { form -> form.copy(items = form.items.mapIndexed { i, item -> if (i == form.open) change(item) else item }) }

    fun save() {
        val form = currentForm ?: return
        if (problem(form, state.value.categories) != null) return
        fun String.orNull() = trim().ifEmpty { null }
        val expense = Expense(
            id = entryId ?: 0, carId = 0, date = LocalDate.parse(form.date), odometerKm = OdometerInput.parse(form.odometer),
            items = priced(form).map { ExpenseItem(it.categoryId!!, it.amountGr!!, it.description) }, place = form.place.orNull(),
            time = form.time.ifEmpty { null }?.let(LocalTime::parse),
        )
        submit {
            // Poprawiony wpis zostaje w swoim aucie
            val whole = expense.copy(carId = entryId?.let { repository.entry(it) }?.carId ?: repository.carId())
            if (form.stored != null && Numbers.parse(form.stored, 2) != whole.amountGr) repository.saveInstallment(whole, form.lasting, form.typedInterest) else repository.save(whole)
        }
    }

    /** Odsetki wpisane ręcznie, a nie policzone z kwoty raty. */
    private val ExpenseForm.typedInterest: Boolean get() = whole != null && items[1].amount.isNotBlank()

    private fun plan(form: ExpenseForm, stored: Expense, loan: Loan, entries: List<Entry>, stopped: Boolean): InstallmentPlan? {
        val number = loan.numberOf(stored, entries) ?: return null
        val gr = Numbers.parse(form.whole ?: form.items[0].amount, 2)?.takeIf { it > 0 } ?: return null
        val interest = if (form.whole == null) null else Numbers.parse(form.items[1].amount.ifBlank { "0" }, 2)?.takeIf { it <= gr } ?: return null
        val items = if (interest == null) listOf(stored.items[0].copy(amountGr = gr)) else listOf(stored.items[0].copy(amountGr = gr - interest), stored.items[1].copy(amountGr = interest))
        val edited = stored.copy(date = LocalDate.parse(form.date), odometerKm = OdometerInput.parse(form.odometer), items = items)
        val change = loan.changeInstallment(edited, form.lasting, form.typedInterest, entries)
        val others = change?.others ?: if (edited.items == stored.items) emptyList() else loan.retyped(edited.id, entries.map { if (it.id == edited.id) edited else it })?.second.orEmpty()
        val changed = (others + (change?.entry ?: edited)).associateBy { it.id }
        val now = change?.loan ?: loan
        val rows = now.schedule(entries.map { changed[it.id] ?: it })
        val at = rows.indexOfFirst { it.number == number }
        val later = rows.drop(at + 1).filter { it.number != null }
        val interestNow = (change?.entry ?: edited).items.getOrNull(1)?.amountGr
        return InstallmentPlan(interestNow, rows.getOrNull(at)?.leftGr, later.size, later.lastOrNull()?.date, stored.amountGr, now.amountGr, now.nextDate.takeIf { !stopped && (now.credit == null || later.any { !it.paid }) }, change)
    }

    /** Pusta pozycja dodana na zapas nie przeszkadza w zapisie. */
    private fun filled(form: ExpenseForm) = if (form.whole != null) form.items.map { it.copy(amount = it.amount.ifBlank { "0" }) } else form.items.filterNot { it.isBlank }.ifEmpty { form.items.take(1) }

    /** Odwrotność [priced]: pozycje bez ceny są znowu puste, a reszta wraca do sumy, więc cena wpisana później ją zmniejszy, zamiast powiększyć sumę. */
    private fun ExpenseForm.withUnpriced(): ExpenseForm {
        val rest = items.singleOrNull { it.text == ServiceJobs.UNDIVIDED } ?: return this
        if (items.count { it.amountGr == 0L } < 2) return this
        return copy(items = (items - rest).map { if (it.amountGr == 0L) it.copy(amount = "") else it }, total = Numbers.money(items.sumOf { it.amountGr ?: 0 }))
    }

    /** Pozycje z kwotami: jedna bez ceny dostaje resztę z sumy, a gdy jest ich kilka, reszta jest osobną pozycją. */
    private fun priced(form: ExpenseForm): List<ItemForm> {
        val items = filled(form)
        val rest = form.restGr ?: return items
        val single = items.singleOrNull { it.isUnpriced }
        val all = items.map { if (it.isUnpriced) it.copy(amount = Numbers.money(if (it === single) rest else 0)) else it }
        return if (single != null || rest == 0L) all else all + ItemForm(ServiceJobs.UNDIVIDED, Numbers.money(rest), items.map { mainId(it.categoryId!!, state.value.categories) }.let { mains -> mains.find { it == BuiltInCategories.SERVICE } ?: mains.first() })
    }

    private fun problem(form: ExpenseForm, categories: List<Category>): String? {
        if (form.whole != null) {
            val whole = Numbers.parse(form.whole, 2)
            return when {
                form.whole.isBlank() -> "Wpisz kwotę"
                whole == null -> "Popraw liczbę w polu „Kwota”"
                whole == 0L -> "Kwota musi być większa od zera"
                form.items[0].amount.isBlank() -> "Popraw odsetki: nie mogą być większe niż rata"
                else -> OdometerInput.problem(form.odometer, required = false)
            }
        }
        val items = filled(form)
        val fromItems = items.firstNotNullOfOrNull { item ->
            val of = if (items.size == 1) "" else " pozycji „${jobName(item, categories) ?: (form.items.indexOf(item) + 1)}”"
            when {
                item.amount.isBlank() && form.single -> "Wpisz kwotę"
                item.amount.isBlank() && form.total.isBlank() -> "Wpisz kwotę$of albo sumę z faktury"
                item.amount.isBlank() -> if (item.categoryId == null) "Wybierz kategorię$of" else null
                item.amountGr == null -> if (of.isEmpty()) "Popraw liczbę w polu „Kwota”" else "Popraw kwotę$of"
                item.categoryId == null -> "Wybierz kategorię$of"
                else -> null
            }
        }
        // Za darmo bywa tylko serwis, na przykład przegląd w cenie auta
        val zero = items.none { item -> item.categoryId?.let { mainId(it, categories) } == BuiltInCategories.SERVICE } && items.sumOf { it.amountGr ?: 0 } == 0L
        return fromItems ?: totalProblem(form, items) ?: "Kwota musi być większa od zera".takeIf { zero && form.total.isBlank() } ?: OdometerInput.problem(form.odometer, required = false)
    }
}

private fun title(form: ExpenseForm, categories: List<Category>): String {
    val placed = form.items.filter { it.categoryId != null }
    if (form.single) return categories.find { it.id == placed.firstOrNull()?.categoryId }?.name ?: EntryKind.EXPENSE.label
    // Przy fakturze z jednej kategorii same nazwy pozycji są niżej
    placed.map { mainId(it.categoryId!!, categories) }.distinct().singleOrNull()?.let { main -> return categories.find { it.id == main }?.name ?: EntryKind.EXPENSE.label }
    val items = placed.map { ExpenseItem(it.categoryId!!, it.amountGr ?: 0, it.description) }
    return History.title(Expense(0, 0, LocalDate.parse(form.date), null, items), categories.associateBy { it.id })
}

private fun SpokenItem.item(suggester: CategorySuggester): ItemForm {
    val known = job ?: return ItemForm(name, categoryId = jobPlace(name, suggester))
    return ItemForm(if (name == known.name) known.description.orEmpty() else name, categoryId = known.categoryId)
}

/** Wiersz formularza, o którym mowa; każdy raz. Najpierw ta sama nazwa, potem jedyny z dopiskiem („klocki” to „Klocki przednie”), a na końcu taki bez kwoty. */
private fun SpokenItem.rowOf(new: ItemForm, rows: List<ItemForm>, names: List<String>, free: Set<Int>): Int? =
    free.find { names[it].equals(name, ignoreCase = true) }
        ?: free.filter { names[it].startsWith("$name ", ignoreCase = true) }.singleOrNull()
        ?: free.find { rows[it].amount.isBlank() && (name.startsWith("${names[it]} ", ignoreCase = true) || rows[it].text.isBlank() && rows[it].categoryId in setOf(new.categoryId, BuiltInCategories.SERVICE)) }

/** Parking albo cała kategoria „Parkingi i opłaty drogowe”; przy nich aparat czyta bilet. */
fun isParking(categoryId: Long?) = categoryId == BuiltInCategories.PARKING || categoryId == BuiltInCategories.ROADS

/** Kategorie, pod którymi ktoś wpisuje całą fakturę; null, gdy żadnej jeszcze nie wybrano. */
private val WHOLE_INVOICE = setOf(null, BuiltInCategories.SERVICE, BuiltInCategories.SERVICE_CHECK, BuiltInCategories.REPAIR)

/** Podkategoria własnej pozycji. Czego podpowiedzi nie znają, jest na fakturze z warsztatu serwisem, a nie „Inne”. */
fun jobPlace(text: String, suggester: CategorySuggester): Long =
    suggester.suggest(text).firstOrNull()?.category?.takeIf { (it.parentId ?: it.id) != BuiltInCategories.OTHER }?.id ?: BuiltInCategories.SERVICE

/** Czy pozycje zgadzają się z sumą wpisaną z faktury. */
private fun totalProblem(form: ExpenseForm, items: List<ItemForm>): String? {
    if (form.single || form.total.isBlank()) return null
    val total = Numbers.parse(form.total, 2) ?: return "Popraw liczbę w polu „Razem”"
    val sum = items.sumOf { it.amountGr ?: 0 }
    return when {
        total == 0L -> "Suma musi być większa od zera"
        sum > total -> "Pozycje dają razem ${Numbers.money(sum)} zł, więcej niż suma"
        sum < total && items.none { it.isUnpriced } -> "Do sumy brakuje ${Numbers.money(total - sum)} zł. Popraw kwoty albo sumę"
        else -> null
    }
}

/** Nazwa pozycji na liście: „Filtr oleju”, a nie „Filtry”. Na fakturze z serwisu to, co wpisano, mówi więcej niż podkategoria. */
fun jobName(item: ItemForm, categories: List<Category>): String? {
    val service = item.categoryId?.let { mainId(it, categories) } == BuiltInCategories.SERVICE
    return item.text.trim().takeIf { it.isNotEmpty() && service } ?: itemName(item, categories)
}

/** Co jeszcze wiadomo o pozycji poza [jobName]: opis albo podkategoria. */
fun jobDetail(item: ItemForm, categories: List<Category>): String? {
    val name = jobName(item, categories)
    if (item.categoryId?.let { ServiceJobs.nameOf(ExpenseItem(it, 0, item.description)) } != null) return null
    return (if (item.text.trim() == name) categories.find { it.id == item.categoryId && it.parentId != null }?.name else item.description)?.takeIf { it != name }
}

/** Nazwa zwiniętej pozycji: podkategoria, a bez niej opis. */
fun itemName(item: ItemForm, categories: List<Category>): String? {
    val category = categories.find { it.id == item.categoryId }
    return if (category?.parentId != null) category.name else item.text.trim().ifEmpty { null } ?: category?.name
}
