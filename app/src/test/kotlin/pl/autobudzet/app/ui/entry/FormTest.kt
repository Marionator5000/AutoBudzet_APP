package pl.autobudzet.app.ui.entry

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.data.AppDatabase
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Car
import pl.autobudzet.core.Entry
import pl.autobudzet.core.FuelType

/** Godzina, którą dostają nowe wpisy z dnia [today]. */
val NOW: LocalTime = LocalTime.of(14, 18)

/** Wspólna baza testów formularzy: prawdziwa baza w pamięci z wpisami z makiet, bez ostatniego tankowania. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
abstract class FormTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    protected val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .addCallback(AppDatabase.SEED).allowMainThreadQueries().build()
    protected val repo = EntryRepository(db, SettingsStore(context)) { today.atTime(NOW).atZone(ZoneId.systemDefault()).toInstant() }

    @Before fun prepare() {
        runBlocking {
            repo.saveCar(Car(1, "Moje auto", FuelType.BENZYNA, 80000))
            sampleEntries.dropLast(1).forEach { repo.save(it) }
        }
    }

    @After fun clean() = closeLater(db)

    protected fun entries(): List<Entry> = runBlocking { repo.entries.first() }

    /** Kończy pracę formularza, żeby nie czytał bazy, gdy test ją zamyka. */
    protected fun ViewModel.close() = viewModelScope.cancel()

    /** Czeka na stan spełniający warunek; baza odpowiada z innego wątku. Zapas jest na bardzo obciążony komputer. */
    protected fun <T> Flow<T>.await(what: (T) -> Boolean): T = runBlocking { withTimeout(20_000) { first(what) } }

    companion object {
        private var finished: AppDatabase? = null

        /** Raz na całą klasę: podmiana w chwili, gdy formularz poprzedniego testu jeszcze pracuje, też kończy się przypadkowym błędem. */
        @BeforeClass @JvmStatic fun setMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

        @AfterClass @JvmStatic fun resetMain() {
            Thread.sleep(100)
            Dispatchers.resetMain()
        }

        /**
         * Zamyka bazę poprzedniego testu, a nie tego. Formularze czytają bazę jeszcze chwilę po ostatnim zapisie,
         * a zamknięcie w tym momencie kończy się przypadkowym błędem „connection is closed”.
         */
        private fun closeLater(db: AppDatabase) {
            finished?.close()
            finished = db
        }
    }
}
