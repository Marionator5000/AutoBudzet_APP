package pl.autobudzet.app.daily

import android.content.Context
import android.database.SQLException
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pl.autobudzet.app.AutoBudzetApp
import java.time.LocalDateTime

/** Budzi się o 9:00, a na koniec umawia następny dzień; praca okresowa Androida nie trzyma się godziny. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            (applicationContext as AutoBudzetApp).dailyCheck.runIfDue()
        } catch (_: SQLException) {
            // Baza chwilowo niedostępna; jutro albo przy otwarciu aplikacji sprawdzi ponownie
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
