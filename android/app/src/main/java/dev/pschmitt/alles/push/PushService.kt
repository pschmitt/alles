package dev.pschmitt.alles.push

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.MainActivity
import dev.pschmitt.alles.R
import dev.pschmitt.alles.net.PushPayload
import dev.pschmitt.alles.net.PushSubscription
import dev.pschmitt.alles.sync.SyncWorker
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService as UnifiedPushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/**
 * Background pushes through UnifiedPush. The server encrypts every message (RFC 8291) to keys the
 * connector generated; the connector decrypts here.
 */
class PushService : UnifiedPushService() {
    private val app
        get() = AllesApplication.from(this)

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        if (app.repository.session.directNotifications) return
        val keys = endpoint.pubKeySet ?: return
        app.scope.launch {
            runCatching {
                    app.repository.api.subscribePush(
                        PushSubscription(endpoint.url, keys.pubKey, keys.auth)
                    )
                    app.repository.session.pushEndpoint = endpoint.url
                }
                .onFailure { SyncWorker.kick(this@PushService) }
        }
    }

    override fun onMessage(message: PushMessage, instance: String) {
        if (!message.decrypted) return
        val payload =
            runCatching {
                    app.repository.api.json.decodeFromString<PushPayload>(
                        message.content.decodeToString()
                    )
                }
                .getOrNull() ?: return
        SyncWorker.kick(this)
        if (payload.type == "notification" && !app.repository.session.directNotifications)
            Notifications.show(this, payload)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        app.repository.session.pushEndpoint = null
    }

    override fun onUnregistered(instance: String) {
        app.repository.session.pushEndpoint = null
        app.scope.launch { runCatching { app.repository.api.unsubscribePush() } }
    }
}

object Push {
    /** Register with the saved distributor (no UI). */
    fun ensureRegistered(context: Context) {
        if (AllesApplication.from(context).repository.session.directNotifications) return
        if (UnifiedPush.getAckDistributor(context) == null) return
        register(context)
    }

    /** After sign-in: pick the current or default distributor, then register. */
    fun setUp(activity: Activity) {
        if (AllesApplication.from(activity).repository.session.directNotifications) return
        if (UnifiedPush.getDistributors(activity).isEmpty()) {
            Toast.makeText(
                    activity,
                    "Install a UnifiedPush distributor such as ntfy.",
                    Toast.LENGTH_LONG,
                )
                .show()
            return
        }
        UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { ok -> if (ok) register(activity) }
    }

    private fun register(context: Context) {
        val app = AllesApplication.from(context)
        app.scope.launch {
            val vapid =
                runCatching { app.repository.api.vapid().publicKey }.getOrNull() ?: return@launch
            runCatching {
                UnifiedPush.register(context, messageForDistributor = "alles", vapid = vapid)
            }
        }
    }

    fun unregister(context: Context) = runCatching { UnifiedPush.unregister(context) }
}

object Notifications {
    fun show(context: Context, payload: PushPayload) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        )
            return
        val intent =
            Intent(context, MainActivity::class.java).apply {
                payload.url?.let { data = Uri.parse(it) }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        val pending =
            PendingIntent.getActivity(
                context,
                (payload.tag ?: payload.title).hashCode(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat.Builder(context, AllesApplication.CHANNEL_NOTIFICATIONS)
                .setSmallIcon(R.drawable.ic_bolt)
                .setColor(0xFFC8F031.toInt())
                .setContentTitle(payload.title)
                .setContentText(payload.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
                .setAutoCancel(true)
                .setContentIntent(pending)
                .apply {
                    val tag = payload.tag ?: payload.title ?: "alles"
                    payload.actions.take(3).forEachIndexed { index, action ->
                        NotificationActions.pendingIntent(context, tag, index, action)?.let {
                            addAction(0, action.title, it)
                        }
                    }
                }
                .build()
        NotificationManagerCompat.from(context)
            .notify(payload.tag ?: payload.title ?: "alles", 0, notification)
    }
}
