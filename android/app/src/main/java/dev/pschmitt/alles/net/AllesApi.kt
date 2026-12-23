package dev.pschmitt.alles.net

import dev.pschmitt.alles.data.SessionStore
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

data class ChatUpload(val name: String, val body: RequestBody)

class ApiException(val code: Int, message: String) : IOException(message) {
    val unauthorized: Boolean
        get() = code == 401

    /** The server's own refusal, not a proxy's: on the snapshot it means the account is gone. */
    val refusedByServer: Boolean
        get() =
            code == 403 &&
                runCatching {
                        Json.parseToJsonElement(message.orEmpty())
                            .jsonObject["error"]
                            ?.jsonPrimitive
                            ?.contentOrNull
                    }
                    .getOrNull() == "forbidden"

    /** The server's `message` (its error bodies are `{"error", "message"}`), else the raw text. */
    val readable: String
        get() =
            runCatching {
                    Json.parseToJsonElement(message.orEmpty())
                        .jsonObject["message"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                }
                .getOrNull() ?: message.orEmpty()

    /** Retrying cannot help (validation errors and the like). */
    val permanent: Boolean
        get() = code in 400..499 && code != 408 && code != 429

    /** The proxy answered for a server that is restarting or down. */
    val serverDown: Boolean
        get() = code in 502..504

    companion object {
        /**
         * An error from a response body: the server's JSON as it is, but never a proxy's HTML page
         * (it answers for a server that is restarting) as a message.
         */
        fun from(code: Int, body: String): ApiException {
            val friendly =
                when {
                    code in 502..504 ->
                        "The server is restarting or unreachable. Try again in a moment."
                    body.trimStart().startsWith("<") ->
                        "The server sent an unexpected answer ($code). Try again in a moment."
                    else -> null
                }
            return ApiException(code, friendly ?: body.take(300))
        }
    }
}

/** Result of a conditional snapshot fetch. */
sealed interface SnapshotFetch {
    data class Fresh(val json: String, val etag: String?) : SnapshotFetch

    data object NotModified : SnapshotFetch
}

class AllesApi(private val session: SessionStore) {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private val client =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                val token = session.token.value
                chain.proceed(
                    if (token != null && request.header("Authorization") == null)
                        request.newBuilder().header("Authorization", "Bearer $token").build()
                    else request
                )
            }
            .build()

    /** No read timeout: live events and chat replies stay open for a long time. */
    private val streamingClient =
        client
            .newBuilder()
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

    private val jsonType = "application/json".toMediaType()

    private fun url(path: String) = session.serverUrl + path

    private suspend fun execute(request: Request): Response = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) =
                    cont.resumeWith(Result.failure(e))

                override fun onResponse(call: Call, response: Response) =
                    cont.resumeWith(Result.success(response))
            }
        )
    }

    /** Like [execute], without a read timeout: large files take a while. */
    private suspend fun streamingExecute(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = streamingClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) =
                        cont.resumeWith(Result.failure(e))

                    override fun onResponse(call: Call, response: Response) =
                        cont.resumeWith(Result.success(response))
                }
            )
        }

    private suspend fun body(request: Request): String =
        execute(request).use { response ->
            val text = withContext(Dispatchers.IO) { response.body.string() }
            if (!response.isSuccessful) throw ApiException.from(response.code, text)
            text
        }

    private suspend inline fun <reified T> get(path: String): T =
        json.decodeFromString(body(Request.Builder().url(url(path)).build()))

    private suspend inline fun <reified B, reified T> post(path: String, payload: B): T =
        json.decodeFromString(
            body(
                Request.Builder()
                    .url(url(path))
                    .post(json.encodeToString(payload).toRequestBody(jsonType))
                    .build()
            )
        )

    private suspend inline fun <reified B, reified T> put(path: String, payload: B): T =
        json.decodeFromString(
            body(
                Request.Builder()
                    .url(url(path))
                    .put(json.encodeToString(payload).toRequestBody(jsonType))
                    .build()
            )
        )

    private fun userPath(user: String, rest: String) =
        "/api/v1/users/${java.net.URLEncoder.encode(user, "UTF-8")}/$rest"

    suspend fun profile(user: String): Profile = get(userPath(user, "profile"))

    /** Throws [ApiException] 409 when someone else changed the profile first. */
    suspend fun saveProfile(user: String, update: ProfileUpdate): Profile =
        put(userPath(user, "profile"), update)

    suspend fun entities(user: String): List<HaEntity> = get(userPath(user, "entities"))

    suspend fun avatar(user: String): AvatarInfo = get(userPath(user, "avatar"))

    /** Upload a JPEG/PNG photo (already scaled down) as the user's picture. */
    suspend fun uploadAvatar(user: String, jpeg: ByteArray): AvatarInfo =
        json.decodeFromString(
            body(
                Request.Builder()
                    .url(url(userPath(user, "avatar")))
                    .put(jpeg.toRequestBody("image/jpeg".toMediaType()))
                    .build()
            )
        )

    suspend fun removeAvatar(user: String): AvatarInfo =
        json.decodeFromString(
            body(Request.Builder().url(url(userPath(user, "avatar"))).delete().build())
        )

    // --- Task details ------------------------------------------------------------

    private fun taskPath(id: String) = "/api/v1/tasks/${java.net.URLEncoder.encode(id, "UTF-8")}"

    suspend fun task(id: String): TaskDetail = get(taskPath(id))

    suspend fun updateTask(id: String, update: TaskUpdate): TaskDetail =
        json.decodeFromString(
            body(
                Request.Builder()
                    .url(url(taskPath(id)))
                    .patch(json.encodeToString(update).toRequestBody(jsonType))
                    .build()
            )
        )

    suspend fun addTaskComment(id: String, content: String): TaskComment =
        post("${taskPath(id)}/comments", NewComment(content))

    suspend fun stashScenes(query: String, page: Int): StashResults =
        get("/api/v1/stash/scenes?q=${java.net.URLEncoder.encode(query, "UTF-8")}&page=$page")

    suspend fun stashDownloads(): List<TvDownload> = get("/api/v1/stash/downloads")

    suspend fun stashPlay(id: String): StashLink =
        post("/api/v1/stash/scenes/$id/play", JsonObject(emptyMap()))

    suspend fun stashDownload(id: String): TvDownloadLink =
        post("/api/v1/stash/scenes/$id/download", JsonObject(emptyMap()))

    // --- Files (the user's own Nextcloud) ----------------------------------------

    private fun pathQuery(path: String) = "path=${java.net.URLEncoder.encode(path, "UTF-8")}"

    suspend fun files(path: String): FileListing = get("/api/v1/files?${pathQuery(path)}")

    /** Names containing every word of [query], in [path] and every folder under it. */
    suspend fun searchFiles(path: String, query: String): FileSearchResults =
        get(
            "/api/v1/files/search?${pathQuery(path)}&q=${java.net.URLEncoder.encode(query, "UTF-8")}"
        )

    /** The file into [target]; returns its type. */
    suspend fun downloadFile(path: String, target: File): String =
        streamingExecute(
                Request.Builder().url(url("/api/v1/files/content?${pathQuery(path)}")).build()
            )
            .use { response ->
                if (!response.isSuccessful) {
                    val text = withContext(Dispatchers.IO) { response.body.string() }
                    throw ApiException.from(response.code, text)
                }
                withContext(Dispatchers.IO) {
                    target.outputStream().use { output ->
                        response.body.byteStream().use { it.copyTo(output) }
                    }
                }
                response.body.contentType()?.let { "${it.type}/${it.subtype}" }
                    ?: "application/octet-stream"
            }

    /** Nextcloud's square thumbnail of a file. */
    suspend fun filePreview(fileId: Long, size: Int): ByteArray =
        execute(Request.Builder().url(url("/api/v1/files/preview?id=$fileId&size=$size")).build())
            .use { response ->
                if (!response.isSuccessful) throw ApiException(response.code, "No preview.")
                withContext(Dispatchers.IO) {
                    val source = response.body.source()
                    if (source.request(2 * 1024 * 1024 + 1L)) throw IOException("Too large.")
                    source.readByteArray()
                }
            }

    /** Writes [body] to [path]; throws [ApiException] 409 when a file is there already. */
    suspend fun uploadFile(path: String, body: RequestBody, overwrite: Boolean) {
        streamingExecute(
                Request.Builder()
                    .url(
                        url(
                            "/api/v1/files/content?${pathQuery(path)}" +
                                if (overwrite) "&overwrite=true" else ""
                        )
                    )
                    .put(body)
                    .build()
            )
            .use { response ->
                if (!response.isSuccessful) {
                    val text = withContext(Dispatchers.IO) { response.body.string() }
                    throw ApiException.from(response.code, text)
                }
            }
    }

    suspend fun createFolder(path: String) {
        body(
            Request.Builder()
                .url(url("/api/v1/files/folder"))
                .post(json.encodeToString(mapOf("path" to path)).toRequestBody(jsonType))
                .build()
        )
    }

    suspend fun moveFile(from: String, to: String) {
        body(
            Request.Builder()
                .url(url("/api/v1/files/move"))
                .post(
                    json.encodeToString(mapOf("from" to from, "to" to to)).toRequestBody(jsonType)
                )
                .build()
        )
    }

    /** To the user's Nextcloud trash bin. */
    suspend fun deleteFile(path: String) {
        body(Request.Builder().url(url("/api/v1/files?${pathQuery(path)}")).delete().build())
    }

    // --- TV ----------------------------------------------------------------------

    suspend fun tv(): TvOverview = get("/api/v1/tv")

    suspend fun tvItemDetails(id: String): TvItemDetails = get("/api/v1/tv/items/$id")

    suspend fun downloadDetails(id: Long, page: String): TvDownloadDetails =
        get("/api/v1/$page/downloads/$id")

    suspend fun tvRequestDetails(id: Long): TvRequestDetails = get("/api/v1/tv/requests/$id")

    suspend fun tvCancelRequest(id: Long) {
        body(Request.Builder().url(url("/api/v1/tv/requests/$id")).delete().build())
    }

    suspend fun tvOriginalDownload(id: String): TvDownloadLink =
        post("/api/v1/tv/items/$id/download", JsonObject(emptyMap()))

    suspend fun tvSearch(query: String): List<TvSearchResult> =
        get("/api/v1/tv/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}")

    /** Movies, shows and episodes in the Jellyfin library matching [query]. */
    suspend fun tvLibrary(query: String): List<TvItem> =
        get("/api/v1/tv/library?q=${java.net.URLEncoder.encode(query, "UTF-8")}")

    suspend fun tvRequest(mediaType: String, tmdbId: Long) {
        body(
            Request.Builder()
                .url(url("/api/v1/tv/requests"))
                .post(json.encodeToString(TvRequestBody(mediaType, tmdbId)).toRequestBody(jsonType))
                .build()
        )
    }

    suspend fun changeDownload(id: Long, command: String, page: String): String {
        val path = "/api/v1/$page/downloads/$id"
        val request = Request.Builder()
        val message =
            when (command) {
                "remove",
                "delete" -> {
                    request.url(url("$path?deleteData=${command == "delete"}")).delete()
                    if (command == "delete") "Deleted" else "Removed"
                }
                "start",
                "stop" -> {
                    request.url(url("$path/$command")).post(ByteArray(0).toRequestBody())
                    if (command == "start") "Resumed" else "Paused"
                }
                else -> error("Unknown download command")
            }
        body(request.build())
        return message
    }

    /** A server-relative path (stream and subtitle URLs) as a full URL. */
    fun absoluteUrl(path: String) = if (path.startsWith("http")) path else url(path)

    suspend fun tvPlay(request: TvPlayRequest): TvPlayback = post("/api/v1/tv/play", request)

    /** Save the position in Jellyfin; `stopped` also frees the stream and ends the token. */
    suspend fun tvProgress(token: String, positionMs: Long, stopped: Boolean) {
        body(
            Request.Builder()
                .url(url("/api/v1/tv/play/${java.net.URLEncoder.encode(token, "UTF-8")}/progress"))
                .post(json.encodeToString(TvProgress(positionMs, stopped)).toRequestBody(jsonType))
                .build()
        )
    }

    // --- Admin ---------------------------------------------------------------

    suspend fun recipients(): List<Recipient> = get("/api/v1/admin/users")

    /** Whether each service alles talks to is up right now. */
    suspend fun adminServices(fresh: Boolean = false): ServicesReport =
        get("/api/v1/admin/services${if (fresh) "?fresh=true" else ""}")

    suspend fun notificationDevices(): List<NotificationDevice> =
        get("/api/v1/admin/notify/devices")

    suspend fun adminNotify(request: AdminNotify) {
        body(
            Request.Builder()
                .url(url("/api/v1/admin/notify"))
                .post(json.encodeToString(request).toRequestBody(jsonType))
                .build()
        )
    }

    /** "Ask a phone": all of [recipient]'s phones, or the one with [deviceId]. */
    suspend fun requestDevice(recipient: String, property: String, deviceId: String? = null) {
        body(
            Request.Builder()
                .url(url("/api/v1/admin/device"))
                .post(
                    json
                        .encodeToString(AdminDeviceRequest(recipient, property, deviceId))
                        .toRequestBody(jsonType)
                )
                .build()
        )
    }

    suspend fun sentDevices(): SentDevices = get("/api/v1/admin/device")

    suspend fun adminAnnouncements(): List<AdminAnnouncement> = get("/api/v1/admin/announcements")

    suspend fun announce(announcement: NewAnnouncement) {
        body(
            Request.Builder()
                .url(url("/api/v1/admin/announcements"))
                .post(json.encodeToString(announcement).toRequestBody(jsonType))
                .build()
        )
    }

    suspend fun clearAnnouncement(id: String) {
        body(Request.Builder().url(url("/api/v1/admin/announcements/$id")).delete().build())
    }

    /** Hide an announcement for this user. */
    suspend fun dismissAnnouncement(id: String) {
        body(
            Request.Builder()
                .url(url("/api/v1/announcements/$id/dismiss"))
                .post(ByteArray(0).toRequestBody(jsonType))
                .build()
        )
    }

    suspend fun deviceRequests(): List<DeviceRequest> = get("/api/v1/device/requests")

    suspend fun answerDevice(id: String, answer: DeviceAnswer) {
        body(
            Request.Builder()
                .url(url("/api/v1/device/requests/$id"))
                .post(json.encodeToString(answer).toRequestBody(jsonType))
                .build()
        )
    }

    fun loginUrl(challenge: String, state: String): String =
        "${session.serverUrl}/auth/login?redirect_uri=alles://auth&state=$state" +
            "&code_challenge=$challenge&code_challenge_method=S256"

    suspend fun redeem(code: String, verifier: String, deviceName: String): TokenResponse =
        post("/api/v1/auth/token", TokenRequest(code, verifier, deviceName))

    suspend fun impersonate(username: String): TokenResponse =
        post("/api/v1/auth/impersonate", mapOf("username" to username))

    suspend fun logout() {
        execute(
                Request.Builder()
                    .url(url("/api/v1/auth/logout"))
                    .post(ByteArray(0).toRequestBody())
                    .build()
            )
            .close()
    }

    suspend fun snapshot(etag: String?): SnapshotFetch {
        val request =
            Request.Builder()
                .url(url("/api/v1/snapshot"))
                .apply { if (etag != null) header("If-None-Match", etag) }
                .build()
        return execute(request).use { response ->
            when {
                response.code == 304 -> SnapshotFetch.NotModified
                response.isSuccessful ->
                    SnapshotFetch.Fresh(
                        withContext(Dispatchers.IO) { response.body.string() },
                        response.header("ETag"),
                    )
                else ->
                    throw ApiException.from(
                        response.code,
                        withContext(Dispatchers.IO) { response.body.string() },
                    )
            }
        }
    }

    /** Upload one outbox entry. */
    suspend fun action(
        id: String,
        kind: String,
        params: JsonObject,
        createdAt: Long,
    ): ActionResult {
        val payload = buildJsonObject {
            put("id", id)
            put("kind", kind)
            put("params", params)
            put("createdAt", createdAt)
        }
        return post("/api/v1/actions", payload)
    }

    suspend fun conversations(archived: Boolean = false): List<Conversation> =
        get("/api/v1/chat/conversations" + if (archived) "?archived=true" else "")

    suspend fun archiveConversation(id: String, archived: Boolean) {
        body(
            Request.Builder()
                .url(url("/api/v1/chat/conversations/$id/archive"))
                .post("""{"archived":$archived}""".toRequestBody(jsonType))
                .build()
        )
    }

    suspend fun deleteConversation(id: String) {
        body(Request.Builder().url(url("/api/v1/chat/conversations/$id")).delete().build())
    }

    suspend fun messages(conversationId: String): List<ChatMessage> =
        get("/api/v1/chat/conversations/$conversationId/messages")

    private fun chatAttachmentRequest(
        conversation: String,
        message: String,
        index: Int,
        thumbnail: Boolean,
    ): Request =
        Request.Builder()
            .url(
                url(
                    "/api/v1/chat/conversations/$conversation/messages/$message/attachments/$index" +
                        if (thumbnail) "?thumbnail=true" else ""
                )
            )
            .build()

    suspend fun chatThumbnail(conversation: String, message: String, index: Int): ByteArray =
        execute(chatAttachmentRequest(conversation, message, index, thumbnail = true)).use {
            response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Preview unavailable.")
            withContext(Dispatchers.IO) {
                val source = response.body.source()
                if (source.request(512 * 1024 + 1L)) throw IOException("Preview is too large.")
                source.readByteArray()
            }
        }

    suspend fun downloadChatAttachment(
        conversation: String,
        message: String,
        index: Int,
        target: File,
    ): String =
        execute(chatAttachmentRequest(conversation, message, index, thumbnail = false)).use {
            response ->
            if (!response.isSuccessful)
                throw ApiException(response.code, "This attachment is unavailable.")
            withContext(Dispatchers.IO) {
                target.outputStream().use { output ->
                    response.body.byteStream().use { it.copyTo(output) }
                }
            }
            response.body.contentType()?.let { "${it.type}/${it.subtype}" }
                ?: "application/octet-stream"
        }

    private fun commentFileRequest(task: String, comment: String, thumbnail: Boolean): Request =
        Request.Builder()
            .url(
                url(
                    "/api/v1/tasks/$task/comments/$comment/file" +
                        if (thumbnail) "?thumbnail=true" else ""
                )
            )
            .build()

    /** Todoist's thumbnail of an image on a task comment. */
    suspend fun commentThumbnail(task: String, comment: String): ByteArray =
        execute(commentFileRequest(task, comment, thumbnail = true)).use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Preview unavailable.")
            withContext(Dispatchers.IO) {
                val source = response.body.source()
                if (source.request(4 * 1024 * 1024 + 1L)) throw IOException("Preview is too large.")
                source.readByteArray()
            }
        }

    /** A task comment's file into [target]; returns its type. */
    suspend fun downloadCommentFile(task: String, comment: String, target: File): String =
        execute(commentFileRequest(task, comment, thumbnail = false)).use { response ->
            if (!response.isSuccessful)
                throw ApiException(response.code, "This attachment is unavailable.")
            withContext(Dispatchers.IO) {
                target.outputStream().use { output ->
                    response.body.byteStream().use { it.copyTo(output) }
                }
            }
            response.body.contentType()?.let { "${it.type}/${it.subtype}" }
                ?: "application/octet-stream"
        }

    suspend fun weather(): WeatherDetail = get("/api/v1/weather")

    /** Home Assistant's address and the user's token, for calling it directly. */
    suspend fun haDirect(): HaDirectAccess = get("/api/v1/ha/direct")

    /** Material Design Icons' paths by name (`mdi:lightbulb`), for [MdiIcons]. */
    suspend fun mdiPaths(names: List<String>): Map<String, String> =
        get(
            "/api/v1/icons/mdi?names=${java.net.URLEncoder.encode(names.joinToString(","), "UTF-8")}"
        )

    /** Icon names for the icon picker's search. */
    suspend fun mdiSearch(query: String): List<String> =
        get("/api/v1/icons/mdi/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}")

    /** Actionable entities (the search tile) or sensors (the sensor picker). */
    suspend fun haEntities(query: String, kind: String = "actionable"): List<EntityView> =
        get("/api/v1/ha/entities?kind=$kind&q=${java.net.URLEncoder.encode(query, "UTF-8")}")

    suspend fun haHistory(entityId: String, hours: Int): EntityHistory =
        get("/api/v1/ha/entities/$entityId/history?hours=$hours")

    suspend fun vapid(): Vapid = get("/api/v1/push/vapid")

    suspend fun subscribePush(subscription: PushSubscription) {
        execute(
                Request.Builder()
                    .url(url("/api/v1/push/subscriptions"))
                    .post(json.encodeToString(subscription).toRequestBody(jsonType))
                    .build()
            )
            .use { if (!it.isSuccessful) throw ApiException(it.code, "push registration failed") }
    }

    suspend fun unsubscribePush() {
        execute(Request.Builder().url(url("/api/v1/push/subscriptions")).delete().build()).close()
    }

    /** Send a chat message; emits the reply stream until `done` or `error`. */
    fun sendMessage(message: SendMessage, attachments: List<ChatUpload>): Flow<StreamEvent> {
        val metadata = json.encodeToString(message)
        val body =
            if (attachments.isEmpty()) metadata.toRequestBody(jsonType)
            else {
                MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("message", metadata)
                    .apply {
                        attachments.forEach { addFormDataPart("attachments", it.name, it.body) }
                    }
                    .build()
            }
        return sse(Request.Builder().url(url("/api/v1/chat/messages")).post(body).build()) { _, data
            ->
            json.decodeFromString<StreamEvent>(data)
        }
    }

    suspend fun notifications(after: Long): List<InboxEntry> =
        get("/api/v1/notifications?after=$after")

    /** Live events while the app is in the foreground. */
    fun events(): Flow<LiveEvent> =
        sse(Request.Builder().url(url("/api/v1/events")).build()) { type, data ->
            if (type == "hello") LiveEvent("hello") else json.decodeFromString<LiveEvent>(data)
        }

    private fun <T : Any> sse(request: Request, parse: (String?, String) -> T?): Flow<T> =
        callbackFlow {
            val source =
                EventSources.createFactory(streamingClient)
                    .newEventSource(
                        request,
                        object : EventSourceListener() {
                            override fun onEvent(
                                eventSource: EventSource,
                                id: String?,
                                type: String?,
                                data: String,
                            ) {
                                runCatching { parse(type, data) }.getOrNull()?.let { trySend(it) }
                                if (type == "done" || type == "error") channel.close()
                            }

                            override fun onClosed(eventSource: EventSource) {
                                channel.close()
                            }

                            override fun onFailure(
                                eventSource: EventSource,
                                t: Throwable?,
                                response: Response?,
                            ) {
                                val error =
                                    when {
                                        response != null && !response.isSuccessful ->
                                            ApiException.from(
                                                response.code,
                                                runCatching { response.peekBody(1024).string() }
                                                    .getOrNull()
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?: "Stream failed (${response.code}).",
                                            )
                                        else -> t ?: IOException("stream failed")
                                    }
                                channel.close(error)
                            }
                        },
                    )
            awaitClose { source.cancel() }
        }
}
