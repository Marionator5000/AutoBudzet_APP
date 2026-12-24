package pl.autobudzet.app.update

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.BackupResult
import java.io.File
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdateViewModelTest {
    private val settings = SettingsStore(ApplicationProvider.getApplicationContext<Context>())
    private val release = Release(2, "- nowość", "https://x/plik.apk", "abc")
    private var result: CheckResult = CheckResult.Newer(release)
    private var checks = 0
    private var downloads = 0
    private var file: File? = File("plik.apk")
    private var backup: BackupResult = BackupResult.Done
    private var backups = 0
    private var formClosed = CompletableDeferred(Unit)
    private var downloadGate = CompletableDeferred(Unit)
    private val installer = object : ApkInstaller {
        var allowed = true
        var installed: File? = null
        var error: String? = null
        var running = 0
        val gate = CompletableDeferred<Unit>()
        override fun isAllowed() = allowed
        override suspend fun install(apk: File): String? {
            installed = apk
            running++
            try {
                if (error == null) gate.await()
            } finally {
                running--
            }
            return error
        }
    }
    private val now = Instant.parse("2026-12-23T08:00:00Z")

    private fun viewModel() = UpdateViewModel(
        check = { checks++; result }, backup = { backups++; backup }, download = { downloads++; downloadGate.await(); file }, waitForForm = { formClosed.await() }, installer, settings, now = { now },
    )

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun reset() = Dispatchers.resetMain()

    @Test fun `po starcie sam znajduje nową wersję`() {
        val model = viewModel()
        model.checkIfDue()
        assertEquals(UpdateState.Available(release), model.state.value)
    }

    @Test fun `znaleziona, ale niezainstalowana wersja pokazuje się przy każdym starcie`() {
        viewModel().checkIfDue()
        val next = viewModel()
        next.checkIfDue()
        assertEquals(UpdateState.Available(release), next.state.value)
    }

    @Test fun `gdy wersja jest aktualna, nie pyta GitHuba od razu ponownie`() {
        result = CheckResult.UpToDate
        viewModel().checkIfDue()
        viewModel().checkIfDue()
        assertEquals(1, checks)
        assertEquals(now, settings.lastUpdateCheck)
    }

    @Test fun `po nieudanym sprawdzeniu próbuje przy następnym starcie i nie zawraca głowy`() {
        result = CheckResult.Failed
        val model = viewModel()
        model.checkIfDue()
        assertEquals(UpdateState.Idle, model.state.value)
        assertNull(settings.lastUpdateCheck)
    }

    @Test fun `sprawdzenie na żądanie zawsze mówi, co się stało`() {
        result = CheckResult.UpToDate
        val model = viewModel()
        model.checkNow()
        assertEquals(UpdateState.UpToDate, model.state.value)
        result = CheckResult.Failed
        model.checkNow()
        assertEquals(UpdateState.CheckFailed, model.state.value)
    }

    @Test fun `jedno dotknięcie pobiera i instaluje`() {
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertEquals(file, installer.installed)
        assertEquals(UpdateState.Installing(release), model.state.value)
    }

    @Test fun `podwójne dotknięcie pobiera raz`() {
        downloadGate = CompletableDeferred()
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertEquals(UpdateState.Downloading(release), model.state.value)
        model.update()
        assertEquals(1, downloads)
    }

    @Test fun `bez zgody na instalowanie najpierw o nią prosi, potem rusza dalej`() {
        installer.allowed = false
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertEquals(UpdateState.NeedsPermission(release), model.state.value)
        assertEquals(0, downloads)
        installer.allowed = true
        model.returned()
        assertEquals(UpdateState.Installing(release), model.state.value)
    }

    @Test fun `powrót z ustawień bez zgody nic nie robi`() {
        installer.allowed = false
        val model = viewModel()
        model.checkIfDue()
        model.update()
        model.returned()
        assertEquals(UpdateState.NeedsPermission(release), model.state.value)
    }

    @Test fun `nieudane pobieranie i instalacja podają powód i dają spróbować ponownie`() {
        file = null
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertEquals(UpdateState.Failed(release, "Nie udało się pobrać aktualizacji. Sprawdź internet."), model.state.value)
        file = File("plik.apk")
        installer.error = "Za mało miejsca w telefonie."
        model.update()
        assertEquals(UpdateState.Failed(release, "Za mało miejsca w telefonie."), model.state.value)
    }

    @Test fun `przed pobraniem robi kopię, a pusta aplikacja jej nie potrzebuje`() {
        for (result in listOf(BackupResult.Done, BackupResult.NothingToDo)) {
            backup = result
            val model = viewModel()
            model.checkIfDue()
            model.update()
            assertEquals(UpdateState.Installing(release), model.state.value)
        }
        assertEquals(2, backups)
        assertEquals(2, downloads)
    }

    @Test fun `nieudana kopia zatrzymuje aktualizację i pyta`() {
        backup = BackupResult.Failed("Brak połączenia z internetem.")
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertEquals(UpdateState.BackupFailed(release, "Brak połączenia z internetem."), model.state.value)
        assertEquals(0, downloads)
        model.updateWithoutBackup()
        assertEquals(UpdateState.Installing(release), model.state.value)
        assertEquals(1, backups)
    }

    @Test fun `po nieudanej kopii można spróbować jeszcze raz`() {
        backup = BackupResult.NeedsConsent
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertEquals(UpdateState.BackupFailed(release, "Dysk Google nie jest połączony."), model.state.value)
        backup = BackupResult.Done
        model.update()
        assertEquals(UpdateState.Installing(release), model.state.value)
    }

    @Test fun `instalacja czeka, aż użytkownik skończy wpisywać`() {
        formClosed = CompletableDeferred()
        val model = viewModel()
        model.checkIfDue()
        model.update()
        assertNull(installer.installed)
        formClosed.complete(Unit)
        assertEquals(file, installer.installed)
    }

    @Test fun `powrót do otwartej aplikacji sprawdza wersję, gdy minęła godzina`() {
        result = CheckResult.UpToDate
        var time = now
        val model = UpdateViewModel(
            check = { checks++; result }, backup = { backup }, download = { file }, waitForForm = {}, installer, settings, now = { time },
        )
        model.checkNow()
        model.returned()
        assertEquals(1, checks)
        time = now.plusSeconds(3600)
        result = CheckResult.Newer(release)
        model.returned()
        assertEquals(UpdateState.Available(release), model.state.value)
    }

    @Test fun `porzucone pytanie systemu nie zostawia aplikacji w stanie instalowania`() = runTest(UnconfinedTestDispatcher()) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val model = viewModel()
        model.checkIfDue()
        model.update()
        model.returned()
        assertEquals(UpdateState.Installing(release), model.state.value)
        advanceTimeBy(61_000)
        assertEquals(UpdateState.Failed(release, "Instalacja nie ruszyła. Spróbuj ponownie."), model.state.value)
        model.update()
        assertEquals("ponowienie kończy poprzednią próbę", 1, installer.running)
    }

    @Test fun `nieprzewidziany błąd w żadnym kroku nie wyłącza aplikacji i zostawia drogę do nowej wersji`() {
        val noted = mutableListOf<Throwable>()
        var broken = "sprawdzanie"
        fun <T> step(name: String, value: T): T = if (broken == name) throw SecurityException(name) else value
        val model = UpdateViewModel(
            check = { step("sprawdzanie", result) }, backup = { step("kopia", BackupResult.Done) }, download = { step("pobieranie", file) }, waitForForm = {},
            object : ApkInstaller {
                override fun isAllowed() = true
                override suspend fun install(apk: File): String? = step("instalacja", null)
            },
            settings, now = { now }, note = { noted += it },
        )
        model.checkNow()
        assertEquals(UpdateState.CheckFailed, model.state.value)
        broken = "kopia"
        model.checkNow()
        model.update()
        assertEquals(UpdateState.BackupFailed(release, "Nieoczekiwany błąd (SecurityException)."), model.state.value)
        broken = "pobieranie"
        model.updateWithoutBackup()
        assertEquals(UpdateState.Failed(release, "Nieoczekiwany błąd (SecurityException)."), model.state.value)
        broken = "instalacja"
        model.update()
        assertEquals(UpdateState.Failed(release, "Nieoczekiwany błąd (SecurityException)."), model.state.value)
        broken = ""
        model.update()
        assertEquals(UpdateState.Installing(release), model.state.value)
        assertEquals(listOf("sprawdzanie", "kopia", "pobieranie", "instalacja"), noted.map { it.message })
    }
}
