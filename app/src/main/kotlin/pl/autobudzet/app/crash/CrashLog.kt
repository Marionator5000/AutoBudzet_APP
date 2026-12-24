package pl.autobudzet.app.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.system.OsConstants
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import pl.autobudzet.app.BuildConfig

/** Jedno wyłączenie aplikacji przez błąd; [head] to okoliczności, a [trace] ślad techniczny. */
data class Crash(val at: Instant, val title: String, val head: String, val trace: String)

/**
 * Zapisuje, dlaczego aplikacja się wyłączyła, i czyta to, co zapamiętał o tym sam telefon, także sprzed tej wersji.
 * Niczego nie wysyła: opis leży w telefonie, a użytkownik może go zobaczyć i skopiować.
 */
class CrashLog(private val context: Context, private val now: () -> Instant = Instant::now) {
    private val dir get() = File(context.filesDir, "awarie")
    private var started = SystemClock.elapsedRealtime()

    /** Zgoda na zwykłe otwarcie, ważna w tym procesie także wtedy, gdy nie da się jej zapisać. */
    private var allowed = false

    /** Nazwa otwartego ekranu, bez numerów wpisów i treści. */
    @Volatile var screen = "start"

    private val _unseen = MutableStateFlow<Crash?>(null)

    /** Ostatnie wyłączenie, o którym użytkownik jeszcze nie wie. */
    val unseen: StateFlow<Crash?> = _unseen

    fun install() {
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                write(thread, error)
            } catch (_: Throwable) {
                // Zapis nie może przeszkodzić systemowi w obsłudze błędu
            }
            system?.uncaughtException(thread, error)
        }
    }

    internal fun write(thread: Thread, error: Throwable) {
        dir.mkdirs()
        val seconds = seconds()
        File(dir, "${now().toEpochMilli()}-$seconds-${Process.myPid()}.txt").writeText(describe(thread, seconds, error))
        saved().dropLast(KEPT).forEach { it.file.delete() }
    }

    /** Błąd, który złapano, więc aplikacja działa dalej. Widać go tylko w raporcie. */
    fun note(error: Throwable) {
        try {
            dir.mkdirs()
            File(dir, "${now().toEpochMilli()}$CAUGHT").writeText(describe(Thread.currentThread(), seconds(), error))
            caught().dropLast(KEPT).forEach { it.delete() }
        } catch (_: Exception) {
            // Zapis jest tylko pomocą w szukaniu przyczyny
        }
    }

    private fun seconds() = (SystemClock.elapsedRealtime() - started) / 1000

    private fun describe(thread: Thread, seconds: Long, error: Throwable) =
        "Wersja ${BuildConfig.VERSION_NAME}, ekran $screen, wątek ${thread.name}, $seconds s od uruchomienia\n${shortTrace(error.stackTraceToString())}"

    private fun caught(): List<File> = dir.listFiles().orEmpty().filter { it.name.endsWith(CAUGHT) && it.name.removeSuffix(CAUGHT).toLongOrNull() != null }.sortedBy { it.name.removeSuffix(CAUGHT).toLong() }

    /**
     * Czy ta wersja dwa razy z rzędu wyłączyła się zaraz po uruchomieniu. Wtedy zwykłe otwieranie nie ma sensu,
     * a użytkownik nie miałby jak zobaczyć opisu ani zainstalować poprawki.
     */
    fun isLooping(): Boolean {
        if (allowed) return false
        val now = now()
        // Przy błędach systemowych nie wiadomo, ile aplikacja działała, ale dwa w kilka minut to też pętla
        val early = saved().filter { it.seconds <= EARLY_SECONDS }.map { it.at } + remembered().filter { !it.isOurs }.map { it.at }
        val since = maxOf(mark(TRIED), updated())
        // Po cofnięciu zegara błąd „z przyszłości” zatrzymywałby aplikację aż do tamtej daty
        val last = early.filter { it > since && it <= now }.sorted().takeLast(2)
        return last.size == 2 && Duration.between(last[0], last[1]) <= Duration.ofMinutes(5) && Duration.between(last[1], now) < Duration.ofMinutes(10)
    }

    /** Następne otwarcie ma być zwykłe; dopiero dwa nowe błędy znowu je zatrzymają. */
    fun tryAgain() {
        allowed = true
        started = SystemClock.elapsedRealtime()
        mark(TRIED, now())
    }

    suspend fun refresh() = withContext(Dispatchers.IO) { _unseen.value = crashes().lastOrNull()?.takeIf { it.at > mark(SEEN) } }

    fun markSeen() {
        mark(SEEN, now())
        _unseen.value = null
    }

    /** Wszystko, co wiadomo o wyłączeniach, od najnowszego; do skopiowania. */
    suspend fun report(): String = withContext(Dispatchers.IO) { reportNow() }

    internal fun reportNow(): String = buildString {
        appendLine("AutoBudżet ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        appendLine("Wolne miejsce w telefonie: ${context.filesDir.usableSpace / 1_000_000} MB")
        val exits = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) history().map(::line) else emptyList()
        if (exits.isNotEmpty()) {
            appendLine("\nOstatnie zamknięcia według telefonu:")
            exits.forEach(::appendLine)
        }
        val crashes = crashes()
        if (crashes.isEmpty()) append("\nTelefon nie pamięta żadnego błędu aplikacji.")
        crashes.reversed().distinctBy { it.title to it.trace.ifEmpty { it.head } }.take(KEPT).forEach { append("\n${time(it.at)}: ${it.title}\n${it.head}\n${it.trace}\n") }
        caught().reversed().mapNotNull { file -> read(file)?.let { time(Instant.ofEpochMilli(file.name.removeSuffix(CAUGHT).toLong())) to it } }.distinctBy { it.second.substringAfter('\n') }
            .forEach { (at, text) -> append("\n$at: błąd, który nie wyłączył aplikacji\n$text\n") }
    }.take(LONGEST)

    /** Od najstarszego. */
    private fun crashes(): List<Crash> {
        val own = saved().mapNotNull { saved ->
            // Przy braku miejsca zostaje pusty plik; wtedy więcej powie telefon
            val text = read(saved.file)?.ifBlank { null } ?: return@mapNotNull null
            saved.pid to Crash(saved.at, "błąd w aplikacji", text.substringBefore('\n'), text.substringAfter('\n', ""))
        }
        // Ten sam błąd zapisują i aplikacja, i telefon; telefon dopiero po zamknięciu komunikatu, czasem kilka minut później
        val others = remembered().filter { exit -> !exit.isOurs || own.none { (pid, crash) -> pid == exit.pid && crash.at <= exit.at } }
        return (own.map { it.second } + others.map { Crash(it.at, it.title, it.description, it.trace()) }).sortedBy { it.at }
    }

    private class Saved(val file: File, val at: Instant, val seconds: Long, val pid: Int)

    private fun read(file: File): String? = try {
        file.readText()
    } catch (_: IOException) {
        null
    }

    private fun saved(): List<Saved> = dir.listFiles().orEmpty().mapNotNull { file ->
        val (at, seconds, pid) = NAME.matchEntire(file.name)?.destructured ?: return@mapNotNull null
        Saved(file, Instant.ofEpochMilli(at.toLong()), seconds.toLong(), pid.toInt())
    }.sortedBy { it.at }

    private fun mark(name: String): Instant = try {
        Instant.ofEpochMilli(File(dir, name).readText().toLong())
    } catch (_: IOException) {
        Instant.EPOCH
    } catch (_: NumberFormatException) {
        Instant.EPOCH
    }

    private fun mark(name: String, at: Instant) {
        try {
            dir.mkdirs()
            File(dir, name).writeText(at.toEpochMilli().toString())
        } catch (_: IOException) {
            // Brak miejsca: pasek pokaże się jeszcze raz
        }
    }

    /** Kiedy zainstalowano tę wersję; błędy poprzedniej już się nie liczą. */
    private fun updated(): Instant = try {
        Instant.ofEpochMilli(context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime)
    } catch (_: Exception) {
        Instant.EPOCH
    }

    /** Błąd zapamiętany przez telefon; [isOurs] to zwykły wyjątek, który zapisuje też sama aplikacja. */
    private class Remembered(val at: Instant, val pid: Int, val title: String, val description: String, val isOurs: Boolean, val trace: () -> String)

    private fun remembered(): List<Remembered> = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) emptyList() else history().mapNotNull { exit ->
        val title = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH -> "błąd w aplikacji, szczegółów telefon nie zapisał"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "błąd w kodzie systemowym"
            // Ten sam błąd, gdy telefon nie zdążył go opisać; zwykłe zamknięcie przez system ma inny sygnał
            ApplicationExitInfo.REASON_SIGNALED -> if (exit.status in FATAL_SIGNALS) "błąd w kodzie systemowym" else return@mapNotNull null
            ApplicationExitInfo.REASON_ANR -> "aplikacja przestała odpowiadać"
            else -> return@mapNotNull null
        }
        Remembered(Instant.ofEpochMilli(exit.timestamp), exit.pid, title, exit.description.orEmpty(), exit.reason == ApplicationExitInfo.REASON_CRASH) { trace(exit) }
    }

    /** Wszystkie błędy, nie tylko odczytu: czytanie zapisów o awariach samo nie może wyłączyć aplikacji. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun history(): List<ApplicationExitInfo> = try {
        context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 0)
    } catch (_: Exception) {
        emptyList()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun trace(exit: ApplicationExitInfo): String = try {
        val bytes = exit.traceInputStream?.use { it.readBytes() }
        when {
            bytes == null -> ""
            exit.reason == ApplicationExitInfo.REASON_ANR -> mainThread(bytes.decodeToString())
            else -> nativeTrace(bytes)
        }
    } catch (_: Exception) {
        "Nie da się odczytać szczegółów."
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun line(exit: ApplicationExitInfo) =
        "${time(Instant.ofEpochMilli(exit.timestamp))} powód ${exit.reason}, stan ${exit.status}, ważność ${exit.importance}, pamięć ${exit.pss / 1000} MB${exit.description?.let { ", $it" }.orEmpty()}"

    private fun time(at: Instant) = LocalDateTime.ofInstant(at, ZoneId.systemDefault()).format(TIME)

    private companion object {
        const val KEPT = 5
        const val EARLY_SECONDS = 20
        const val LONGEST = 24_000
        val FATAL_SIGNALS = setOf(OsConstants.SIGILL, OsConstants.SIGABRT, OsConstants.SIGBUS, OsConstants.SIGFPE, OsConstants.SIGSEGV)
        const val CAUGHT = "-zlapany.txt"
        const val SEEN = "widziane"
        const val TRIED = "proba"
        val NAME = Regex("""(\d{1,15})-(\d{1,15})-(\d{1,9})\.txt""")
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM.yyyy HH:mm:ss")
    }
}
