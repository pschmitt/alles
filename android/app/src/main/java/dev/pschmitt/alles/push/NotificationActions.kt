package dev.pschmitt.alles.push

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.MainActivity
import dev.pschmitt.alles.R
import dev.pschmitt.alles.net.PushAction
import dev.pschmitt.alles.update.UpdateError
import dev.pschmitt.alles.update.installLatest
import dev.pschmitt.alles.update.shizukuReady
import kotlinx.coroutines.launch

/**
 * Buttons on notifications. The server sends commands from a fixed list; anything else is ignored.
 * Commands that open something use an activity intent directly (Android blocks activities started
 * from a receiver after a notification tap); the rest run in the background.
 */
object NotificationActions {
    const val UPDATE_APP = "update_app"
    const val OPEN_URL = "open_url"
    const val RUN_SHORTCUT = "run_shortcut"
    const val COMPLETE_TASK = "complete_task"

    private const val EXTRA_COMMAND = "command"
    private const val EXTRA_ARG = "arg"
    private const val EXTRA_TAG = "tag"

    /** The intent for one button, or null when this app version does not know the command. */
    fun pendingIntent(
        context: Context,
        tag: String,
        index: Int,
        action: PushAction,
    ): PendingIntent? {
        val request = (tag + action.id).hashCode() + index
        val piFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun activity(uri: Uri) =
            PendingIntent.getActivity(
                context,
                request,
                Intent(context, MainActivity::class.java).apply {
                    data = uri
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                piFlags,
            )
        fun broadcast(arg: String?) =
            PendingIntent.getBroadcast(
                context,
                request,
                Intent(context, NotificationActionReceiver::class.java).apply {
                    putExtra(EXTRA_COMMAND, action.command)
                    putExtra(EXTRA_ARG, arg)
                    putExtra(EXTRA_TAG, tag)
                },
                piFlags,
            )
        return when (action.command) {
            // Without Shizuku the update needs the user: open the update dialog.
            UPDATE_APP ->
                if (shizukuReady()) broadcast(null) else activity(Uri.parse("alles://update"))
            OPEN_URL -> {
                val url = action.args["url"] ?: return null
                when {
                    url.startsWith("alles://") -> activity(Uri.parse(url))
                    url.startsWith("https://") ->
                        PendingIntent.getActivity(
                            context,
                            request,
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            piFlags,
                        )
                    else -> null
                }
            }
            RUN_SHORTCUT -> action.args["shortcutId"]?.let(::broadcast)
            COMPLETE_TASK -> action.args["taskId"]?.let(::broadcast)
            else -> null
        }
    }

    internal fun handle(context: Context, intent: Intent) {
        val app = AllesApplication.from(context)
        intent.getStringExtra(EXTRA_TAG)?.let {
            NotificationManagerCompat.from(context).cancel(it, 0)
        }
        val arg = intent.getStringExtra(EXTRA_ARG)
        when (intent.getStringExtra(EXTRA_COMMAND)) {
            UPDATE_APP -> UpdateWorker.start(context)
            RUN_SHORTCUT -> arg?.let { app.scope.launch { app.repository.runShortcut(it) } }
            COMPLETE_TASK -> arg?.let { app.scope.launch { app.repository.closeTask(it) } }
        }
    }
}

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        NotificationActions.handle(context, intent)
}

/** Downloads, verifies and installs the latest release through Shizuku, with a notification. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        status(context, "Updating Alles…", "Downloading the latest release.", ongoing = true)
        val message =
            try {
                if (!shizukuReady()) "Open Alles and start Shizuku or Sui to update."
                else if (installLatest(context))
                    "Installing the update. Alles restarts when it is done."
                else "Alles is already up to date."
            } catch (e: UpdateError) {
                e.message ?: "The update failed."
            } catch (_: java.io.IOException) {
                return Result.retry()
            }
        status(context, "Alles update", message, ongoing = false)
        return Result.success()
    }

    companion object {
        private const val WORK = "app-update"
        private const val TAG = "app-update"

        fun start(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    WORK,
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<UpdateWorker>()
                        .setConstraints(
                            Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .build()
                        )
                        .build(),
                )
        }

        private fun status(context: Context, title: String, text: String, ongoing: Boolean) {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
            val open =
                PendingIntent.getActivity(
                    context,
                    TAG.hashCode(),
                    Intent(context, MainActivity::class.java).apply {
                        data = Uri.parse("alles://update")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val notification =
                NotificationCompat.Builder(context, AllesApplication.CHANNEL_NOTIFICATIONS)
                    .setSmallIcon(R.drawable.ic_bolt)
                    .setColor(0xFFC8F031.toInt())
                    .setContentTitle(title)
                    .setContentText(text)
                    .setOngoing(ongoing)
                    .setProgress(0, 0, ongoing)
                    .setAutoCancel(!ongoing)
                    .setContentIntent(open)
                    .build()
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(TAG, 0, notification)
        }
    }
}

/**
 * After a reboot or an app update (including one installed from an Update now button) Android has
 * stopped the app: bring back the chosen notification delivery without waiting for it to be opened.
 */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action != Intent.ACTION_BOOT_COMPLETED &&
                intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        )
            return
        val session = AllesApplication.from(context).repository.session
        if (session.token.value == null) return
        if (
            session.directNotifications &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
        ) {
            DirectNotificationService.start(context)
        } else {
            Push.ensureRegistered(context)
        }
        dev.pschmitt.alles.sync.SyncWorker.kick(context)
    }
}
