package dev.pschmitt.alles.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.ui.theme.Alles
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** The user's Gravatar in a circle; the initial on lime until it loads or when there is none. */
@Composable
fun Avatar(
    name: String,
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = (size.value * 0.42f).sp,
) {
    val context = LocalContext.current
    var image by remember(url) { mutableStateOf(url?.let(AvatarCache::cached)) }
    LaunchedEffect(url) {
        if (url != null && image == null) image = AvatarCache.load(context, url)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(CircleShape).background(Alles.Lime),
    ) {
        Crossfade(image, label = "avatar") { bitmap ->
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                if (bitmap != null) {
                    Image(
                        bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        name.take(1).uppercase().ifEmpty { "·" },
                        style = MaterialTheme.typography.titleLarge,
                        fontSize = fontSize,
                        color = Alles.Ink,
                    )
                }
            }
        }
    }
}

/** Gravatar images in memory and in the cache directory, refreshed once a day. */
private object AvatarCache {
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private val memory = LruCache<String, ImageBitmap>(8)
    private val client = OkHttpClient()

    fun cached(url: String): ImageBitmap? = memory.get(url)

    suspend fun load(context: Context, url: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val file = File(File(context.cacheDir, "avatars").apply { mkdirs() }, key(url))
            val fresh =
                file.exists() && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS
            if (!fresh) {
                runCatching {
                    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        when {
                            response.isSuccessful -> file.writeBytes(response.body.bytes())
                            // No Gravatar for this address: show the initial.
                            response.code == 404 -> file.delete()
                        }
                    }
                }
            }
            if (!file.exists()) return@withContext null
            BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.also { memory.put(url, it) }
        }

    private fun key(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") {
            "%02x".format(it)
        }
}
