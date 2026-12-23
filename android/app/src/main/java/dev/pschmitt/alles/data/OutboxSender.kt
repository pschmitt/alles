package dev.pschmitt.alles.data

import dev.pschmitt.alles.data.db.OutboxDao
import dev.pschmitt.alles.data.db.PendingAction
import dev.pschmitt.alles.net.ActionResult
import dev.pschmitt.alles.net.ApiException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Sends queued actions in order: to Home Assistant itself where possible, else to alles.
 *
 * An action that may already have run is never sent a second time by another way, unless repeating
 * it is harmless ([HaDirect.Call.repeatable]). alles knows an action by its id, so asking alles
 * again is always safe.
 */
class OutboxSender(
    private val outbox: OutboxDao,
    private val now: () -> Long,
    /** The Home Assistant call for an action, or null when it is not one. */
    private val callFor: suspend (PendingAction) -> HaDirect.Call?,
    /** Calls Home Assistant; null without its address and token. */
    private val direct: (suspend (HaDirect.Call) -> HaDirect.Outcome)?,
    private val server: suspend (PendingAction) -> ActionResult,
    /** The action was given up on, for this reason. */
    private val onFailed: suspend (PendingAction, String) -> Unit,
) {
    data class Result(
        val changed: Boolean = false,
        val sentDirectly: Boolean = false,
        /** Why something is still queued; null when everything was handled. */
        val error: IOException? = null,
    )

    suspend fun run(): Result {
        var changed = false
        var sentDirectly = false
        var error: IOException? = null
        // Home actions keep their order: once one is stuck, later ones wait behind it.
        var homeStuck = false
        for (action in outbox.all()) {
            val call = callFor(action)
            val home = call != null || action.kind in homeKinds
            if (home && homeStuck) continue
            if (action.route == PendingAction.ROUTE_DIRECT && call?.repeatable != true) {
                // Stopped in the middle of a call: it may have run.
                giveUp(action, UNCONFIRMED)
                changed = true
                continue
            }
            if (call != null && direct != null && mayGoDirect(action, call)) {
                when (sendDirect(action, call, direct)) {
                    HaDirect.Outcome.DONE -> {
                        changed = true
                        sentDirectly = true
                        continue
                    }
                    HaDirect.Outcome.UNKNOWN ->
                        if (!call.repeatable) {
                            onFailed(action, UNCONFIRMED)
                            changed = true
                            sentDirectly = true
                            continue
                        }
                    HaDirect.Outcome.NOT_RUN -> {}
                }
            }
            // alles did not answer a moment ago: only direct calls are worth trying now.
            if (error != null) {
                if (home) homeStuck = true
                continue
            }
            try {
                // Kept if this is cut off: from then on only alles can tell whether it ran.
                if (home) outbox.setRoute(action.id, PendingAction.ROUTE_SERVER)
                val result = server(action)
                if (result.status == "done") outbox.remove(action.id)
                else giveUp(action, result.error ?: result.status)
                changed = true
            } catch (e: IOException) {
                val api = e as? ApiException
                if (api?.unauthorized == true) return Result(changed, sentDirectly, e)
                if (api?.permanent == true) {
                    giveUp(action, api.readable.ifBlank { "alles refused it (${api.code})" })
                    changed = true
                    continue
                }
                outbox.failed(action.id, e.message)
                if (home && notRun(e)) outbox.setRoute(action.id, null)
                if (home) homeStuck = true
                error = e
            }
        }
        return Result(changed, sentDirectly, error)
    }

    /** Old actions go to alles, which expires them: nobody wants a garage door hours later. */
    private fun mayGoDirect(action: PendingAction, call: HaDirect.Call) =
        now() - action.createdAt <= MAX_AGE_MS &&
            (action.route != PendingAction.ROUTE_SERVER || call.repeatable)

    /** The call and its bookkeeping belong together, even when the worker is stopped meanwhile. */
    private suspend fun sendDirect(
        action: PendingAction,
        call: HaDirect.Call,
        direct: suspend (HaDirect.Call) -> HaDirect.Outcome,
    ): HaDirect.Outcome =
        withContext(NonCancellable) {
            outbox.setRoute(action.id, PendingAction.ROUTE_DIRECT)
            val outcome = direct(call)
            when {
                outcome == HaDirect.Outcome.DONE -> outbox.remove(action.id)
                outcome == HaDirect.Outcome.UNKNOWN && !call.repeatable ->
                    outbox.giveUp(action.id, UNCONFIRMED, now())
                else -> outbox.setRoute(action.id, action.route)
            }
            outcome
        }

    private suspend fun giveUp(action: PendingAction, reason: String) {
        outbox.giveUp(action.id, reason, now())
        onFailed(action, reason)
    }

    /** The request never got to alles, or alles is not running. */
    private fun notRun(e: IOException) =
        e is ConnectException ||
            e is UnknownHostException ||
            e is NoRouteToHostException ||
            (e is ApiException && (e.code == 429 || e.code == 502 || e.code == 503))

    companion object {
        /** The same age at which the server expires a queued action. */
        const val MAX_AGE_MS = 6 * 60 * 60 * 1000L
        const val UNCONFIRMED = "Home Assistant didn't confirm it. Check before you try again."

        private val homeKinds =
            setOf(
                Kinds.RUN_SHORTCUT,
                Kinds.TILE_CONTROL,
                Kinds.HOME_TOGGLE,
                Kinds.ENTITY_CONTROL,
            )
    }
}
