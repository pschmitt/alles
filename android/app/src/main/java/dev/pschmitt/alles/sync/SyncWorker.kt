package dev.pschmitt.alles.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.pschmitt.alles.AllesApplication
import java.util.concurrent.TimeUnit

/**
 * Uploads the outbox, then refreshes the snapshot. Runs on demand (an action was queued, a push
 * said "sync") and every 30 minutes in case a push was missed.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = AllesApplication.from(applicationContext)
        val repository = app.repository
        if (repository.session.token.value == null) return Result.success()
        val shared = LocationSharing.answerPending(applicationContext, repository)
        val answered = DeviceSharing.answerPending(applicationContext, repository)
        val flushed = repository.flush()
        val refreshed = repository.refresh()
        return if (shared && answered && flushed && refreshed) Result.success() else Result.retry()
    }

    companion object {
        private const val NOW = "alles-sync-now"
        private const val PERIODIC = "alles-sync-periodic"

        private val network =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun kick(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(network)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }

        fun schedule(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(network)
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }
    }
}
