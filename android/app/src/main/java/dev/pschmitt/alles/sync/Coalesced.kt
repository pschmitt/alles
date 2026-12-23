package dev.pschmitt.alles.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs [block] for a burst of triggers at most once per [gapMs]: at once for the first, and once
 * more at the end of the gap when others came meanwhile.
 */
class Coalesced(scope: CoroutineScope, gapMs: Long, block: suspend () -> Unit) {
    private val triggers = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (trigger in triggers) {
                block()
                delay(gapMs)
            }
        }
    }

    fun trigger() {
        triggers.trySend(Unit)
    }
}
