package pl.autobudzet.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import pl.autobudzet.app.daily.Notifications
import kotlinx.serialization.Serializable
import pl.autobudzet.app.AutoBudzetApp
import pl.autobudzet.app.ui.entry.EntryKind
import pl.autobudzet.app.ui.entry.EntryScreen
import pl.autobudzet.app.ui.entry.ExpenseViewModel
import pl.autobudzet.app.ui.entry.RefuelViewModel
import pl.autobudzet.app.ui.entry.ServiceViewModel
import pl.autobudzet.app.ui.history.HistoryScreen
import pl.autobudzet.app.ui.history.HistoryViewModel
import pl.autobudzet.app.ui.more.BackupViewModel
import pl.autobudzet.app.ui.more.CarScreen
import pl.autobudzet.app.ui.more.CarViewModel
import pl.autobudzet.app.ui.more.CategoriesScreen
import pl.autobudzet.app.ui.more.ExportViewModel
import pl.autobudzet.app.ui.more.ImportScreen
import pl.autobudzet.app.ui.more.ImportViewModel
import pl.autobudzet.app.ui.more.MoreScreen
import pl.autobudzet.app.ui.more.RestoreScreen
import pl.autobudzet.app.ui.more.RestoreViewModel
import pl.autobudzet.app.ui.more.writeCsv
import pl.autobudzet.app.ui.more.UpdateBanner
import pl.autobudzet.app.ui.start.DriveProbeScreen
import pl.autobudzet.app.ui.start.StartScreen
import pl.autobudzet.app.ui.reminders.ReminderScreen
import pl.autobudzet.app.ui.reminders.ReminderViewModel
import pl.autobudzet.app.ui.reminders.RemindersScreen
import pl.autobudzet.app.ui.reminders.RemindersViewModel
import pl.autobudzet.app.ui.stats.StatsScreen
import pl.autobudzet.app.ui.stats.StatsViewModel
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Service
import java.time.LocalDate

@Serializable internal object HistoryRoute

@Serializable internal object StatsRoute

@Serializable internal object MoreRoute

@Serializable internal object StartRoute

@Serializable internal object RestoreRoute

/** [first] przy pierwszym uruchomieniu, gdy nie ma jeszcze auta. */
@Serializable internal data class CarRoute(val first: Boolean)

@Serializable internal object CategoriesRoute

@Serializable internal object ImportRoute

@Serializable internal object DriveRoute

/** [id] równe 0 to nowy wpis. */
@Serializable internal data class EntryRoute(val kind: EntryKind, val id: Long, val categoryId: Long? = null, val item: String? = null)

@Serializable internal object RemindersRoute

/** [id] równe 0 to nowy termin. */
@Serializable internal data class ReminderRoute(val id: Long)

@Composable
fun AppNav(app: AutoBudzetApp) {
    val hasCar by produceState<Boolean?>(null) { value = app.repository.car.first() != null }
    val start: Any = when (hasCar) {
        null -> return
        true -> HistoryRoute
        false -> StartRoute
    }
    val nav = rememberNavController()
    val updates = viewModel { app.updateViewModel() }
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect { entry ->
            app.formOpen.value = entry.destination.run { hasRoute<EntryRoute>() || hasRoute<CarRoute>() || hasRoute<ImportRoute>() || hasRoute<ReminderRoute>() }
            if (!entry.destination.hasRoute<HistoryRoute>()) app.trash.clear()
        }
    }
    LaunchedEffect(nav) {
        app.openFromNotification.filterNotNull().collect {
            // Otwarty formularz może mieć niezapisaną treść, więc powiadomienie czeka, aż się zamknie
            app.formOpen.first { open -> !open }
            app.openFromNotification.value = null
            if (it == Notifications.REMINDERS) nav.openTab(AppTab.REMINDERS)
        }
    }
    val quick by remember {
        combine(app.repository.entries, app.repository.categories) { entries, categories -> quickAdds(entries, categories, LocalDate.now()) }
    }.collectAsStateWithLifecycle(emptyList())
    val add = AddMenu(quick) { nav.navigate(EntryRoute(it.kind, 0, it.categoryId)) { launchSingleTop = true } }
    NavHost(nav, start, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
        composable<HistoryRoute> {
            val model = viewModel { HistoryViewModel(app.repository, app.settings) }
            val state by model.state.collectAsStateWithLifecycle()
            val deleted by app.trash.last.collectAsStateWithLifecycle()
            HistoryScreen(
                state,
                add = add,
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
                        EntryKind.EXPENSE -> viewModel(key = kind.name) { ExpenseViewModel(createSavedStateHandle(), app.repository, id, route.categoryId) }
                        EntryKind.SERVICE -> viewModel(key = kind.name) { ServiceViewModel(createSavedStateHandle(), app.repository, id, route.item) }
                    }
                },
                onLeave = { nav.popBackStack() },
                onDelete = id?.let { { app.trash.delete(it); nav.popBackStack() } },
            )
        }
        composable<StatsRoute> {
            val model = viewModel { StatsViewModel(createSavedStateHandle(), app.repository) }
            val state by model.state.collectAsStateWithLifecycle()
            StatsScreen(state, LocalDate.now(), model, onTab = { nav.openTab(it) }, add = add)
        }
        composable<RemindersRoute> {
            val state by viewModel { RemindersViewModel(app.repository) }.state.collectAsStateWithLifecycle()
            RemindersScreen(state, add, onTab = { nav.openTab(it) }) { nav.navigate(ReminderRoute(it ?: 0)) { launchSingleTop = true } }
        }
        composable<ReminderRoute> { entry ->
            val id = entry.toRoute<ReminderRoute>().id.takeIf { it != 0L }
            ReminderScreen(
                viewModel { ReminderViewModel(createSavedStateHandle(), app.repository, id) }, isNew = id == null, onLeave = { nav.popBackStack() },
                onAddEntry = { nav.navigate(EntryRoute(it.kind, 0, it.categoryId, it.item)) { popUpTo<ReminderRoute> { inclusive = true } } },
            )
        }
        composable<MoreRoute> {
            MoreScreen(
                updates, viewModel { BackupViewModel(app.backupRunner, app.settings, app::driveToken) }, { nav.navigate(RestoreRoute) },
                onTab = { nav.openTab(it) }, add = add, onCar = { nav.navigate(CarRoute(first = false)) },
                onCategories = { nav.navigate(CategoriesRoute) }, onDrive = { nav.navigate(DriveRoute) },
                export = viewModel { ExportViewModel(app.repository, app.contentResolver::writeCsv) }, onImport = { nav.navigate(ImportRoute) },
            )
        }
        composable<CarRoute> { entry ->
            val first = entry.toRoute<CarRoute>().first
            CarScreen(viewModel { CarViewModel(createSavedStateHandle(), app.repository) }, onBack = { nav.popBackStack() }) {
                if (first) nav.startOver() else nav.popBackStack()
            }
        }
        composable<StartRoute> {
            StartScreen(onNew = { nav.navigate(CarRoute(first = true)) }, onRestore = { nav.navigate(RestoreRoute) })
        }
        composable<RestoreRoute> {
            RestoreScreen(viewModel { RestoreViewModel(app.backups, app.repository, app.settings) }, app::driveToken, onBack = { nav.popBackStack() }) { nav.startOver() }
        }
        composable<CategoriesRoute> { CategoriesScreen(app.repository) { nav.popBackStack() } }
        composable<ImportRoute> {
            ImportScreen(viewModel { ImportViewModel(app.repository, app.backups::keepOnPhone) }, onBack = { nav.popBackStack() }) { nav.startOver() }
        }
        composable<DriveRoute> { DriveProbeScreen { nav.popBackStack() } }
    }
}

/** Historia bez możliwości cofnięcia się do pierwszego uruchomienia albo odtwarzania. */
private fun NavController.startOver() = navigate(HistoryRoute) { popUpTo(graph.id) { inclusive = true } }

private fun NavController.openTab(tab: AppTab) = when (tab) {
    AppTab.HISTORY -> navigate(HistoryRoute) { popUpTo<HistoryRoute>(); launchSingleTop = true }
    AppTab.STATS -> navigate(StatsRoute) { popUpTo<HistoryRoute>(); launchSingleTop = true }
    AppTab.REMINDERS -> navigate(RemindersRoute) { popUpTo<HistoryRoute>(); launchSingleTop = true }
    AppTab.MORE -> navigate(MoreRoute) { popUpTo<HistoryRoute>(); launchSingleTop = true }
}

private val Entry.kind
    get() = when (this) {
        is Refuel -> EntryKind.REFUEL
        is Expense -> EntryKind.EXPENSE
        is Service -> EntryKind.SERVICE
    }
