package dev.pschmitt.alles

import android.content.Context
import androidx.core.content.edit
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal object CrashReporting {
    @Serializable private data class ClientDiagnostics(val androidDsn: String? = null)

    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).callTimeout(10, TimeUnit.SECONDS).build()
    }

    private fun settings(context: Context) =
        context.getSharedPreferences("alles-crash-reporting", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = settings(context).getBoolean("enabled", true)

    fun setEnabled(context: Context, enabled: Boolean, server: String, scope: CoroutineScope) {
        settings(context).edit { putBoolean("enabled", enabled) }
        if (enabled) start(context, server, scope) else Sentry.close()
    }

    fun start(context: Context, server: String, scope: CoroutineScope) {
        if (BuildConfig.DEBUG || !enabled(context)) return
        val url = server.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return
        val prefs = settings(context)
        val storageKey = url.toString()
        val applied = prefs.getString(storageKey, null)
        applied?.let { configure(context, it) }
        scope.launch(Dispatchers.Main) {
            val response =
                withContext(Dispatchers.IO) {
                    runCatching {
                            val request =
                                Request.Builder()
                                    .url(url.newBuilder().addPathSegment("diagnostics").build())
                                    .build()
                            client.newCall(request).execute().use { response ->
                                if (!response.isSuccessful) return@use null
                                json.decodeFromString<ClientDiagnostics>(response.body.string())
                            }
                        }
                        .getOrNull()
                } ?: return@launch
            if (!enabled(context)) return@launch
            val next = response.androidDsn
            if (next != applied) {
                if (next == null) Sentry.close() else configure(context, next)
                prefs.edit { putString(storageKey, next) }
            }
        }
    }

    private fun configure(context: Context, dsn: String) {
        if (dsn.toHttpUrlOrNull()?.isHttps != true) return
        SentryAndroid.init(context) { options ->
            options.dsn = dsn
            options.isSendDefaultPii = false
            options.shutdownTimeoutMillis = 0
            options.isEnableAutoSessionTracking = false
            options.isEnableAppLifecycleBreadcrumbs = false
            options.isEnableActivityLifecycleBreadcrumbs = false
            options.isEnableUserInteractionBreadcrumbs = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.beforeSend =
                io.sentry.SentryOptions.BeforeSendCallback { event, _ ->
                    event.user = null
                    event.request = null
                    event.breadcrumbs = null
                    event
                }
        }
    }
}
