package dev.pschmitt.alles.shortcuts

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.R
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.components.askFirst
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mirrors the server's shortcuts as launcher shortcuts (long-press the icon). */
object ShortcutPublisher {
    const val ACTION = "dev.pschmitt.alles.RUN_SHORTCUT"
    const val EXTRA_ID = "shortcut_id"

    fun publish(context: Context, shortcuts: List<Shortcut>) {
        val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtMost(4)
        val infos =
            shortcuts
                .sortedByDescending { it.pinned }
                .take(max)
                .mapIndexed { rank, shortcut ->
                    ShortcutInfoCompat.Builder(context, shortcut.id)
                        .setShortLabel(shortcut.title)
                        .setLongLabel(shortcut.subtitle ?: shortcut.title)
                        .setIcon(IconCompat.createWithResource(context, iconFor(shortcut.icon)))
                        .setRank(rank)
                        .setIntent(
                            Intent(context, ShortcutActivity::class.java)
                                .setAction(ACTION)
                                .putExtra(EXTRA_ID, shortcut.id)
                        )
                        .build()
                }
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, infos) }
    }

    private fun iconFor(name: String) =
        if (name == "moon") R.drawable.ic_moon else R.drawable.ic_bolt
}

/** The platform dialog for a tile set to "Ask first" (launcher shortcuts, Quick Settings). */
fun askFirstDialog(
    context: Context,
    shortcut: Shortcut,
    onDone: () -> Unit = {},
    run: () -> Unit,
): AlertDialog {
    val ask = shortcut.askFirst(run)
    return AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(ask.title)
        .setMessage(ask.text)
        .setPositiveButton(ask.action) { _, _ -> ask.run() }
        .setNegativeButton("Cancel", null)
        .setOnDismissListener { onDone() }
        .create()
}

/**
 * Runs a shortcut from the launcher without opening the app (queued if offline); a tile set to "Ask
 * first" asks here first.
 */
class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(ShortcutPublisher.EXTRA_ID) ?: return finish()
        val app = AllesApplication.from(this)
        val run = {
            app.scope.launch { app.repository.runShortcut(id) }
            Toast.makeText(this, "On it", Toast.LENGTH_SHORT).show()
        }
        app.scope.launch {
            val shortcut = app.repository.state.first().snapshot?.shortcuts?.find { it.id == id }
            withContext(Dispatchers.Main) {
                if (isFinishing) return@withContext
                if (shortcut?.confirm != true) {
                    run()
                    finish()
                } else
                    askFirstDialog(this@ShortcutActivity, shortcut, onDone = { finish() }) { run() }
                        .show()
            }
        }
    }
}
