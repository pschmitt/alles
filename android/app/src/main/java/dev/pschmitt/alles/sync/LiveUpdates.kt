package dev.pschmitt.alles.sync

import android.content.Context
import dev.pschmitt.alles.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Holds the server's event stream open while the app is in the foreground and turns events into
 * refreshes. Reconnects with backoff.
 */
class LiveUpdates(
    private val context: Context,
    private val repository: Repository,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var backoff = 1_000L
            while (isActive) {
                if (repository.session.token.value == null) {
                    delay(5_000)
                    continue
                }
                try {
                    repository.api.events().collect { event ->
                        backoff = 1_000L
                        when (event.type) {
                            "hello" -> {
                                if (
                                    repository.session.automaticLocationSharing ||
                                        repository.session.automaticDeviceSharing
                                ) {
                                    SyncWorker.kick(context)
                                }
                            }
                            "snapshot_changed" -> {
                                if (
                                    event.reason == "location_requests" ||
                                        event.reason == "device_requests"
                                ) {
                                    SyncWorker.kick(context)
                                }
                                repository.refresh()
                            }
                            "home_state" -> repository.refresh()
                            "chat_message" -> repository.syncChat(event.conversationId)
                            "notification" -> repository.showNotification(event)
                        }
                    }
                } catch (_: Exception) {
                    repository.markOffline()
                }
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
