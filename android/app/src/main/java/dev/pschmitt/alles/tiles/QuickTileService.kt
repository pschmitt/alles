package dev.pschmitt.alles.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.shortcuts.askFirstDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A Quick Settings tile for the first pinned shortcut ("Good night"). */
class QuickTileService : TileService() {
    private val app
        get() = AllesApplication.from(this)

    override fun onStartListening() {
        app.scope.launch {
            val shortcut =
                app.repository.state.first().snapshot?.shortcuts?.firstOrNull { it.pinned }
            qsTile?.apply {
                label = shortcut?.title ?: "alles"
                state = if (shortcut == null) Tile.STATE_UNAVAILABLE else Tile.STATE_INACTIVE
                updateTile()
            }
        }
    }

    override fun onClick() {
        app.scope.launch {
            val shortcut =
                app.repository.state.first().snapshot?.shortcuts?.firstOrNull { it.pinned }
                    ?: return@launch
            val run = {
                app.scope.launch { app.repository.runShortcut(shortcut.id) }
                Unit
            }
            if (!shortcut.confirm) return@launch run()
            // "Ask first": a dialog over the Quick Settings panel.
            withContext(Dispatchers.Main) {
                showDialog(askFirstDialog(this@QuickTileService, shortcut, run = run))
            }
        }
    }
}
