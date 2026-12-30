package pl.autobudzet.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import pl.autobudzet.app.AutoBudzetApp
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.app.data.KeepDamaged
import pl.autobudzet.app.data.quietly
import pl.autobudzet.app.report.ReportFiles
import pl.autobudzet.app.ui.car.NewCarScreen
import pl.autobudzet.app.ui.car.NewCarViewModel
import pl.autobudzet.app.ui.entry.CategoryPicker
import pl.autobudzet.app.ui.entry.EntryKind
import pl.autobudzet.app.ui.entry.EntryScreen
import pl.autobudzet.app.ui.entry.ExpenseViewModel
import pl.autobudzet.app.ui.entry.PickerViewModel
import pl.autobudzet.app.ui.entry.PreviewScreen
import pl.autobudzet.app.ui.entry.PreviewViewModel
import pl.autobudzet.app.ui.entry.RefuelViewModel
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.history.HistoryScreen
import pl.autobudzet.app.ui.history.HistoryViewModel
import pl.autobudzet.app.ui.history.UndoBar
import pl.autobudzet.app.ui.more.BackupViewModel
import pl.autobudzet.app.ui.more.CarCostScreen
import pl.autobudzet.app.ui.more.CarCostViewModel
import pl.autobudzet.app.ui.more.CarScreen
import pl.autobudzet.app.ui.more.CarViewModel
import pl.autobudzet.app.ui.more.CategoriesScreen
import pl.autobudzet.app.ui.more.CategoryReviewScreen
import pl.autobudzet.app.ui.more.CategoryReviewViewModel
import pl.autobudzet.app.ui.more.CrashBanner
import pl.autobudzet.app.ui.more.CrashScreen
import pl.autobudzet.app.ui.more.ExportViewModel
import pl.autobudzet.app.ui.more.ImportScreen
import pl.autobudzet.app.ui.more.ImportViewModel
import pl.autobudzet.app.ui.more.MoreScreen
import pl.autobudzet.app.ui.more.PartingScreen
import pl.autobudzet.app.ui.more.PartingViewModel
import pl.autobudzet.app.ui.more.RestoreScreen
import pl.autobudzet.app.ui.more.RestoreViewModel
import pl.autobudzet.app.ui.more.UpdateBanner
import pl.autobudzet.app.ui.more.writeCsv
import pl.autobudzet.app.ui.purchase.BankScreen
import pl.autobudzet.app.ui.purchase.BankViewModel
import pl.autobudzet.app.ui.purchase.EarlyScreen
import pl.autobudzet.app.ui.purchase.EarlyViewModel
import pl.autobudzet.app.ui.purchase.LoanScreen
import pl.autobudzet.app.ui.purchase.LoanViewModel
import pl.autobudzet.app.ui.purchase.PurchaseFormScreen
import pl.autobudzet.app.ui.purchase.PurchaseFormViewModel
import pl.autobudzet.app.ui.purchase.PurchaseScreen
import pl.autobudzet.app.ui.purchase.PurchaseViewModel
import pl.autobudzet.app.ui.purchase.ScheduleScreen
import pl.autobudzet.app.ui.reminders.ReminderScreen
import pl.autobudzet.app.ui.reminders.ReminderViewModel
import pl.autobudzet.app.ui.reminders.RemindersScreen
import pl.autobudzet.app.ui.reminders.RemindersViewModel
import pl.autobudzet.app.ui.report.ReportScreen
import pl.autobudzet.app.ui.report.ReportViewModel
import pl.autobudzet.app.ui.start.StartScreen
import pl.autobudzet.app.ui.stats.StatsScreen
import pl.autobudzet.app.ui.stats.StatsStart
import pl.autobudzet.app.ui.stats.StatsViewModel
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Refuel

@Serializable internal object HistoryRoute

/** [period] to miesiąc, od którego zacząć, na przykład „2026-11”, a [wholeYear] cały jego rok; bez niego statystyki zaczynają się od bieżącego roku. */
@Serializable internal data class StatsRoute(val period: String? = null, val wholeYear: Boolean = false)

@Serializable internal object MoreRoute

@Serializable internal object StartRoute

@Serializable internal object RestoreRoute

/** [id] równe 0 to nowe auto. */
@Serializable internal data class CarRoute(val id: Long)

/** Rozstanie z autem i jego poprawianie. */
@Serializable internal data class PartingRoute(val id: Long)

/** Ile kosztowało auto, którego już nie ma. */
@Serializable internal data class CarCostRoute(val id: Long)

@Serializable internal object CategoriesRoute

@Serializable internal object ImportRoute

@Serializable internal object ReviewRoute

/** Raport o aucie dla kupującego. */
@Serializable internal object ReportRoute

/** Dlaczego aplikacja się wyłączała. */
@Serializable internal object CrashRoute

/** [id] równe 0 to nowy wpis; z [jobs] zaczyna się od listy prac z faktury. */
@Serializable internal data class EntryRoute(val kind: EntryKind, val id: Long, val categoryId: Long? = null, val text: String? = null, val jobs: Boolean = false)

/** Zapisany wpis do obejrzenia. */
@Serializable internal data class PreviewRoute(val id: Long)

/** Wybór kategorii przed nowym wydatkiem; [open] to kategoria rozwinięta od razu. */
@Serializable internal data class CategoryRoute(val open: Long? = null)

@Serializable internal object PurchaseRoute

@Serializable internal object LoanRoute

/** Cena, wkład własny i kredyt obecnego auta. */
@Serializable internal object PurchaseFormRoute

/** Nadpłata albo spłata całości. */
@Serializable internal data class EarlyRoute(val payOff: Boolean)

@Serializable internal object ScheduleRoute

/** Ile kredytu zostało według banku. */
@Serializable internal object BankRoute

@Serializable internal object RemindersRoute

/** [id] równe 0 to nowy termin; [finish] od razu go załatwia. */
@Serializable internal data class ReminderRoute(val id: Long, val finish: Boolean = false)

@Composable
fun AppNav(app: AutoBudzetApp) {
    val hasCar by produceState<Boolean?>(null) { value = app.repository.car.first() != null }
    val start: Any = when (hasCar) {
        null -> return Waiting()
        true -> HistoryRoute
        false -> StartRoute
    }
    val nav = rememberNavController()
    val updates = viewModel { app.updateViewModel() }
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect { entry ->
            app.crashes.screen = entry.destination.route.orEmpty().substringBefore('/').substringBefore('?').substringAfterLast('.')
            // Na pozostałych ekranach coś się wpisuje, wybiera albo odtwarza, więc aktualizacja i powiadomienie czekają
            app.formOpen.value = !entry.destination.run {
                hasRoute<HistoryRoute>() || hasRoute<StatsRoute>() || hasRoute<RemindersRoute>() || hasRoute<MoreRoute>() || hasRoute<StartRoute>() || hasRoute<PreviewRoute>() ||
                    hasRoute<PurchaseRoute>() || hasRoute<ScheduleRoute>() || hasRoute<CarCostRoute>() || hasRoute<CrashRoute>()
            }
            // Stąd wraca się zaraz po usunięciu i tu jest „Cofnij”; gdzie indziej mogłoby już trafić w inne dane
            if (!entry.destination.run { hasRoute<HistoryRoute>() || hasRoute<StatsRoute>() || hasRoute<PurchaseRoute>() }) app.trash.clear()
        }
    }
    LaunchedEffect(app) { app.crashes.refresh() }
    LaunchedEffect(app) {
        app.repository.car.first { it != null }
        withContext(Dispatchers.IO) { KeepDamaged.settle(app, app.settings) }
    }
    // Cofnięcie usunięcia nie może trafić do historii innego auta
    val pickCar = { id: Long -> app.trash.clear(); app.repository.select(id) }
    LaunchedEffect(nav) {
        app.openFromNotification.filterNotNull().collect {
            // Otwarty formularz może mieć niezapisaną treść, więc powiadomienie czeka, aż się zamknie
            app.formOpen.first { open -> !open }
            app.openFromNotification.value = null
            // Powiadomienie mogło zostać po aucie, które już usunięto
            if (app.repository.car.first() == null) return@collect
            // Powiadomienie pokazane przez wersję 0.015 nie ma numeru auta
            if (it.startsWith(Notifications.REMINDERS) || it == "terminy") {
                it.removePrefix(Notifications.REMINDERS).toLongOrNull()?.let(pickCar)
                nav.openTab(AppTab.REMINDERS)
            }
            if (it.startsWith(Notifications.ENTRY)) {
                // Wpis mógł już zostać usunięty; wtedy zostaje sama historia
                val entry = app.repository.allEntries.first().find { entry -> entry.id == it.removePrefix(Notifications.ENTRY).toLongOrNull() }
                if (entry != null) pickCar(entry.carId)
                nav.openTab(AppTab.HISTORY)
                if (entry != null) nav.navigate(EntryRoute(entry.kind, entry.id)) { launchSingleTop = true }
            }
        }
    }
    val add = { item: QuickAdd ->
        val route: Any = when (item) {
            QuickAdd.CAR_WASH -> EntryRoute(EntryKind.EXPENSE, 0, BuiltInCategories.CAR_WASH)
            QuickAdd.REFUEL -> EntryRoute(EntryKind.REFUEL, 0)
            QuickAdd.PARKING -> EntryRoute(EntryKind.EXPENSE, 0, BuiltInCategories.PARKING)
            QuickAdd.OTHER -> CategoryRoute()
        }
        nav.navigate(route) { launchSingleTop = true }
    }
    val cars by viewModel { CarLinesViewModel(app.repository) }.state.collectAsStateWithLifecycle()
    val actions = TabActions(
        cars, onCar = pickCar, onTab = { app.trash.clear(); nav.openTab(it) }, onAdd = add,
    )
    val deletedEntry by app.trash.last.collectAsStateWithLifecycle()
    val place by nav.currentBackStackEntryAsState()
    // Historia ma ten pasek u siebie, nad kołem z plusem
    val undoHere = place?.destination?.run { hasRoute<StatsRoute>() || hasRoute<PurchaseRoute>() } == true
    Box {
    NavHost(nav, start, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
        composable<HistoryRoute> {
            val model = viewModel { HistoryViewModel(app.repository, app.settings) }
            val state by model.state.collectAsStateWithLifecycle()
            val deleted by app.trash.last.collectAsStateWithLifecycle()
            // Po zmianie auta historia zaczyna się znowu od góry
            key(cars.selected) {
                HistoryScreen(
                    // Zaraz po zmianie auta może tu jeszcze być historia poprzedniego
                    state?.takeIf { it.carId == cars.selected },
                    actions,
                    onOpen = { nav.navigate(PreviewRoute(it.id)) { launchSingleTop = true } },
                    onReview = { nav.navigate(ReviewRoute) { launchSingleTop = true } },
                    onPeriod = { month, wholeYear -> nav.navigate(StatsRoute(month.toString(), wholeYear)) { popUpTo<HistoryRoute>(); launchSingleTop = true } },
                    deleted = deleted, onUndo = app.trash::undo, onUndoExpired = app.trash::forget,
                    banner = {
                        val crash by app.crashes.unseen.collectAsStateWithLifecycle()
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            UpdateBanner(updates)
                            crash?.let { CrashBanner(it, onOpen = { nav.navigate(CrashRoute) { launchSingleTop = true } }, onHide = app.crashes::markSeen) }
                        }
                    },
                )
            }
        }
        composable<CategoryRoute> { entry ->
            val scope = rememberCoroutineScope()
            val picker by viewModel { PickerViewModel(app.repository) }.state.collectAsStateWithLifecycle()
            var failed by remember { mutableStateOf(false) }
            fun open(categoryId: Long, text: String?) =
                nav.navigate(EntryRoute(EntryKind.EXPENSE, 0, categoryId, text)) { popUpTo<CategoryRoute> { inclusive = true } }
            CategoryPicker(
                picker.categories, picker.suggester, picked = null, onPick = ::open,
                onAdd = { name, parent ->
                    scope.launch {
                        val added = quietly { app.repository.addOrFindCategory(name, parent) }
                        failed = added == null
                        added?.let { open(it.id, null) }
                    }
                },
                problem = if (failed) SAVE_FAILED else null, onBack = { nav.popBackStack() }, startOpen = entry.toRoute<CategoryRoute>().open,
                onJobs = { nav.navigate(EntryRoute(EntryKind.EXPENSE, 0, jobs = true)) { popUpTo<CategoryRoute> { inclusive = true } } },
            )
        }
        composable<PreviewRoute> { entry ->
            val model = viewModel { PreviewViewModel(createSavedStateHandle(), app.repository, entry.toRoute<PreviewRoute>().id) }
            val state by model.state.collectAsStateWithLifecycle()
            // Kto obejrzał ratę, nie potrzebuje już powiadomienia o niej
            state.preview?.takeIf { it.installment != null }?.entry?.id?.let { id -> LaunchedEffect(id) { Notifications(app).hideInstallment(id) } }
            // Podgląd znika raz, nawet gdy wpis zniknie w tej samej chwili, w której ktoś dotknie „Wróć”
            fun leave() { nav.popBackStack<PreviewRoute>(inclusive = true) }
            PreviewScreen(
                state, onBack = ::leave, onShow = model::show, onEdit = { nav.navigate(EntryRoute(it.kind, it.id)) { launchSingleTop = true } },
                onDelete = { app.trash.delete(it); leave() }, onTank = { state.preview?.entry?.carId?.let { nav.navigate(CarRoute(it)) { launchSingleTop = true } } },
            )
        }
        composable<EntryRoute> { entry ->
            val route = entry.toRoute<EntryRoute>()
            val id = route.id.takeIf { it != 0L }
            LaunchedEffect(id) { if (id != null) Notifications(app).hideInstallment(id) }
            EntryScreen(
                route.kind,
                when (route.kind) {
                    EntryKind.REFUEL -> viewModel { RefuelViewModel(createSavedStateHandle(), app.repository, id) }
                    EntryKind.EXPENSE -> viewModel { ExpenseViewModel(createSavedStateHandle(), app.repository, id, route.categoryId, route.text) }
                },
                app.camera, app.speech, onLeave = { nav.popBackStack() },
                // Po usunięciu nie ma już czego podglądać, więc razem z formularzem znika też podgląd
                onDelete = id?.let { { app.trash.delete(it); if (!nav.popBackStack<PreviewRoute>(inclusive = true)) nav.popBackStack() } },
                jobs = route.jobs,
            )
        }
        composable<StatsRoute> { entry ->
            val route = entry.toRoute<StatsRoute>()
            val model = viewModel { StatsViewModel(createSavedStateHandle(), app.repository, route.period?.let { StatsStart(YearMonth.parse(it), route.wholeYear) }) }
            val state by model.state.collectAsStateWithLifecycle()
            StatsScreen(state, LocalDate.now(), model, actions, onOpen = { nav.navigate(PreviewRoute(it)) { launchSingleTop = true } })
        }
        composable<RemindersRoute> {
            val state by viewModel { RemindersViewModel(app.repository) }.state.collectAsStateWithLifecycle()
            RemindersScreen(
                state, actions, onOpen = { nav.navigate(ReminderRoute(it ?: 0)) { launchSingleTop = true } },
                onDone = { nav.navigate(ReminderRoute(it, finish = true)) { launchSingleTop = true } },
            )
        }
        composable<ReminderRoute> { entry ->
            val route = entry.toRoute<ReminderRoute>()
            val id = route.id.takeIf { it != 0L }
            ReminderScreen(
                viewModel { ReminderViewModel(createSavedStateHandle(), app.repository, id, Notifications(app)::hideReminder) }, isNew = id == null, onLeave = { nav.popBackStack() },
                onAddEntry = { nav.navigate(EntryRoute(EntryKind.EXPENSE, 0, it.categoryId, it.text)) { popUpTo<ReminderRoute> { inclusive = true } } },
                finish = route.finish,
            )
        }
        composable<MoreRoute> {
            val purchase by viewModel { PurchaseViewModel(app.repository) }.state.collectAsStateWithLifecycle()
            MoreScreen(
                updates, viewModel { BackupViewModel(app.backupRunner, app.repository, app.settings, app::driveToken) }, { nav.navigate(RestoreRoute) },
                actions, onCarData = { cars.selected?.let { nav.navigate(CarRoute(it)) { launchSingleTop = true } } },
                onAddCar = { nav.navigate(CarRoute(0)) { launchSingleTop = true } }, purchase,
                onPurchase = { nav.navigate(PurchaseRoute) { launchSingleTop = true } },
                onCategories = { nav.navigate(CategoriesRoute) }, onCrashes = { nav.navigate(CrashRoute) { launchSingleTop = true } },
                export = viewModel { ExportViewModel(app.repository, app.contentResolver::writeCsv) }, onImport = { nav.navigate(ImportRoute) },
                onReport = { nav.navigate(ReportRoute) { launchSingleTop = true } },
            )
        }
        composable<CarRoute> { entry ->
            val id = entry.toRoute<CarRoute>().id
            if (id == 0L) {
                NewCarScreen(viewModel { NewCarViewModel(createSavedStateHandle(), app.repository) }, onBack = { nav.popBackStack() }) { nav.startOver() }
            } else {
                val scope = rememberCoroutineScope()
                CarScreen(
                    viewModel { CarViewModel(createSavedStateHandle(), app.repository, id, app.backups::keepBeforeDelete, Notifications(app)::hideReminder, Notifications(app)::hideInstallment) },
                    onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() },
                    onPart = { nav.navigate(PartingRoute(id)) { launchSingleTop = true } }, onCost = { nav.navigate(CarCostRoute(id)) { launchSingleTop = true } },
                    onDeleted = {
                        // Bez żadnego auta aplikacja zaczyna od początku
                        scope.launch { if (app.repository.cars.first().isEmpty()) nav.navigate(StartRoute) { popUpTo(nav.graph.id) { inclusive = true } } else nav.startOver() }
                    },
                )
            }
        }
        composable<PartingRoute> { entry ->
            val id = entry.toRoute<PartingRoute>().id
            PartingScreen(viewModel { PartingViewModel(createSavedStateHandle(), app.repository, id, Notifications(app)::hideReminder) }, onBack = { nav.popBackStack() }) {
                nav.navigate(CarCostRoute(id)) { popUpTo<PartingRoute> { inclusive = true }; launchSingleTop = true }
            }
        }
        composable<CarCostRoute> { entry ->
            val id = entry.toRoute<CarCostRoute>().id
            val state by viewModel { CarCostViewModel(app.repository, id) }.state.collectAsStateWithLifecycle()
            // Formularz zakupu dotyczy wybranego auta, a po rozstaniu wybrane bywa inne; po powrocie znowu jest to, co przedtem
            var shown by rememberSaveable { mutableStateOf<Long?>(null) }
            LaunchedEffect(Unit) { shown?.let(app.repository::select); shown = null }
            CarCostScreen(state, onBack = { nav.popBackStack() }) {
                shown = cars.selected
                app.repository.select(id)
                nav.navigate(PurchaseFormRoute) { launchSingleTop = true }
            }
        }
        composable<PurchaseRoute> {
            val model = viewModel { PurchaseViewModel(app.repository) }
            val state by model.state.collectAsStateWithLifecycle()
            PurchaseScreen(
                state, onBack = { nav.popBackStack() }, onDetails = { nav.navigate(PurchaseFormRoute) { launchSingleTop = true } }, onLoan = { nav.navigate(LoanRoute) { launchSingleTop = true } }, onFinish = model::finish,
                onEarly = { nav.navigate(EarlyRoute(it)) { launchSingleTop = true } }, onSchedule = { nav.navigate(ScheduleRoute) { launchSingleTop = true } },
                onBank = { nav.navigate(BankRoute) { launchSingleTop = true } },
                onAdd = { nav.navigate(CategoryRoute(BuiltInCategories.PURCHASE)) { launchSingleTop = true } },
                onOpen = { nav.navigate(EntryRoute(EntryKind.EXPENSE, it)) { launchSingleTop = true } },
            )
        }
        composable<LoanRoute> {
            LoanScreen(viewModel { LoanViewModel(createSavedStateHandle(), app.repository) }) { nav.popBackStack() }
        }
        composable<PurchaseFormRoute> {
            PurchaseFormScreen(viewModel { PurchaseFormViewModel(createSavedStateHandle(), app.repository) }) { nav.popBackStack() }
        }
        composable<EarlyRoute> { entry ->
            val payOff = entry.toRoute<EarlyRoute>().payOff
            EarlyScreen(viewModel { EarlyViewModel(createSavedStateHandle(), app.repository, payOff) }) { nav.popBackStack() }
        }
        composable<BankRoute> {
            BankScreen(viewModel { BankViewModel(createSavedStateHandle(), app.repository) }) { nav.popBackStack() }
        }
        composable<ScheduleRoute> {
            val state by viewModel { PurchaseViewModel(app.repository) }.state.collectAsStateWithLifecycle()
            ScheduleScreen(state) { nav.popBackStack() }
        }
        composable<StartRoute> {
            StartScreen(damaged = remember { KeepDamaged.happened(app, app.settings) }, onNew = { nav.navigate(CarRoute(0)) }, onRestore = { nav.navigate(RestoreRoute) })
        }
        composable<RestoreRoute> {
            RestoreScreen(viewModel { RestoreViewModel(app.backups, app.repository, app.settings) }, app::driveToken, onBack = { nav.popBackStack() }) { nav.startOver() }
        }
        composable<CategoriesRoute> { CategoriesScreen(app.repository) { nav.popBackStack() } }
        composable<ReviewRoute> {
            CategoryReviewScreen(viewModel { CategoryReviewViewModel(app.repository, app.settings, app.backups::keepOnPhone) }) { nav.popBackStack() }
        }
        composable<ImportRoute> {
            ImportScreen(viewModel { ImportViewModel(app.repository, app.backups::keepOnPhone, { app.settings.of(it).reviewCategories = true }) }, onBack = { nav.popBackStack() }) { nav.startOver() }
        }
        composable<ReportRoute> {
            ReportScreen(cars.current, viewModel { ReportViewModel(createSavedStateHandle(), app.repository, ReportFiles(app)::write) }) { nav.popBackStack() }
        }
        composable<CrashRoute> { CrashScreen(app.crashes) { nav.popBackStack() } }
    }
    deletedEntry?.takeIf { undoHere }?.let { entry -> Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (place?.destination?.hasRoute<StatsRoute>() == true) 104.dp else 16.dp)) { UndoBar(entry, app.trash::undo, app.trash::forget) } }
    }
}

/** Historia bez możliwości cofnięcia się do pierwszego uruchomienia albo odtwarzania. */
private fun NavController.startOver() = navigate(HistoryRoute) { popUpTo(graph.id) { inclusive = true } }

/**
 * Zakładka wraca tam, gdzie ją zostawiono. Nie pamiętają się statystyki otwarte z podsumowania w historii, bo dolny pasek ma
 * pokazać znowu bieżący rok, ani „Więcej”, bo zostałby w nim komunikat o czymś, co już się zmieniło.
 */
private fun NavController.openTab(tab: AppTab) {
    val forgotten = currentBackStackEntry?.run { destination.hasRoute<MoreRoute>() || destination.hasRoute<StatsRoute>() && toRoute<StatsRoute>().period != null } == true
    val route: Any = when (tab) {
        AppTab.HISTORY -> HistoryRoute
        AppTab.STATS -> StatsRoute()
        AppTab.REMINDERS -> RemindersRoute
        AppTab.MORE -> MoreRoute
    }
    navigate(route) {
        popUpTo<HistoryRoute> { saveState = !forgotten }
        launchSingleTop = true
        // Historia nigdy nie schodzi ze stosu, więc pod jej nazwą mógłby czekać tylko cudzy ekran
        restoreState = tab != AppTab.HISTORY
    }
}

private val Entry.kind
    get() = when (this) {
        is Refuel -> EntryKind.REFUEL
        is Expense -> EntryKind.EXPENSE
    }
