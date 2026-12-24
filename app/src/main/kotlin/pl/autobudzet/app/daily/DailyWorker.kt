package pl.autobudzet.app.daily

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import pl.autobudzet.app.AutoBudzetApp
import java.time.LocalDateTime

/** Budzi się o 9:00, a na koniec umawia następny dzień; praca okresowa Androida nie trzyma się godziny. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AutoBudzetApp
        try {
            app.dailyCheck.runIfDue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Na przykład baza chwilowo niedostępna; jutro albo przy otwarciu aplikacji sprawdzi ponownie
            app.crashes.note(e)
        }
        schedule(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        // Nigdy „failure”: przerwałoby umówiony właśnie następny dzień
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val request = OneTimeWorkRequestBuilder<DailyWorker>().setInitialDelay(untilNextNine(LocalDateTime.now())).build()
            WorkManager.getInstance(context).enqueueUniqueWork("codziennie", policy, request)
        }
    }
}
