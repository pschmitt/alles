package dev.pschmitt.alles.data

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Live states straight from Home Assistant (as on the web): while the app is in front, the entities
 * on Home come from its websocket (`subscribe_entities`) and win over the snapshot's, so tiles are
 * right at once and stay right while alles is down.
 */
class HaLive(private val session: SessionStore, private val scope: CoroutineScope) {
    data class Entity(val state: String?, val brightness: Int? = null)

    private val _states = MutableStateFlow<Map<String, Entity>>(emptyMap())
    val states: StateFlow<Map<String, Entity>> = _states.asStateFlow()

    private val client =
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
    private var socket: WebSocket? = null
    private var key = ""
    private var wanted: List<String> = emptyList()
    private var running = false
    private var retry: Job? = null

    /** Follow these entities (the ones on Home); reconnects only when the set changes. */
    @Synchronized
    fun watch(entities: Set<String>) {
        wanted = entities.sorted()
        if (running) connect()
    }

    /** Credentials changed: connect again with the new ones. */
    @Synchronized
    fun reconnect() {
        key = ""
        if (running) connect()
    }

    @Synchronized
    fun start() {
        running = true
        connect()
    }

    @Synchronized
    fun stop() {
        running = false
        retry?.cancel()
        socket?.close(1000, null)
        socket = null
        key = ""
    }

    @Synchronized
    private fun connect() {
        val (url, token) = session.haDirect ?: return
        val ids = wanted
        val next = "$url|${ids.joinToString(",")}"
        if (socket != null && key == next) return
        socket?.close(1000, null)
        socket = null
        key = next
        if (ids.isEmpty()) return
        val wsUrl = url.trimEnd('/').replaceFirst(Regex("^http"), "ws") + "/api/websocket"
        socket =
            client.newWebSocket(
                Request.Builder().url(wsUrl).build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val message =
                            runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
                                ?: return
                        when (message["type"]?.jsonPrimitive?.contentOrNull) {
                            "auth_required" ->
                                webSocket.send(
                                    buildJsonObject {
                                            put("type", "auth")
                                            put("access_token", token)
                                        }
                                        .toString()
                                )
                            "auth_ok" ->
                                webSocket.send(
                                    buildJsonObject {
                                            put("id", 1)
                                            put("type", "subscribe_entities")
                                            putJsonArray("entity_ids") {
                                                ids.forEach { add(JsonPrimitive(it)) }
                                            }
                                        }
                                        .toString()
                                )
                            "auth_invalid" -> webSocket.close(1000, null)
                            "event" -> (message["event"] as? JsonObject)?.let(::apply)
                        }
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        t: Throwable,
                        response: Response?,
                    ) = lost(webSocket)

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
                        lost(webSocket)
                },
            )
    }

    @Synchronized
    private fun lost(webSocket: WebSocket) {
        if (socket !== webSocket) return
        socket = null
        key = ""
        if (!running) return
        retry?.cancel()
        retry = scope.launch {
            delay(5_000)
            connect()
        }
    }

    /** A `subscribe_entities` event: `a` adds, `c` changes (`+` set), `r` removes. */
    private fun apply(event: JsonObject) {
        _states.update { current ->
            val next = current.toMutableMap()
            (event["a"] as? JsonObject)?.forEach { (id, value) ->
                val entity = value as? JsonObject ?: return@forEach
                next[id] = Entity(entity.str("s"), entity.brightness())
            }
            (event["c"] as? JsonObject)?.forEach { (id, value) ->
                val added = (value as? JsonObject)?.get("+") as? JsonObject ?: return@forEach
                val old = next[id] ?: Entity(null)
                next[id] =
                    old.copy(
                        state = added.str("s") ?: old.state,
                        brightness = added.brightness() ?: old.brightness,
                    )
            }
            (event["r"] as? JsonArray)?.forEach { id ->
                id.jsonPrimitive.contentOrNull?.let { next.remove(it) }
            }
            next
        }
    }

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.brightness(): Int? =
        ((this["a"] as? JsonObject)?.get("brightness") as? JsonPrimitive)?.intOrNull
}
