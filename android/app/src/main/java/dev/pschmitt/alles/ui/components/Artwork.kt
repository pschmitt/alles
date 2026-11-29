package dev.pschmitt.alles.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.ui.theme.Alles
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A poster or thumbnail from a public URL (Jellyfin, TMDB, TVDB), loaded the way avatars are. A
 * film glyph stands in until it loads and when there is no picture.
 */
@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    privateArtwork: Boolean = false,
) {
    val context = LocalContext.current
    var image by
        remember(url, privateArtwork) {
            mutableStateOf(if (privateArtwork) null else url?.let(ArtworkCache::cached))
        }
    LaunchedEffect(url, privateArtwork) {
        if (url != null && image == null) {
            image =
                if (privateArtwork) ArtworkCache.loadPrivate(url)
                else ArtworkCache.load(context, url)
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(Alles.SurfaceHigh),
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Rounded.Movie, null, tint = Alles.Faint, modifier = Modifier.size(28.dp))
        }
    }
}

/** Pictures in memory and in the cache directory, refreshed once a week. */
private object ArtworkCache {
    private const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
    private const val MAX_WIDTH = 600
    private val memory = LruCache<String, ImageBitmap>(64)
    private val client = OkHttpClient()

    fun cached(url: String): ImageBitmap? = memory.get(url)

    suspend fun load(context: Context, url: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val file = File(File(context.cacheDir, "artwork").apply { mkdirs() }, key(url))
            val fresh =
                file.exists() && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS
            if (!fresh) {
                runCatching {
                    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        when {
                            response.isSuccessful -> file.writeBytes(response.body.bytes())
                            response.code == 404 -> file.delete()
                        }
                    }
                }
            }
            if (!file.exists()) return@withContext null
            decode(file)?.also { memory.put(url, it) }
        }

    suspend fun loadPrivate(url: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        val source = response.body.source()
                        if (!response.isSuccessful || source.request(4L * 1024 * 1024 + 1))
                            return@use null
                        val data = source.readByteArray()
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                        BitmapFactory.decodeByteArray(data, 0, data.size, sampled(bounds))
                            ?.asImageBitmap()
                    }
                }
                .getOrNull()
        }

    /** Decode no larger than needed: posters are shown at a fraction of their size. */
    private fun decode(file: File): ImageBitmap? {
        val bounds =
            BitmapFactory.Options()
                .apply { inJustDecodeBounds = true }
                .also { BitmapFactory.decodeFile(file.path, it) }
        return BitmapFactory.decodeFile(file.path, sampled(bounds))?.asImageBitmap()
    }

    private fun sampled(bounds: BitmapFactory.Options): BitmapFactory.Options {
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        return BitmapFactory.Options().apply { inSampleSize = sample }
    }

    private fun key(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") {
            "%02x".format(it)
        }
}
