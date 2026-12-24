package pl.autobudzet.app.ui.purchase

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.CarEntries
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.car.KnownPurchase
import pl.autobudzet.app.ui.car.PaidReview
import pl.autobudzet.app.ui.car.PaidRow
import pl.autobudzet.app.ui.car.PurchaseFields
import pl.autobudzet.app.ui.car.PurchaseForm
import pl.autobudzet.app.ui.car.PurchaseKind
import pl.autobudzet.app.ui.car.PurchaseMath
import pl.autobudzet.app.ui.car.REVIEW_TITLE
import pl.autobudzet.app.ui.car.reviewLabel
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Divide
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.due
import pl.autobudzet.core.installmentsUntil
import pl.autobudzet.core.plural

data class PurchaseFormUiState(
    val form: PurchaseForm = PurchaseForm(), val ready: Boolean = false, val changed: Boolean = false, val known: KnownPurchase? = null,
    val problem: String? = null,
    /** Raty zapłacone przed ich założeniem w aplikacji; do sprawdzenia, gdy jakieś są nowe ([toReview]). */
    val paid: List<PaidRow> = emptyList(), val nextGr: Long? = null, val nextDate: LocalDate? = null, val toReview: Boolean = false,
    val unrecognised: List<Expense> = emptyList(),
    /** Ile rat z historii zmieni się na kredyt i odsetki; trzeba o to zapytać. */
    val toDivide: Int = 0,
    /** Podział był, ale zmieniła się kwota kredytu. */
    val again: Boolean = false,
    val save: EntrySaveState = EntrySaveState.Editing,
)

/** Uzupełnienie zakupu auta, które już jest w aplikacji. Zaczyna od tego, co wynika z historii i rat. */
class PurchaseFormViewModel(saved: SavedStateHandle, private val repository: EntryRepository, private val today: () -> LocalDate = LocalDate::now) :
    FormViewModel<PurchaseForm>(saved, PurchaseForm.serializer()) {

    val state: StateFlow<PurchaseFormUiState> = combine(form, repository.current, repository.loan, saving) { form, current, loan, saving ->
        if (form == null || current == null) return@combine PurchaseFormUiState()
        val known = KnownPurchase(current.car.installmentsUntil(today()), current.entries, loan)
        val math = PurchaseMath(form, known)
        val due = if (form.kind != PurchaseKind.LOAN || math.problem != null) null else math.due()
        PurchaseFormUiState(
            form, true, isChanged(form), known, math.problem,
            math.rows, if (math.rows.isEmpty()) null else math.nextGr, math.nextDate, math.toReview, math.unrecognised,
            toDivide = due?.divided?.size ?: 0, again = math.divide == Divide.ALL, save = saving,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PurchaseFormUiState())

    init {
        start {
            val current = repository.current.filterNotNull().first()
            val known = KnownPurchase(current.car.installmentsUntil(today()), current.entries, repository.loan.first())
            PurchaseForm(
                kind = if (known.paidGr > 0 && known.loan == null) PurchaseKind.CASH else PurchaseKind.LOAN, price = current.car.bought?.priceGr?.let(Numbers::money).orEmpty(),
                date = (current.car.bought?.date ?: firstPayment(current.entries))?.toString(),
                credit = known.loan?.credit?.amountGr?.let(Numbers::money).orEmpty(),
                amount = known.loan?.amountGr?.let(Numbers::money).orEmpty(), count = known.loan?.count?.toString().orEmpty(),
            )
        }
    }

    fun change(change: (PurchaseForm) -> PurchaseForm) = edit(change)

    fun save() {
        val form = currentForm ?: return
        val now = state.value
        if (!now.ready || PurchaseMath(form, now.known!!).problem != null) return
        submit {
            val current = repository.current.filterNotNull().first()
            val result = PurchaseMath(form, KnownPurchase(current.car.installmentsUntil(today()), current.entries, repository.loan.first())).result(startKm(current, LocalDate.parse(form.date)))
            repository.savePurchase(current.car.copy(bought = result.bought), result.payments, result.loan, result.divide, today(), result.reviewed)
        }
    }

    /** Przebieg początkowy bywa z dnia instalacji, a nie zakupu, więc trafia do wpisu tylko wtedy, gdy zgadza się z resztą historii. */
    private fun startKm(current: CarEntries, date: LocalDate): Int? = current.car.startOdometerKm.takeIf { start ->
        current.entries.none { entry -> entry.odometerKm?.let { if (entry.date < date) it > start else it < start } == true }
    }

    private fun firstPayment(entries: List<Entry>) = entries.filterIsInstance<Expense>()
        .filter { entry -> entry.items.any { it.categoryId == BuiltInCategories.CAR_PRICE || it.categoryId == BuiltInCategories.OWN_PAYMENT } }.minOfOrNull { it.date }
}

@Composable
fun PurchaseFormScreen(model: PurchaseFormViewModel, today: LocalDate = LocalDate.now(), onLeave: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onLeave() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    val reviewing = state.form.reviewing && state.toReview
    val close = { model.change { it.copy(reviewing = false) } }
    BackHandler(reviewing, close)
    // Lista zaczyna się od góry, a pytanie o niezapisane zmiany jest dopiero przy wyjściu z formularza
    key(reviewing) {
        FormScaffold(
            if (reviewing) REVIEW_TITLE else "Zakup", state.changed && !reviewing, problem, !state.ready || state.problem != null, doubt = null, if (reviewing) close else onLeave,
            onSave = { if (state.toReview && !reviewing) model.change { it.copy(reviewing = true) } else if (state.toDivide > 0) asking = true else model.save() },
            saveLabel = if (reviewing) reviewLabel(state.paid, "Zapisz") else if (state.toReview) "Dalej: sprawdź raty" else "Zapisz",
        ) {
            val known = state.known ?: return@FormScaffold
            if (reviewing) {
                PaidReview(state.paid, state.nextGr, state.nextDate, state.unrecognised) { change -> model.change { it.with(change, state.paid.last().number) } }
                return@FormScaffold
            }
            val kinds = if (known.loan != null) listOf(PurchaseKind.LOAN) else listOf(PurchaseKind.CASH, PurchaseKind.LOAN)
            PurchaseFields(state.form, known, kinds, today, model::change)
        }
    }
    if (asking) {
        val count = plural(state.toDivide, "ratę", "raty", "rat")
        Question(
            if (state.again) "Podzielić od nowa $count z historii?" else "Podzielić $count z historii?",
            (if (state.again) "Zmieniła się kwota kredytu, więc odsetki policzą się jeszcze raz, także te poprawione ręcznie. " else "Każda będzie miała osobno kredyt i odsetki. ") +
                "Kwoty rat, daty i suma się nie zmienią.",
            "Podziel i zapisz", "Wróć", onYes = { asking = false; model.save() },
        ) { asking = false }
    }
}
