package pl.autobudzet.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import pl.autobudzet.app.AutoBudzetApp
import pl.autobudzet.app.ui.entry.EntryKind
import pl.autobudzet.app.ui.entry.EntryScreen
import pl.autobudzet.app.ui.entry.ExpenseViewModel
import pl.autobudzet.app.ui.entry.RefuelViewModel
import pl.autobudzet.app.ui.entry.ServiceViewModel
import pl.autobudzet.app.ui.history.HistoryScreen
import pl.autobudzet.app.ui.history.HistoryViewModel
import pl.autobudzet.app.ui.more.CarScreen
import pl.autobudzet.app.ui.more.CarViewModel
import pl.autobudzet.app.ui.more.CategoriesScreen
import pl.autobudzet.app.ui.more.MoreScreen
import pl.autobudzet.app.ui.more.UpdateBanner
import pl.autobudzet.app.ui.start.DriveProbeScreen
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Service

@Serializable internal object HistoryRoute

@Serializable internal object MoreRoute

/** [first] przy pierwszym uruchomieniu, gdy nie ma jeszcze auta. */
@Serializable internal data class CarRoute(val first: Boolean)

@Serializable internal object CategoriesRoute

@Serializable internal object DriveRoute

/** [id] równe 0 to nowy wpis. */
@Serializable internal data class EntryRoute(val kind: EntryKind, val id: Long)

@Composable
fun AppNav(app: AutoBudzetApp) {
    val hasCar by produceState<Boolean?>(null) { value = app.repository.car.first() != null }
    val start: Any = when (hasCar) {
        null -> return
        true -> HistoryRoute
        false -> CarRoute(first = true)
    }
    val nav = rememberNavController()
    val updates = viewModel { app.updateViewModel() }
    NavHost(nav, start, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
        composable<HistoryRoute> {
            val model = viewModel { HistoryViewModel(app.repository) }
            val state by model.state.collectAsStateWithLifecycle()
            val deleted by app.trash.last.collectAsStateWithLifecycle()
            HistoryScreen(
                state,
                onAdd = { nav.navigate(EntryRoute(EntryKind.REFUEL, 0)) { launchSingleTop = true } },
                onOpen = { nav.navigate(EntryRoute(it.kind, it.id)) { launchSingleTop = true } },
                onTab = { nav.openTab(it) },
                deleted = deleted, onUndo = app.trash::undo, onUndoExpired = app.trash::forget,
                banner = { UpdateBanner(updates) },
            )
        }
        composable<EntryRoute> { entry ->
            val route = entry.toRoute<EntryRoute>()
            val id = route.id.takeIf { it != 0L }
            EntryScreen(
                route.kind,
                model = { kind ->
                    when (kind) {
                        EntryKind.REFUEL -> viewModel(key = kind.name) { RefuelViewModel(createSavedStateHandle(), app.repository, id) }
                        EntryKind.EXPENSE -> viewModel(key = kind.name) { ExpenseViewModel(createSavedStateHandle(), app.repository, id) }
                        EntryKind.SERVICE -> viewModel(key = kind.name) { ServiceViewModel(createSavedStateHandle(), app.repository, id) }
                    }
                },
                onLeave = { nav.popBackStack() },
                onDelete = id?.let { { app.trash.delete(it); nav.popBackStack() } },
            )
        }
        composable<MoreRoute> {
            MoreScreen(
                updates, { nav.openTab(it) }, onCar = { nav.navigate(CarRoute(first = false)) },
                onCategories = { nav.navigate(CategoriesRoute) }, onDrive = { nav.navigate(DriveRoute) },
            )
        }
        composable<CarRoute> { entry ->
            val first = entry.toRoute<CarRoute>().first
            CarScreen(viewModel { CarViewModel(createSavedStateHandle(), app.repository) }, onBack = if (first) null else ({ nav.popBackStack() })) {
                if (first) nav.navigate(HistoryRoute) { popUpTo<CarRoute> { inclusive = true } } else nav.popBackStack()
            }
        }
        composable<CategoriesRoute> { CategoriesScreen(app.repository) { nav.popBackStack() } }
        composable<DriveRoute> { DriveProbeScreen { nav.popBackStack() } }
    }
}

private fun NavController.openTab(tab: AppTab) = when (tab) {
    AppTab.HISTORY -> navigate(HistoryRoute) { popUpTo<HistoryRoute>(); launchSingleTop = true }
    AppTab.MORE -> navigate(MoreRoute) { popUpTo<HistoryRoute>(); launchSingleTop = true }
}

private val Entry.kind
    get() = when (this) {
        is Refuel -> EntryKind.REFUEL
        is Expense -> EntryKind.EXPENSE
        is Service -> EntryKind.SERVICE
    }
