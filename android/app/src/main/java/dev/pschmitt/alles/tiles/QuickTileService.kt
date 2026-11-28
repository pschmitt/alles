package dev.pschmitt.alles.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pschmitt.alles.AllesApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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
            app.repository.runShortcut(shortcut.id)
        }
    }
}
