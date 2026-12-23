package dev.pschmitt.alles.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncStatusTest {
    private val now = 1_000 * 60 * 60_000L

    private fun text(
        online: Boolean = true,
        serverDown: Boolean = false,
        refreshFailed: Boolean = false,
        minutesOld: Int? = 1,
        pending: Int = 0,
        failed: Int = 0,
    ) =
        syncStatus(
                online,
                serverDown,
                refreshFailed,
                minutesOld?.let { now - it * 60_000L },
                pending,
                failed,
                now,
            )
            .text

    @Test
    fun saysUpToDateOnlyForFreshData() {
        assertEquals("Up to date", text())
        assertEquals("Up to date", text(minutesOld = 40))
        assertEquals("Updated 2 h ago", text(minutesOld = 120))
        assertEquals("Can't update · 5 min ago", text(refreshFailed = true, minutesOld = 5))
        assertEquals("Connecting…", text(minutesOld = null))
    }

    @Test
    fun namesWhatWaitsAndWhatFailed() {
        assertEquals("Offline · 2 queued", text(online = false, pending = 2))
        assertEquals("Reconnecting · 3 min ago", text(false, serverDown = true, minutesOld = 3))
        assertEquals("Syncing 1…", text(pending = 1))
        assertEquals("1 not done", text(online = false, pending = 2, failed = 1))
    }
}
