package pl.autobudzet.app.ui.more

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.BackupList
import pl.autobudzet.app.drive.BackupManager
import pl.autobudzet.app.drive.DriveApi
import pl.autobudzet.app.drive.DriveFile
import pl.autobudzet.app.drive.LocalCopy
import pl.autobudzet.app.drive.RestoreResult
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.app.ui.theme.open
import pl.autobudzet.core.BackupContent
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BackupKind
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.ReadResult
import pl.autobudzet.core.plural

/** Kopia z Dysku albo stan sprzed odtworzenia, zapisany w telefonie ([local]). [car] to stały numer auta. Kopia z pliku ma od razu [content]. */
data class RestoreChoice(
    val id: String, val car: String, val createdAt: Instant, val entryCount: Int?, val note: String?, val local: Boolean, val content: BackupContent? = null,
)

/** Kopie jednego auta, od najnowszej, albo [older]: te z czasu, gdy aplikacja znała jedno auto. */
data class RestoreGroup(val title: String, val copies: List<RestoreChoice>, val older: Boolean = false)

sealed interface RestoreState {
    /** Trwa szukanie kopii albo odtwarzanie. */
    data class Working(val text: String) : RestoreState
    data class NeedsConsent(val local: List<RestoreChoice> = emptyList()) : RestoreState

    /** [newest] to najnowsza kopia z Dysku dla każdego auta. */
    data class Cars(val groups: List<RestoreGroup>, val newest: List<RestoreChoice>) : RestoreState

    /** [cars] jest puste, gdy jest tylko jedna grupa i nie było z czego wybierać. */
    data class Choose(val group: RestoreGroup, val cars: Cars? = null) : RestoreState

    /** Zastąpienie istniejących wpisów wymaga potwierdzenia. [replaced] to nazwy aut, które je mają. */
    data class Confirm(val picked: List<RestoreChoice>, val before: RestoreState, val replaced: List<String>, val newerChanges: Boolean) : RestoreState
    data class Problem(val text: String, val local: List<RestoreChoice> = emptyList()) : RestoreState
    data object Done : RestoreState
}

class RestoreViewModel(
    private val backups: BackupManager,
    private val repository: EntryRepository,
    private val settings: SettingsStore,
) : ViewModel() {
    private val _state = MutableStateFlow<RestoreState>(RestoreState.Working(SEARCHING))
    val state: StateFlow<RestoreState> = _state

    init {
        load()
    }

    fun load() {
        _state.value = RestoreState.Working(SEARCHING)
        viewModelScope.launch {
            val local = withContext(Dispatchers.IO) { backups.localCopies() }
            _state.value = when (val list = backups.list()) {
                is BackupList.Ok -> if (list.files.isEmpty()) RestoreState.Problem("Na Dysku nie ma jeszcze żadnej kopii.", onPhone(local)) else found(list.files, local)
                BackupList.NeedsConsent -> RestoreState.NeedsConsent(onPhone(local))
                is BackupList.Failed -> RestoreState.Problem(list.reason, onPhone(local))
            }
        }
    }

    private suspend fun found(files: List<DriveFile>, local: List<LocalCopy>): RestoreState {
        val names = repository.cars.first().associate { it.uid to it.name }
        // Dopóki żadne auto nie ma własnej kopii, starsze są po prostu kopiami pierwszego
        val split = files.any { it.car != null }
        val (own, older) = files.partition { it.car != null || !split }
        val cars = (own.map { it.car ?: Car.FIRST } + local.map { it.car }).distinct().sortedBy { uid -> names.keys.indexOf(uid).takeIf { it >= 0 } ?: names.size }.map { uid ->
            val copies = own.filter { (it.car ?: Car.FIRST) == uid }
            val onPhone = local.filter { it.car == uid }
            RestoreGroup(
                names[uid] ?: copies.firstOrNull()?.carName ?: onPhone.firstOrNull()?.carName ?: "Twoje auto",
                copies.map { it.toChoice() } + onPhone.map { it.toChoice() },
            )
        }
        val groups = if (older.isEmpty()) cars else cars + RestoreGroup("Starsze kopie", older.map { it.toChoice() }, older = true)
        return if (groups.size == 1) RestoreState.Choose(groups.single()) else RestoreState.Cars(groups, files.distinctBy { it.car ?: Car.FIRST }.map { it.toChoice() })
    }

    fun open(group: RestoreGroup) {
        _state.value = RestoreState.Choose(group, _state.value as? RestoreState.Cars ?: return)
    }

    /** Wraca do listy aut; false, gdy jej nie było. */
    fun back(): Boolean {
        _state.value = (_state.value as? RestoreState.Choose)?.cars ?: return false
        return true
    }

    fun pick(file: RestoreChoice) = pick(listOf(file))

    /** Najnowsza kopia każdego auta. */
    fun pickAll() {
        (_state.value as? RestoreState.Cars)?.let { pick(it.newest) }
    }

    /** Kopia wybrana ręcznie, na przykład z poprzedniej instalacji aplikacji. [read] oddaje null, gdy pliku nie da się odczytać. */
    fun pickFile(read: suspend () -> ByteArray?) {
        viewModelScope.launch {
            // Po powrocie z wyboru pliku aplikacja mogła zacząć od nowa i jeszcze szukać kopii na Dysku
            _state.first { it !is RestoreState.Working }
            when (val result = read()?.let(BackupFormat::read) ?: ReadResult.Damaged) {
                is ReadResult.Ok -> result.content.run { pick(RestoreChoice("", car.uid, createdAt, entries.size, null, local = false, content = this)) }
                is ReadResult.TooNew -> _state.value = RestoreState.Problem(TOO_NEW)
                ReadResult.Damaged -> _state.value = RestoreState.Problem("To nie jest kopia AutoBudżetu albo plik jest uszkodzony. Twoje wpisy się nie zmieniły.")
            }
        }
    }

    fun noFiles() {
        _state.value = RestoreState.Problem(NO_FILES)
    }

    private fun pick(files: List<RestoreChoice>) {
        val before = _state.value.takeIf { it !is RestoreState.Confirm && it !is RestoreState.Working } ?: return
        viewModelScope.launch {
            val uids = files.map { it.car }
            val replaced = repository.cars.first().filter { it.uid in uids && repository.snapshot(it.id)?.hasData == true }
            if (replaced.isEmpty()) {
                restore(files)
            } else {
                _state.value = RestoreState.Confirm(files, before, replaced.map { it.name }, replaced.any { settings.of(it.uid).dirtySince != null })
            }
        }
    }

    fun confirm() {
        val files = (_state.value as? RestoreState.Confirm)?.picked ?: return
        viewModelScope.launch { restore(files) }
    }

    fun cancel() {
        _state.value = (_state.value as? RestoreState.Confirm)?.before ?: return
    }

    private fun DriveFile.toChoice() =
        RestoreChoice(id, car ?: Car.FIRST, createdAt, entryCount, "Przed aktualizacją".takeIf { kind == BackupKind.AKTUALIZACJA }, local = false)

    private fun LocalCopy.toChoice(name: String = "") = RestoreChoice(this.name, car, createdAt, entryCount, "${name}Stan z telefonu, sprzed odtworzenia lub importu", local = true)

    /** Bez Dysku nie ma podziału na auta, więc nazwa auta stoi przy każdym stanie. */
    private fun onPhone(copies: List<LocalCopy>): List<RestoreChoice> {
        val several = copies.distinctBy { it.car }.size > 1
        return copies.map { it.toChoice(if (several) "${it.carName}. " else "") }
    }

    private suspend fun restore(files: List<RestoreChoice>) {
        _state.value = RestoreState.Working("Odtwarzam wpisy…")
        val one = files.singleOrNull()
        val result = when {
            one?.content != null -> backups.restore(one.content)
            one?.local == true -> backups.restoreLocal(one.id)
            else -> backups.restore(files.map { it.id })
        }
        _state.value = when (result) {
            RestoreResult.Done -> RestoreState.Done
            RestoreResult.TooNew -> RestoreState.Problem(TOO_NEW)
            RestoreResult.Damaged -> RestoreState.Problem(
                (if (files.size == 1) "Ta kopia jest uszkodzona. Wybierz inną." else "Jedna z kopii jest uszkodzona. Odtwórz auta po kolei.") + " Twoje wpisy się nie zmieniły.",
            )
            RestoreResult.NeedsConsent -> RestoreState.NeedsConsent()
            is RestoreResult.Failed -> RestoreState.Problem(result.reason)
        }
    }

    private companion object {
        const val SEARCHING = "Szukam kopii na Dysku…"
        const val TOO_NEW = "Ta kopia pochodzi z nowszej wersji. Zaktualizuj aplikację."
    }
}

@Composable
fun RestoreScreen(model: RestoreViewModel, token: suspend () -> AuthResult, onBack: () -> Unit, onDone: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val connect = rememberDriveConsent(token, model::load)
    val resolver = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.pickFile { resolver.readCsv(uri) } }
    LaunchedEffect(state) { if (state == RestoreState.Done) onDone() }
    BackHandler((state as? RestoreState.Choose)?.cars != null) { val _ = model.back() }
    // Pytanie jest nad listą, z której wybrano kopię
    val shown = (state as? RestoreState.Confirm)?.before ?: state
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Odtwórz z kopii") { if (!model.back()) onBack() }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN, vertical = 8.dp), Arrangement.spacedBy(12.dp),
        ) {
            when (shown) {
                is RestoreState.Working -> Message(shown.text)
                is RestoreState.NeedsConsent -> {
                    Message("Połącz aplikację z kontem Google, na którym są kopie.")
                    PillButton("Połącz z Dyskiem", connect, Modifier.fillMaxWidth())
                    if (shown.local.isNotEmpty()) Files(shown.local, model::pick)
                }
                is RestoreState.Problem -> {
                    Message(shown.text)
                    PillButton("Odśwież", model::load, Modifier.fillMaxWidth(), primary = false)
                    if (shown.local.isNotEmpty()) Files(shown.local, model::pick)
                }
                is RestoreState.Cars -> Cars(shown, model::pickAll, model::open)
                is RestoreState.Choose -> Files(shown.group.copies, model::pick, shown.group.title.takeIf { shown.cars != null })
                is RestoreState.Confirm, RestoreState.Done -> Unit
            }
            if (shown !is RestoreState.Working && shown != RestoreState.Done) {
                Message("Nie ma tu Twojej kopii? Wybierz jej plik z telefonu albo z Dysku Google, z folderu „${DriveApi.FOLDER}”.")
                PillButton("Wybierz plik kopii", { if (!picker.open(arrayOf("*/*"))) model.noFiles() }, Modifier.fillMaxWidth(), primary = false)
            }
        }
    }
    (state as? RestoreState.Confirm)?.let {
        val one = it.picked.singleOrNull()
        Question(
            if (it.replaced.size == 1) "Zastąpić wpisy auta ${it.replaced.single()}?" else "Zastąpić obecne wpisy?",
            (if (one != null) "Wróci stan z kopii: ${moment(one.createdAt)}. " else "Wróci najnowsza kopia każdego auta. ") +
                (if (it.newerChanges) "Ostatnie zmiany nie mają jeszcze kopii na Dysku. " else "") +
                "Obecne wpisy zostaną odłożone w telefonie i będzie można do nich wrócić z tego samego miejsca.",
            "Zastąp", "Anuluj", model::confirm, model::cancel,
        )
    }
}

@Composable
private fun Cars(state: RestoreState.Cars, onAll: () -> Unit, onOpen: (RestoreGroup) -> Unit) {
    val several = state.newest.size > 1
    Column(
        Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp),
    ) {
        Text("Nowy telefon?", color = App.colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Message(if (several) "Przywraca najnowszą kopię każdego auta naraz." else "Przywraca najnowszą kopię auta.")
        PillButton(if (several) "Odtwórz wszystkie auta" else "Odtwórz najnowszą kopię", onAll, Modifier.fillMaxWidth(), minHeight = 54.dp)
    }
    Text("Albo wybierz jedno auto", Modifier.padding(top = 10.dp), color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    Column {
        state.groups.forEach { group ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(group) }.heightIn(min = 78.dp).padding(vertical = 12.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                RoundIcon(if (group.older) AppIcons.Clock else AppIcons.Car, CategoryLook.of(if (group.older) BuiltInCategories.OTHER else BuiltInCategories.SERVICE))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    val newest = group.copies.first()
                    Text(group.title, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                    val details = listOfNotNull(
                        "z czasu jednego auta".takeIf { group.older }, newest.entryCount?.let(::entries).takeIf { !group.older },
                        plural(group.copies.size, "kopia", "kopie", "kopii"),
                    )
                    Text("${moment(newest.createdAt)}\n${details.joinToString(", ")}", color = App.colors.secondary, fontSize = 14.sp, lineHeight = 19.sp)
                }
                Icon(AppIcons.Forward, contentDescription = null, Modifier.size(20.dp), App.colors.secondary)
            }
            HorizontalDivider(color = App.colors.line)
        }
    }
    Message("Odtworzenie jednego auta nie rusza pozostałych. Obecny stan zostaje w telefonie, więc można się wycofać.")
}

private fun entries(count: Int) = plural(count, "wpis", "wpisy", "wpisów")

@Composable
private fun Files(files: List<RestoreChoice>, onPick: (RestoreChoice) -> Unit, title: String? = null) {
    if (title != null) Text(title, color = App.colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    Message("Wybierz kopię. Najnowsza jest na górze.")
    Column {
        files.forEach { file ->
            Column(
                Modifier.fillMaxWidth().clickable { onPick(file) }.heightIn(min = 68.dp).padding(vertical = 12.dp), Arrangement.spacedBy(3.dp),
            ) {
                Text(moment(file.createdAt), color = App.colors.ink, fontSize = 22.sp)
                val details = listOfNotNull(file.entryCount?.let(::entries), file.note).joinToString(", ")
                if (details.isNotEmpty()) Text(details, color = App.colors.secondary, fontSize = 14.sp)
            }
            HorizontalDivider(color = App.colors.line)
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal)
