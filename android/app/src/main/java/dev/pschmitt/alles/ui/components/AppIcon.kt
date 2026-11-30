package dev.pschmitt.alles.ui.components

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Launcher icons of installed apps, loaded once per package and size. */
object AppIcons {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    fun cached(packageName: String, sizePx: Int): ImageBitmap? = cache["$packageName@$sizePx"]

    /** The app's icon, or null when it isn't installed on this phone. */
    suspend fun load(context: Context, packageName: String, sizePx: Int): ImageBitmap? {
        val key = "$packageName@$sizePx"
        cache[key]?.let {
            return it
        }
        if (key in missing) return null
        return withContext(Dispatchers.IO) {
            try {
                context.packageManager
                    .getApplicationIcon(packageName)
                    .toBitmap(sizePx, sizePx)
                    .asImageBitmap()
                    .also { cache[key] = it }
            } catch (_: PackageManager.NameNotFoundException) {
                missing += key
                null
            }
        }
    }
}

/**
 * An installed app's own icon at [size]; [fallback] while it loads and when the app isn't on this
 * phone.
 */
@Composable
fun AppIcon(
    packageName: String,
    size: Dp,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    var icon by
        remember(packageName, sizePx) { mutableStateOf(AppIcons.cached(packageName, sizePx)) }
    LaunchedEffect(packageName, sizePx) {
        if (icon == null) icon = AppIcons.load(context, packageName, sizePx)
    }
    val loaded = icon
    if (loaded != null) Image(loaded, contentDescription = null, modifier = modifier.size(size))
    else fallback()
}
