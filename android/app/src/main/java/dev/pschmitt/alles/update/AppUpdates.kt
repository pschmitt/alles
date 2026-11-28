package dev.pschmitt.alles.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.PackageInfoCompat
import dev.pschmitt.alles.BuildConfig
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import rikka.shizuku.Shizuku

private const val REQUEST_SHIZUKU = 0x5112
private const val RELEASE_API = "https://api.github.com/repos/pschmitt/alles/releases/tags/latest"
private const val RELEASE_PREFIX = "https://github.com/pschmitt/alles/releases/download/latest/"
private const val MAX_APK_BYTES = 150L * 1024 * 1024
private val releaseClient = OkHttpClient()
private val releaseJson = Json { ignoreUnknownKeys = true }

@Serializable private data class Release(val assets: List<ApkAsset>)

@Serializable
private data class ApkAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long,
    val digest: String? = null,
)

@Composable
fun UpdateDialog(dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("Check for a signed Alles update on GitHub.") }
    var busy by remember { mutableStateOf(false) }

    fun install() {
        busy = true
        message = "Checking for an update…"
        scope.launch {
            try {
                val submitted = withContext(Dispatchers.IO) { installLatest(context) }
                message =
                    if (submitted) "Update submitted. Reopen Alles after installation."
                    else "Alles is already up to date."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                message =
                    if (error is UpdateError) error.message.orEmpty()
                    else "Could not check or install the update."
            } finally {
                busy = false
            }
        }
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { request, result ->
            if (request == REQUEST_SHIZUKU) {
                if (result == PackageManager.PERMISSION_GRANTED) install()
                else message = "Allow Alles in Shizuku to install updates."
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text("App updates") },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        !runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }
                            .getOrDefault(false) ->
                            message = "Start Shizuku or Sui, then try again."
                        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ->
                            install()
                        Shizuku.shouldShowRequestPermissionRationale() ->
                            message = "Allow Alles in Shizuku to install updates."
                        else -> Shizuku.requestPermission(REQUEST_SHIZUKU)
                    }
                },
            ) {
                Text("Check and install")
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Close") } },
    )
}

internal class UpdateError(message: String) : IOException(message)

/** Whether Shizuku (or Sui) runs and has allowed Alles, so updates install without prompts. */
fun shizukuReady(): Boolean =
    runCatching {
            Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }
        .getOrDefault(false)

/** Download, verify and install the latest release. False when already up to date. */
@Suppress("DEPRECATION")
internal fun installLatest(context: Context): Boolean {
    val release =
        releaseClient
            .newCall(
                Request.Builder()
                    .url(RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .build()
            )
            .execute()
            .use { response ->
                if (!response.isSuccessful)
                    throw UpdateError("GitHub returned ${response.code}. Try again later.")
                releaseJson.decodeFromString<Release>(response.body.string())
            }
    val channel = if (BuildConfig.DEBUG) "debug" else "release"
    val asset =
        Build.SUPPORTED_ABIS.firstNotNullOfOrNull { abi ->
            release.assets.singleOrNull { it.name == "alles-latest-app-$abi-$channel.apk" }
        } ?: throw UpdateError("No published APK matches this device.")
    if (asset.url != RELEASE_PREFIX + asset.name || asset.size !in 1..MAX_APK_BYTES) {
        throw UpdateError("The published APK metadata is invalid.")
    }
    val file = File.createTempFile("alles-update-", ".apk", context.cacheDir)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        releaseClient.newCall(Request.Builder().url(asset.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw UpdateError("The APK download failed.")
            if (!response.request.url.isHttps) throw UpdateError("The APK download requires HTTPS.")
            response.body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > asset.size)
                            throw UpdateError("The APK size did not match the release.")
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    if (total != asset.size) throw UpdateError("The APK download was incomplete.")
                }
            }
        }
        asset.digest?.let { expected ->
            val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (expected != "sha256:$actual") throw UpdateError("The APK checksum did not match.")
        }

        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate =
            pm.getPackageArchiveInfo(file.path, flags)
                ?: throw UpdateError("The downloaded file is not an APK.")
        if (candidate.packageName != context.packageName)
            throw UpdateError("The APK belongs to a different app.")
        val installedSigners = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        val candidateSigners = candidate.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        if (installedSigners.isEmpty() || candidateSigners != installedSigners) {
            throw UpdateError("The APK signer does not match the installed app.")
        }
        if (
            PackageInfoCompat.getLongVersionCode(candidate) <=
                PackageInfoCompat.getLongVersionCode(installed)
        )
            return false

        val result =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT,
            )
        ShizukuInstaller(context).install(file, result.intentSender)
        return true
    } finally {
        file.delete()
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result =
            intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message =
            if (result == PackageInstaller.STATUS_SUCCESS) "Alles updated."
            else "Android could not install the Alles update (status $result)."
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
