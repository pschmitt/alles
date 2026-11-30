package dev.pschmitt.alles.data

import android.content.Context
import android.util.Log
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.TvDownloadLink
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads originals for offline playback. A download runs while [DownloadService] keeps the
 * process in the foreground with a progress notification; a dropped connection resumes from the
 * bytes already saved, and completed files are published atomically, scoped to a server, user and
 * library.
 */
class MediaDownloads(private val context: Context, private val scope: CoroutineScope) {
    data class Library(val server: String, val username: String, val service: String)

    @Serializable
    data class Entry(
        val id: String,
        val title: String,
        val filename: String = "original",
        /** The artwork's server path, for the On this device cards. */
        val poster: String? = null,
    )

    data class Key(val library: Library, val id: String)

    sealed interface Status {
        val title: String

        /** [total] is null while the size is unknown. */
        data class Downloading(
            override val title: String,
            val received: Long = 0,
            val total: Long? = null,
            val bytesPerSecond: Long = 0,
        ) : Status {
            val fraction: Float?
                get() = total?.takeIf { it > 0 }?.let { (received.toFloat() / it).coerceIn(0f, 1f) }
        }

        data class Failed(override val title: String, val message: String) : Status
    }

    private class Pending(
        val title: String,
        val link: suspend () -> TvDownloadLink,
        val poster: String?,
    )

    private class Retryable(message: String) : IOException(message)

    private val root = File(context.noBackupFilesDir, "media")
    private val client =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    private val _status = MutableStateFlow<Map<Key, Status>>(emptyMap())
    val status = _status.asStateFlow()
    private val _changes = MutableStateFlow(0L)
    val changes = _changes.asStateFlow()
    private val jobs = mutableMapOf<Key, Job>()
    private val requests = mutableMapOf<Key, Pending>()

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

    private fun pending(key: Key) = directory(key).let { File(it.parentFile, it.name + ".partial") }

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
            .mapNotNull { folder -> read(folder)?.takeIf { file(folder, it) != null } }
            .sortedBy { it.title.lowercase() }

    @Synchronized
    fun start(
        key: Key,
        title: String,
        poster: String? = null,
        link: suspend () -> TvDownloadLink,
    ) {
        if (_status.value[key] is Status.Downloading || localFile(key) != null) return
        requests[key] = Pending(title, link, poster)
        _status.update { it + (key to Status.Downloading(title)) }
        DownloadService.start(context)
        jobs[key] = scope.launch { run(key, title, poster, link) }
    }

    /** The size of a saved original, in bytes. */
    fun size(key: Key): Long? = localFile(key)?.length()

    /** Starts a failed download again, resuming from what it saved. */
    @Synchronized
    fun retry(key: Key): Boolean {
        val request = requests[key] ?: return false
        if (_status.value[key] !is Status.Failed) return false
        _status.update { it - key }
        start(key, request.title, request.poster, request.link)
        return true
    }

    /** Stops a download and throws away what it saved; a failed one is just forgotten. */
    @Synchronized
    fun cancel(key: Key) {
        val job = jobs.remove(key)
        requests.remove(key)
        job?.cancel()
        if (job == null) {
            pending(key).deleteRecursively()
            _status.update { it - key }
        }
        DownloadNotifications.dismissResult(context, key)
    }

    @Synchronized
    fun cancelAll() {
        _status.value.keys.toList().forEach(::cancel)
    }

    @Synchronized
    fun delete(key: Key): Boolean {
        if (_status.value[key] is Status.Downloading) return false
        val deleted = directory(key).deleteRecursively()
        if (deleted) _changes.update { it + 1 }
        return deleted
    }

    private suspend fun run(
        key: Key,
        title: String,
        poster: String?,
        link: suspend () -> TvDownloadLink,
    ) {
        val published = directory(key)
        val pending = pending(key)
        try {
            var attempt = 0
            while (true) {
                try {
                    download(key, title, poster, link, pending, published)
                    break
                } catch (error: Retryable) {
                    attempt += 1
                    Log.w(TAG, "Download of ${key.id} interrupted (attempt $attempt)", error)
                    if (attempt >= ATTEMPTS) throw error
                    delay(2_000L * attempt)
                }
            }
            synchronized(this) {
                jobs.remove(key)
                requests.remove(key)
                _status.update { it - key }
            }
            _changes.update { it + 1 }
            DownloadNotifications.finished(context, key, title)
        } catch (error: CancellationException) {
            pending.deleteRecursively()
            synchronized(this) { _status.update { it - key } }
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Download of ${key.id} failed", error)
            val message = describe(error)
            synchronized(this) {
                jobs.remove(key)
                _status.update { it + (key to Status.Failed(title, message)) }
            }
            DownloadNotifications.failed(context, key, title, message)
        }
    }

    private suspend fun download(
        key: Key,
        title: String,
        poster: String?,
        link: suspend () -> TvDownloadLink,
        pending: File,
        published: File,
    ) {
        // A fresh ticket for every attempt: they are short-lived and bound to the session.
        val ticket =
            try {
                link()
            } catch (error: ApiException) {
                if (error.code == 502 || error.code == 503) throw Retryable(error.readable)
                throw error
            } catch (error: IOException) {
                throw Retryable(error.message ?: "network error")
            }
        require(ticket.url.startsWith('/') && !ticket.url.startsWith("//"))
        val suffix =
            ticket.filename.substringAfterLast('.', "").takeIf {
                it.matches(Regex("[A-Za-z0-9]{1,12}"))
            }
        val filename = if (suffix == null) "original" else "original.$suffix"
        runInterruptible(Dispatchers.IO) {
            if (!pending.isDirectory && !pending.mkdirs())
                throw IOException("Couldn't create the download folder.")
            val target = File(pending, filename)
            // A partial file under another name belongs to an older ticket: start over.
            pending.listFiles()?.filter { it.name != filename }?.forEach { it.delete() }
            val have = if (target.isFile) target.length() else 0L
            val request =
                Request.Builder()
                    .url(key.library.server.trimEnd('/') + ticket.url)
                    .apply { if (have > 0) header("Range", "bytes=$have-") }
                    .build()
            try {
                client.newCall(request).execute().use { response ->
                    val append =
                        when (response.code) {
                            206 -> true
                            200 -> false
                            416 -> return@use // Already have every byte.
                            502,
                            503,
                            504 -> throw Retryable("The media server didn't answer.")
                            404 -> throw Retryable("The download link expired.")
                            else -> throw ApiException.from(response.code, response.body.string())
                        }
                    val body = response.body
                    val start = if (append) have else 0L
                    val total =
                        response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                            ?: body.contentLength().takeIf { it >= 0 }?.plus(start)
                    var received = start
                    var lastUpdate = 0L
                    var windowStart = System.nanoTime()
                    var windowBytes = 0L
                    var speed = 0L
                    FileOutputStream(target, append).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(256 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                received += read
                                windowBytes += read
                                val now = System.nanoTime()
                                if (now - windowStart >= 1_000_000_000L) {
                                    speed = windowBytes * 1_000_000_000L / (now - windowStart)
                                    windowStart = now
                                    windowBytes = 0
                                }
                                if (now - lastUpdate >= 500_000_000L) {
                                    lastUpdate = now
                                    progress(key, Status.Downloading(title, received, total, speed))
                                }
                            }
                        }
                    }
                    if (received == 0L || (total != null && total != received))
                        throw Retryable("The download was incomplete.")
                }
            } catch (error: SocketTimeoutException) {
                throw Retryable("The connection stalled.")
            } catch (error: ConnectException) {
                throw Retryable("Couldn't reach the server.")
            } catch (error: UnknownHostException) {
                throw Retryable("Couldn't reach the server.")
            } catch (error: InterruptedIOException) {
                throw error
            } catch (error: Retryable) {
                throw error
            } catch (error: ApiException) {
                throw error
            } catch (error: IOException) {
                if (error.message?.contains("ENOSPC") == true)
                    throw IOException("There isn't enough storage left.")
                throw Retryable(error.message ?: "network error")
            }
            File(pending, "info.json")
                .writeText(Json.encodeToString(Entry(key.id, title, filename, poster)))
            // A leftover folder without a valid entry would block the rename.
            if (published.exists() && read(published) == null) published.deleteRecursively()
            if (!pending.renameTo(published)) throw IOException("Couldn't save the download.")
        }
    }

    @Synchronized
    private fun progress(key: Key, status: Status.Downloading) {
        if (_status.value[key] is Status.Downloading) _status.update { it + (key to status) }
    }

    private fun describe(error: Exception): String =
        when (error) {
            is ApiException ->
                when (error.code) {
                    401 -> "Sign in again to download."
                    403 -> error.readable.ifBlank { "Download isn't available for this item." }
                    else -> error.readable.ifBlank { "The server answered ${error.code}." }
                }
            is Retryable -> "${error.message} Tap Retry to continue where it stopped."
            else -> error.message ?: "Couldn't save the download."
        }

    companion object {
        private const val TAG = "MediaDownloads"
        private const val ATTEMPTS = 4
    }
}
