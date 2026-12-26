package pl.autobudzet.app.ui.purchase

import android.database.SQLException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Bought
import pl.autobudzet.core.Forecast
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Purchase
import pl.autobudzet.core.Repaid
import pl.autobudzet.core.ScheduleRow
import pl.autobudzet.core.forecast
import pl.autobudzet.core.paidPoints
import pl.autobudzet.core.plural
import pl.autobudzet.core.purchase
import pl.autobudzet.core.repaid
import pl.autobudzet.core.schedule

/** [repaid] jest puste, dopóki nie podano kwoty kredytu. */
data class PurchaseUiState(
    val purchase: Purchase, val loan: Loan?, val bought: Bought? = null, val repaid: Repaid? = null,
    /** Dawne auto, którego rat już nikt nie spłaca: plan zostaje, ale nowe nie dochodzą. */
    val stopped: Boolean = false,
    /** Co będzie dalej; puste razem z [repaid]. */
    val forecast: Forecast? = null,
    val schedule: List<ScheduleRow> = emptyList(),
    /** Czy jest już wpłata, po której można podać kwotę z banku. */
    val checkable: Boolean = false,
) {
    /** Ile rat naprawdę zostało, gdy nadpłata skróciła kredyt; inaczej puste. */
    val sooner: Int? get() = loan?.let { forecast?.installments?.takeIf { left -> left < it.count - it.added } }

    val progress: String
        get() = loan?.run { sooner?.let { "${plural(added, "zapłacona", "zapłacone", "zapłaconych")}, zostało $it" } ?: "$added z $count zapłaconych" }.orEmpty()
}

class PurchaseViewModel(private val repository: EntryRepository) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<PurchaseUiState?> = combine(repository.current, repository.categories, repository.loan) { current, categories, loan ->
        val (car, entries) = current ?: return@combine null
        PurchaseUiState(purchase(entries, categories), loan, car.bought, loan?.repaid(entries), car.former?.repaying == false, loan?.forecast(entries), loan?.schedule(entries).orEmpty(), loan?.paidPoints(entries).orEmpty().isNotEmpty())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun finish() {
        val loan = state.value?.loan ?: return
        viewModelScope.launch {
            try {
                repository.deleteLoan(loan.carId)
            } catch (_: SQLException) {
                // Raty zostają na ekranie, więc widać, że się nie udało
            }
        }
    }
}
