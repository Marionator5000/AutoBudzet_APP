package pl.autobudzet.app.crash

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.ContextWrapper
import android.os.Process
import android.system.OsConstants
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager
import org.robolectric.shadows.ShadowSystemClock
import pl.autobudzet.app.BuildConfig

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CrashLogTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var now = Instant.parse("2026-12-24T14:00:00Z")
    private val system = Thread.getDefaultUncaughtExceptionHandler()
    private var log = CrashLog(context) { now }

    @After fun restore() = Thread.setDefaultUncaughtExceptionHandler(system)

    private fun crash(message: String = "Coś", after: Long = 60) {
        now = now.plusSeconds(after)
        log.write(Thread.currentThread(), IllegalStateException(message, IllegalArgumentException("powód")))
        now = now.plusSeconds(1)
    }

    /** Aplikacja uruchomiona od nowa. */
    private fun restart(context: Context = this.context) {
        log = CrashLog(context) { now }
    }

    private fun remember(reason: Int, at: Instant, description: String? = null, trace: ByteArray? = null, pid: Int = 1, status: Int = 0) =
        shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
            ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setReason(reason).setPid(pid).setStatus(status).setTimestamp(at.toEpochMilli()).setDescription(description)
                .apply { if (trace != null) setTraceInputStream(trace.inputStream()) }.build(),
        )

    private fun assertContains(text: String, part: String) = assertTrue("brak „$part” w:\n$text", part in text)
    private fun report() = runBlocking { log.report() }
    private fun unseen() = runBlocking { log.refresh(); log.unseen.value }

    @Test fun `błąd zapisuje się i trafia dalej do systemu`() {
        var passed: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, error -> passed = error }
        log.install()
        log.screen = "HistoryRoute"
        val error = IllegalStateException("Coś poszło źle")
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)
        assertEquals(error, passed)
        val report = report()
        assertContains(report, "java.lang.IllegalStateException: Coś poszło źle")
        assertContains(report, "Wersja ${BuildConfig.VERSION_NAME}, ekran HistoryRoute")
        assertContains(report, "CrashLogTest")
    }

    @Test fun `gdy zapis się nie uda, system i tak dostaje błąd`() {
        var passed = 0
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> passed++ }
        // Plik w miejscu folderu, więc nie da się w nim nic zapisać
        File(context.filesDir, "awarie").writeText("x")
        log.install()
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException())
        assertEquals(1, passed)
        assertNull(unseen())
        assertFalse(log.isLooping())
        log.markSeen()
    }

    @Test fun `bez błędów raport to mówi`() {
        assertContains(report(), "Telefon nie pamięta żadnego błędu aplikacji.")
        assertNull(unseen())
    }

    @Test fun `czyta wyłączenia sprzed tej wersji, które zapamiętał telefon`() {
        remember(ApplicationExitInfo.REASON_USER_REQUESTED, now.minusSeconds(900), "zwykłe zamknięcie")
        remember(ApplicationExitInfo.REASON_CRASH, now.minusSeconds(600), "crash")
        remember(
            ApplicationExitInfo.REASON_ANR, now.minusSeconds(300), "Input dispatching timed out",
            "----- pid 1 -----\n\"Signal Catcher\" daemon\n  at inny.Watek\n\n\"main\" prio=5 tid=1\n  | group=\"main\"\n  at pl.autobudzet.Wolne.licz\n\n\"drugi\" prio=5\n  at drugi.Watek\n".toByteArray(),
        )
        val report = report()
        assertContains(report, "zwykłe zamknięcie")
        assertContains(report, "błąd w aplikacji, szczegółów telefon nie zapisał")
        assertContains(report, "aplikacja przestała odpowiadać\nInput dispatching timed out\n\"main\" prio=5 tid=1\n  at pl.autobudzet.Wolne.licz")
        assertFalse("inny.Watek" in report || "drugi.Watek" in report || "| group" in report)
        assertEquals("aplikacja przestała odpowiadać", unseen()?.title)
    }

    // Najprostszy zapis protobuf, taki jak w pliku tombstone telefonu
    private fun field(number: Int, value: Long) = varint(number.toLong() shl 3) + varint(value)
    private fun field(number: Int, value: ByteArray) = varint((number.toLong() shl 3) or 2) + varint(value.size.toLong()) + value
    private fun field(number: Int, value: String) = field(number, value.toByteArray())
    private fun varint(value: Long): ByteArray = if (value < 0x80) byteArrayOf(value.toByte()) else byteArrayOf((value and 0x7F or 0x80).toByte()) + varint(value ushr 7)

    private fun nativeThread(id: Long, name: String, library: String, function: String): ByteArray {
        val frame = field(1, 4096L) + field(4, function) + field(6, "/vendor/lib64/egl/$library")
        val memory = field(5, field(6, "Bearer tajny-token, wpis: prywatna treść"))
        return field(16, field(1, id) + field(2, field(1, id) + field(2, name) + memory + field(4, frame)))
    }

    private val tombstone = field(2, "samsung/a41") + field(5, 100L) + field(6, 126L) + field(10, field(1, 11L) + field(2, "SIGSEGV") + field(3, 1L) + field(4, "SEGV_MAPERR")) +
        (101L..140L).map { nativeThread(it, "wątek$it", if (it == 126L) "libGLES_mali.so" else "libc.so", if (it == 126L) "rysuj" else "czekaj") }.reduce(ByteArray::plus) +
        field(18, "dziennik z prywatną treścią")

    @Test fun `z błędu systemowego zostaje wątek, który zawinił, bez zrzutu pamięci i dziennika`() {
        remember(ApplicationExitInfo.REASON_CRASH_NATIVE, now, "crash", tombstone)
        val report = report()
        assertContains(report, "SIGSEGV (SEGV_MAPERR)\nwątek wątek126\n  libGLES_mali.so rysuj\n")
        assertFalse(report, "tajny" in report || "prywatn" in report || "czekaj" in report)
    }

    @Test fun `uszkodzony zapis telefonu nie psuje raportu`() {
        remember(ApplicationExitInfo.REASON_CRASH_NATIVE, now, "crash", tombstone.copyOf(tombstone.size - 5))
        remember(ApplicationExitInfo.REASON_CRASH_NATIVE, now, "crash", ByteArray(50) { -1 })
        assertContains(report(), "błąd w kodzie systemowym\ncrash\nNie da się odczytać szczegółów.")
        assertNotNull(unseen())
    }

    @Test fun `gdy telefon nie odda zapisów, aplikacja działa dalej`() {
        restart(object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? = throw SecurityException("nie wolno")
            override fun getPackageManager() = throw IllegalStateException("nie teraz")
        })
        crash("Nasz")
        assertContains(report(), "Nasz")
        assertNotNull(unseen())
        assertFalse(log.isLooping())
    }

    @Test fun `różne błędy bez szczegółów są osobno`() {
        remember(ApplicationExitInfo.REASON_CRASH, now.minusSeconds(20), "crash")
        remember(ApplicationExitInfo.REASON_ANR, now.minusSeconds(10), "Input dispatching timed out")
        val report = report()
        assertContains(report, ": błąd w aplikacji, szczegółów telefon nie zapisał")
        assertContains(report, ": aplikacja przestała odpowiadać")
    }

    @Test fun `pusty plik nie zasłania tego, co wie telefon`() {
        crash()
        File(context.filesDir, "awarie").listFiles()!!.single().writeText("")
        remember(ApplicationExitInfo.REASON_CRASH, now, "crash", pid = Process.myPid())
        assertContains(report(), "szczegółów telefon nie zapisał")
    }

    @Test fun `zwykłe zamknięcie nie jest błędem`() {
        remember(ApplicationExitInfo.REASON_LOW_MEMORY, now)
        remember(ApplicationExitInfo.REASON_SIGNALED, now, status = 9)
        assertNull(unseen())
        remember(ApplicationExitInfo.REASON_SIGNALED, now.plusSeconds(1), status = OsConstants.SIGSEGV)
        assertEquals("błąd w kodzie systemowym", unseen()?.title)
    }

    @Test fun `ten sam błąd z aplikacji i z telefonu jest jeden`() {
        crash("Nasz")
        remember(ApplicationExitInfo.REASON_CRASH, now.plusSeconds(300), "crash", pid = Process.myPid())
        val report = report()
        assertContains(report, "Nasz")
        assertFalse("szczegółów telefon nie zapisał" in report)
        // Inny proces to inny błąd, choćby w tej samej chwili
        remember(ApplicationExitInfo.REASON_CRASH, now, "crash", pid = Process.myPid() + 1)
        assertContains(report(), "szczegółów telefon nie zapisał")
    }

    @Test fun `obejrzany błąd nie wraca, a nowy tak`() {
        crash()
        assertNotNull(unseen())
        log.markSeen()
        assertNull(log.unseen.value)
        assertNull(unseen())
        crash()
        assertNotNull(unseen())
    }

    @Test fun `zostaje pięć ostatnich, a powtórzony błąd jest w raporcie raz`() {
        repeat(7) { crash("Błąd $it") }
        assertEquals(5, File(context.filesDir, "awarie").listFiles()!!.size)
        val report = report()
        assertFalse("Błąd 1" in report)
        assertContains(report, "Błąd 2")
        assertTrue(report.indexOf("Błąd 6") < report.indexOf("Błąd 5"))
        repeat(3) { crash("Ciągle to samo") }
        assertEquals(1, Regex("Ciągle to samo").findAll(report()).count())
    }

    @Test fun `dwa błędy zaraz po uruchomieniu zatrzymują zwykłe otwieranie`() {
        crash()
        assertFalse(log.isLooping())
        crash()
        assertTrue(log.isLooping())
        log.tryAgain()
        assertFalse(log.isLooping())
        restart()
        assertFalse(log.isLooping())
        crash()
        assertFalse(log.isLooping())
        crash()
        assertTrue(log.isLooping())
        now = now.plusSeconds(601)
        assertFalse(log.isLooping())
    }

    @Test fun `dwa błędy w odstępie dni to nie pętla`() {
        crash()
        crash(after = 3 * 24 * 3600)
        assertFalse(log.isLooping())
    }

    @Test fun `błąd po dłuższym używaniu nie zatrzymuje otwierania, chyba że liczy się od ponownej próby`() {
        crash()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(21))
        crash()
        assertFalse(log.isLooping())
        log.tryAgain()
        restart()
        repeat(2) { crash() }
        assertTrue(log.isLooping())
    }

    @Test fun `błędy systemowe jeden po drugim też zatrzymują otwieranie`() {
        remember(ApplicationExitInfo.REASON_CRASH_NATIVE, now.minusSeconds(90))
        assertFalse(log.isLooping())
        remember(ApplicationExitInfo.REASON_CRASH_NATIVE, now.minusSeconds(30))
        assertTrue(log.isLooping())
    }

    @Test fun `z ekranu awaryjnego da się wyjść także bez miejsca w telefonie i po cofnięciu zegara`() {
        repeat(2) { crash() }
        File(context.filesDir, "awarie/proba").mkdirs()
        log.tryAgain()
        assertFalse(log.isLooping())
        restart()
        assertTrue(log.isLooping())
        now = now.minusSeconds(2 * 24 * 3600)
        assertFalse(log.isLooping())
    }

    @Test fun `po aktualizacji otwieranie jest znowu zwykłe`() {
        repeat(2) { crash() }
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).lastUpdateTime = now.toEpochMilli()
        assertFalse(log.isLooping())
    }

    @Test fun `złapany błąd jest tylko w raporcie`() {
        repeat(7) {
            now = now.plusSeconds(1)
            log.note(IllegalStateException("Złapany $it"))
        }
        now = now.plusSeconds(1)
        log.note(IllegalStateException("Złapany 6"))
        val report = report()
        assertContains(report, "błąd, który nie wyłączył aplikacji")
        assertFalse("Złapany 2" in report)
        assertContains(report, "Złapany 5")
        assertEquals(5, File(context.filesDir, "awarie").listFiles()!!.size)
        assertNull(unseen())
        assertFalse(log.isLooping())
    }

    @Test fun `długi ślad jest skrócony, ale z każdą przyczyną`() {
        val deep = "A: x\n" + "\tat a.b\n".repeat(300) + "Caused by: B: y\n" + "\tat c.d\n".repeat(300)
        val short = shortTrace(deep)
        assertEquals(40, Regex("at a\\.b").findAll(short).count())
        assertContains(short, "Caused by: B: y")
        assertEquals(40, Regex("at c\\.d").findAll(short).count())
        val wordy = shortTrace("A: " + "x".repeat(20_000) + "\n" + "wiersz\n".repeat(500) + "\tat a.b\n")
        assertContains(wordy, "at a.b")
    }
}
