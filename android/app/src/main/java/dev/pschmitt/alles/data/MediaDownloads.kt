package dev.pschmitt.alles.data

import android.content.Context
import dev.pschmitt.alles.net.TvDownloadLink
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** Completed originals are published atomically and scoped to a server, user and library. */
class MediaDownloads(context: Context, private val scope: CoroutineScope) {
    data class Library(val server: String, val username: String, val service: String)

    @Serializable
    data class Entry(val id: String, val title: String, val filename: String = "original")

    data class Key(val library: Library, val id: String)

    sealed interface Status {
        data object Downloading : Status

        data class Failed(val message: String) : Status
    }

    private val root = File(context.noBackupFilesDir, "media")
    private val client =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    private val _status = MutableStateFlow<Map<Key, Status>>(emptyMap())
    val status = _status.asStateFlow()
    private val _changes = MutableStateFlow(0L)
    val changes = _changes.asStateFlow()

    private fun digest(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") {
            "%02x".format(it)
        }

    private fun directory(library: Library) =
        File(
            root,
            digest(listOf(library.server, library.username, library.service).joinToString("\n")),
        )

    private fun directory(key: Key) = File(directory(key.library), digest(key.id))

    fun localFile(key: Key): File? {
        val directory = directory(key)
        val entry = read(directory) ?: return null
        return file(directory, entry)
    }

    private fun file(directory: File, entry: Entry) =
        File(directory, entry.filename).takeIf {
            entry.filename == File(entry.filename).name && it.isFile
        }

    private fun read(directory: File): Entry? =
        runCatching { Json.decodeFromString<Entry>(File(directory, "info.json").readText()) }
            .getOrNull()

    fun entries(library: Library): List<Entry> =
        directory(library)
            .listFiles()
            .orEmpty()
            .filterNot { it.name.endsWith(".partial") }
            .mapNotNull { folder ->
                read(folder)?.takeIf { file(folder, it) != null }
            }
            .sortedBy { it.title.lowercase() }

    @Synchronized
    fun start(key: Key, title: String, link: suspend () -> TvDownloadLink) {
        if (_status.value[key] == Status.Downloading || localFile(key) != null) return
        _status.update { it + (key to Status.Downloading) }
        scope.launch {
            val published = directory(key)
            val pending = File(published.parentFile, published.name + ".partial")
            try {
                val ticket = link()
                require(ticket.url.startsWith('/') && !ticket.url.startsWith("//"))
                val suffix =
                    ticket.filename.substringAfterLast('.', "").takeIf {
                        it.matches(Regex("[A-Za-z0-9]{1,12}"))
                    }
                val filename = if (suffix == null) "original" else "original.$suffix"
                runInterruptible(Dispatchers.IO) {
                    pending.deleteRecursively()
                    check(pending.mkdirs()) { "Couldn't create the download directory." }
                    val request =
                        Request.Builder().url(key.library.server.trimEnd('/') + ticket.url).build()
                    client.newCall(request).execute().use { response ->
                        if (response.code != 200) throw IOException("Couldn't download this file.")
                        val body = response.body
                        val received =
                            File(pending, filename).outputStream().buffered().use { output ->
                                body.byteStream().use { it.copyTo(output) }
                            }
                        if (
                            received == 0L ||
                                (body.contentLength() >= 0 && body.contentLength() != received)
                        )
                            throw IOException("The download was incomplete.")
                    }
                    File(pending, "info.json")
                        .writeText(Json.encodeToString(Entry(key.id, title, filename)))
                    check(pending.renameTo(published)) { "Couldn't save the download." }
                }
                _status.update { it - key }
                _changes.update { it + 1 }
            } catch (error: CancellationException) {
                pending.deleteRecursively()
                _status.update { it - key }
                throw error
            } catch (_: Exception) {
                pending.deleteRecursively()
                _status.update { it + (key to Status.Failed("Couldn't save the download.")) }
            }
        }
    }

    @Synchronized
    fun delete(key: Key): Boolean {
        if (_status.value[key] == Status.Downloading) return false
        val deleted = directory(key).deleteRecursively()
        if (deleted) _changes.update { it + 1 }
        return deleted
    }
}
