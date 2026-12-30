package pl.autobudzet.app.daily

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.ZonedDateTime
import pl.autobudzet.app.AutoBudzetApp

/** Budzi się o 9:00, a na koniec umawia następny dzień; praca okresowa Androida nie trzyma się godziny. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Gdy się nie uda, jutro albo przy otwarciu aplikacji sprawdzi ponownie
        (applicationContext as AutoBudzetApp).checkReminders()
        schedule(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        // Nigdy „failure”: przerwałoby umówiony właśnie następny dzień
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val request = OneTimeWorkRequestBuilder<DailyWorker>().setInitialDelay(untilNextNine(ZonedDateTime.now())).build()
            WorkManager.getInstance(context).enqueueUniqueWork("codziennie", policy, request)
        }
    }
}
