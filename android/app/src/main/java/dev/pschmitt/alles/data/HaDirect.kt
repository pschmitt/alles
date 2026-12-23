package dev.pschmitt.alles.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.EventListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink

/**
 * Tiles and controls call Home Assistant themselves: the default route, and what still works while
 * alles is down. The server's outbox is the fallback. Mirrors the server's service calls (and the
 * web's `haServiceFor`).
 */
object HaDirect {
    data class Call(val domain: String, val service: String, val data: JsonObject) {
        /**
         * Running it twice ends in the same state as running it once. Toggles, scripts, buttons and
         * services this app does not know are not: they must never be sent again on a guess.
         */
        val repeatable: Boolean
            get() =
                "$domain.$service" in repeatableServices && data.keys.none { it.contains("step") }
    }

    /** How sending a call ended. */
    enum class Outcome {
        DONE,
        /** It did not reach Home Assistant, or was refused: another way may take it. */
        NOT_RUN,
        /** It reached Home Assistant, but no answer tells whether it ran: it may have. */
        UNKNOWN,
    }

    /** The server has the same list (`home_assistant.rs`); a test compares them. */
    internal val repeatableServices =
        setOf(
            "scene.turn_on",
            "light.turn_on",
            "light.turn_off",
            "switch.turn_on",
            "switch.turn_off",
            "input_boolean.turn_on",
            "input_boolean.turn_off",
            "lock.lock",
            "lock.unlock",
            "vacuum.start",
            "vacuum.return_to_base",
            "cover.open_cover",
            "cover.close_cover",
            "cover.stop_cover",
            "cover.set_cover_position",
        )

    /** Marks a request once its first byte may have left the phone. */
    private class Sent {
        @Volatile var started = false
    }

    private val sentListener =
        object : EventListener() {
            override fun requestHeadersStart(call: okhttp3.Call) {
                call.request().tag(Sent::class.java)?.started = true
            }
        }

    private val client =
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .eventListener(sentListener)
            .build()

    /** The call for an outbox action; [shortcutAction] looks up a tile's action by its id. */
    fun callFor(
        kind: String,
        params: JsonObject,
        shortcutAction: (String) -> JsonObject?,
    ): Call? {
        fun str(key: String, from: JsonObject = params) = from[key]?.jsonPrimitive?.contentOrNull
        fun target(entityId: String?) = buildJsonObject { put("entity_id", entityId) }
        return when (kind) {
            Kinds.HOME_TOGGLE ->
                Call("homeassistant", "toggle", target(str("entityId") ?: return null))
            Kinds.RUN_SHORTCUT -> {
                val action = shortcutAction(str("shortcutId") ?: return null) ?: return null
                val entity = str("entity_id", action)
                when (str("kind", action)) {
                    "toggle" -> Call("homeassistant", "toggle", target(entity ?: return null))
                    "script" -> Call("script", "turn_on", target(entity ?: return null))
                    "scene" -> Call("scene", "turn_on", target(entity ?: return null))
                    "service" ->
                        Call(
                            str("domain", action) ?: return null,
                            str("service", action) ?: return null,
                            action["data"] as? JsonObject ?: JsonObject(emptyMap()),
                        )
                    else -> null
                }
            }
            Kinds.TILE_CONTROL,
            Kinds.ENTITY_CONTROL -> {
                val entity = str("entityId") ?: return null
                val value = params["value"]?.jsonPrimitive?.intOrNull
                control(entity, str("control") ?: return null, value)
            }
            else -> null
        }
    }

    private fun control(entityId: String, control: String, value: Int?): Call? {
        val domain = entityId.substringBefore('.')
        fun with(extra: Pair<String, JsonPrimitive>? = null) = buildJsonObject {
            put("entity_id", entityId)
            extra?.let { (key, v) -> put(key, v) }
        }
        return when (control) {
            "toggle" -> Call("homeassistant", "toggle", with())
            "run" ->
                when (domain) {
                    "scene" -> Call("scene", "turn_on", with())
                    "script" -> Call("script", "turn_on", with())
                    "automation" -> Call("automation", "trigger", with())
                    "button" -> Call("button", "press", with())
                    "input_button" -> Call("input_button", "press", with())
                    else -> null
                }
            "lock",
            "unlock" -> Call("lock", control, with())
            "play_pause" -> Call("media_player", "media_play_pause", with())
            "start" -> Call("vacuum", "start", with())
            "return" -> Call("vacuum", "return_to_base", with())
            "open" -> Call("cover", "open_cover", with())
            "close" -> Call("cover", "close_cover", with())
            "stop" -> Call("cover", "stop_cover", with())
            "position" ->
                Call(
                    "cover",
                    "set_cover_position",
                    with("position" to JsonPrimitive(value ?: return null)),
                )
            "brightness" ->
                Call(
                    "light",
                    "turn_on",
                    with("brightness_pct" to JsonPrimitive(value ?: return null)),
                )
            "temperature" ->
                Call(
                    "light",
                    "turn_on",
                    with("color_temp_kelvin" to JsonPrimitive(value ?: return null)),
                )
            "color" -> {
                val rgb = value ?: return null
                Call(
                    "light",
                    "turn_on",
                    buildJsonObject {
                        put("entity_id", entityId)
                        put(
                            "rgb_color",
                            buildJsonArray {
                                add(JsonPrimitive(rgb shr 16))
                                add(JsonPrimitive((rgb shr 8) and 255))
                                add(JsonPrimitive(rgb and 255))
                            },
                        )
                    },
                )
            }
            else -> null
        }
    }

    /** Sends [call] once. */
    suspend fun send(url: String, token: String, call: Call): Outcome =
        withContext(Dispatchers.IO) {
            val sent = Sent()
            val body = call.data.toString().toRequestBody("application/json".toMediaType())
            try {
                val request =
                    Request.Builder()
                        .url("${url.trimEnd('/')}/api/services/${call.domain}/${call.service}")
                        .header("Authorization", "Bearer $token")
                        .tag(Sent::class.java, sent)
                        .post(OneShot(body))
                        .build()
                client.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> Outcome.DONE
                        // Also what a script gets whose later step names a missing service.
                        response.code == 400 -> Outcome.UNKNOWN
                        // Refused by Home Assistant, or a proxy without a Home Assistant behind it.
                        response.code in 300..499 || response.code in 502..503 -> Outcome.NOT_RUN
                        else -> Outcome.UNKNOWN
                    }
                }
            } catch (_: IOException) {
                if (sent.started) Outcome.UNKNOWN else Outcome.NOT_RUN
            } catch (_: IllegalArgumentException) {
                Outcome.NOT_RUN
            }
        }

    /** A body OkHttp may not send a second time on its own when a connection breaks. */
    private class OneShot(private val body: RequestBody) : RequestBody() {
        override fun contentType() = body.contentType()

        override fun contentLength() = body.contentLength()

        override fun isOneShot() = true

        override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
    }
}
