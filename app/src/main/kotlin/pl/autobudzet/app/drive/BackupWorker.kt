package pl.autobudzet.app.drive

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pl.autobudzet.app.AutoBudzetApp
import pl.autobudzet.core.BackupKind
import java.util.concurrent.TimeUnit

/** Codzienna kopia w tle. Gdy nic się nie zmieniło, nie robi nic. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = (applicationContext as AutoBudzetApp).backups.backup(BackupKind.DZIENNA)
        // Brak zgody nie minie od ponawiania; pokaże go ekran „Więcej”
        return if (result is BackupResult.Failed) Result.retry() else Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("kopia", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
