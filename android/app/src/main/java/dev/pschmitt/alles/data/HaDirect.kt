package dev.pschmitt.alles.data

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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Tiles and controls call Home Assistant themselves: the default route, and what still works while
 * alles is down. The server's outbox is the fallback. Mirrors the server's service calls (and the
 * web's `haServiceFor`).
 */
object HaDirect {
    data class Call(val domain: String, val service: String, val data: JsonObject)

    private val client =
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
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

    /**
     * Sends [call]; false when Home Assistant can't be reached or refuses (the outbox takes it).
     */
    suspend fun send(url: String, token: String, call: Call): Boolean =
        withContext(Dispatchers.IO) {
            val request =
                Request.Builder()
                    .url("${url.trimEnd('/')}/api/services/${call.domain}/${call.service}")
                    .header("Authorization", "Bearer $token")
                    .post(call.data.toString().toRequestBody("application/json".toMediaType()))
                    .build()
            runCatching { client.newCall(request).execute().use { it.isSuccessful } }
                .getOrDefault(false)
        }
}
