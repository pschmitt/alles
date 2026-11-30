package dev.pschmitt.alles.ui.components

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Material Design Icons by name (`mdi:lightbulb`), as Home Assistant uses them, loaded from the
 * server in batches. [get] answers from memory and asks for what it lacks; the map is snapshot
 * state, so composables showing an icon redraw once it arrives.
 */
object MdiIcons {
    private val cache = mutableStateMapOf<String, ImageVector>()
    private val wanted = mutableSetOf<String>()
    private var pending = false

    /** Set at startup: where to load from and the scope to do it in. */
    var scope: CoroutineScope? = null
    var loader: (suspend (List<String>) -> Map<String, String>)? = null

    /** A blank icon of the right size while the real one loads. */
    val Blank: ImageVector =
        ImageVector.Builder(
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
            .build()

    fun get(name: String): ImageVector? {
        cache[name]?.let {
            return it
        }
        request(name)
        return null
    }

    private fun request(name: String) {
        val scope = scope ?: return
        val loader = loader ?: return
        synchronized(this) {
            if (!wanted.add(name) || pending) return
            pending = true
        }
        scope.launch {
            delay(40)
            val names =
                synchronized(this@MdiIcons) {
                    pending = false
                    wanted.filter { it !in cache }.take(200)
                }
            val found =
                try {
                    loader(names)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Offline: forget them, so the next look asks again.
                    synchronized(this@MdiIcons) { wanted.removeAll(names.toSet()) }
                    return@launch
                }
            val vectors = found.mapValues { (_, path) -> vector(path) }
            withContext(Dispatchers.Main) { cache.putAll(vectors) }
        }
    }

    private fun vector(path: String): ImageVector =
        ImageVector.Builder(
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
            .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
            .build()
}
