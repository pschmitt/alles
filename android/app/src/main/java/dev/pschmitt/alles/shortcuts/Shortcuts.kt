package dev.pschmitt.alles.shortcuts

import android.app.Activity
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
import kotlinx.coroutines.launch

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

/** Runs a shortcut from the launcher without opening the app (queued if offline). */
class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(ShortcutPublisher.EXTRA_ID)
        if (id != null) {
            val app = AllesApplication.from(this)
            app.scope.launch { app.repository.runShortcut(id) }
            Toast.makeText(this, "On it", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
