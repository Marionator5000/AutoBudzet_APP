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
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Purchase
import pl.autobudzet.core.purchase

data class PurchaseUiState(val purchase: Purchase, val loan: Loan?)

class PurchaseViewModel(private val repository: EntryRepository) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<PurchaseUiState?> = combine(repository.entries, repository.categories, repository.loan) { entries, categories, loan ->
        PurchaseUiState(purchase(entries, categories), loan)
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
