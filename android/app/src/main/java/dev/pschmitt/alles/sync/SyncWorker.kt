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
import androidx.work.workDataOf
import dev.pschmitt.alles.AllesApplication
import java.util.concurrent.TimeUnit

/**
 * Uploads the outbox, then refreshes the snapshot. Runs on demand (an action was queued, a push
 * said "sync") and every 30 minutes in case a push was missed; the periodic run also answers device
 * requests, last, because a location fix can take a while.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = AllesApplication.from(applicationContext).repository
        if (repository.session.token.value == null) return Result.success()
        val flushed = repository.flush()
        val refreshed = repository.refresh()
        val answered =
            !inputData.getBoolean(ANSWER, false) ||
                DeviceSharing.answerPending(applicationContext, repository)
        return if (answered && flushed && refreshed) Result.success() else Result.retry()
    }

    companion object {
        private const val NOW = "alles-sync-now"
        private const val PERIODIC = "alles-sync-periodic"
        private const val ANSWER = "answer"

        internal val network =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Sync now, and answer device requests on the side. */
        fun kick(context: Context) {
            upload(context)
            DeviceAnswerWorker.start(context)
        }

        /**
         * Send the outbox now. Leaves a running device answer alone: a tap must neither wait for a
         * location fix nor start it over.
         */
        fun upload(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(network)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .build()
            // Replacing also skips the wait of a failed run. A call that is under way still
            // finishes and is booked (see OutboxSender).
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }

        fun schedule(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(network)
                    .setInputData(workDataOf(ANSWER to true))
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }
    }
}

/** Answers this phone's pending device requests, apart from the outbox. */
class DeviceAnswerWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = AllesApplication.from(applicationContext).repository
        return if (DeviceSharing.answerPending(applicationContext, repository)) Result.success()
        else Result.retry()
    }

    companion object {
        private const val NOW = "alles-device-answers"

        fun start(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<DeviceAnswerWorker>()
                    .setConstraints(SyncWorker.network)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
