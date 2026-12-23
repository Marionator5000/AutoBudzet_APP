package pl.autobudzet.app.drive

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

fun googleDrive() = DriveApi(OkHttpClient(), "https://www.googleapis.com/".toHttpUrl())

/** Dziennik prób z wersji 0.001: pokazuje, czy dostęp do Dysku nie wygasa po 7 dniach. Znika w etapie 1. */
class DriveProbe(private val context: Context) {
    private val prefs = context.getSharedPreferences("proba-dysku", Context.MODE_PRIVATE)

    init {
        state.value = prefs.getString(LOG, "").orEmpty().lines().filter { it.isNotBlank() }
    }

    val log: StateFlow<List<String>> = state

    @Synchronized
    fun add(source: String, result: String) {
        val line = "${LocalDateTime.now().format(FORMAT)}  $source: $result"
        val lines = (listOf(line) + state.value).take(40)
        prefs.edit { putString(LOG, lines.joinToString("\n")) }
        state.value = lines
    }

    fun checkInBackgroundNow() {
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<DriveProbeWorker>().setConstraints(online).setInitialDelay(5, TimeUnit.SECONDS).build(),
        )
    }

    fun checkDaily() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "proba-dysku", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DriveProbeWorker>(24, TimeUnit.HOURS).setConstraints(online).build(),
        )
    }

    private companion object {
        const val LOG = "dziennik"
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM, HH:mm")
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val state = MutableStateFlow<List<String>>(emptyList())
    }
}

class DriveProbeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = checkDrive(DriveAuth(applicationContext)::token, googleDrive())
        DriveProbe(applicationContext).add("w tle", result)
        return Result.success()
    }
}
