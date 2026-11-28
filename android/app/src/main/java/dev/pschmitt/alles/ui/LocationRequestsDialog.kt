package dev.pschmitt.alles.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal as CompatCancellationSignal
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.LocationRequest
import dev.pschmitt.alles.net.LocationResponse
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun LocationRequestsDialog(api: AllesApi, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var requests by remember { mutableStateOf<List<LocationRequest>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var permissionTarget by remember { mutableStateOf<String?>(null) }

    fun respond(id: String, share: Boolean) {
        busy = true
        scope.launch {
            try {
                val response =
                    if (share) {
                        val location = withTimeoutOrNull(20_000) { currentLocation(context) }
                        if (location == null) {
                            message = "Could not get your location. Turn on location and try again."
                            return@launch
                        }
                        LocationResponse(
                            "share",
                            location.latitude,
                            location.longitude,
                            location.accuracy,
                        )
                    } else {
                        LocationResponse("decline")
                    }
                api.answerLocation(id, response)
                requests = requests.orEmpty().filterNot { it.id == id }
                message = if (share) "Location shared." else "Request declined."
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                message = "The request could not be answered. Check your connection or reopen it."
            } finally {
                busy = false
            }
        }
    }

    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val id = permissionTarget
            permissionTarget = null
            if (granted && id != null) respond(id, true)
            else message = "Location permission is required to share."
        }

    LaunchedEffect(api) {
        try {
            requests = api.locationRequests()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            message = "Could not load location requests."
        }
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Location requests") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                message?.let { Text(it) }
                when {
                    requests == null && message == null -> Text("Loading requests…")
                    requests?.isEmpty() == true -> Text("No pending requests.")
                    else ->
                        requests.orEmpty().forEach { request ->
                            Text("${request.requester} requested your current location.")
                            Row {
                                TextButton(
                                    enabled = !busy && permissionTarget == null,
                                    onClick = {
                                        if (
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                            ) == PackageManager.PERMISSION_GRANTED
                                        ) {
                                            respond(request.id, true)
                                        } else {
                                            permissionTarget = request.id
                                            permission.launch(
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        }
                                    },
                                ) {
                                    Text("Share location")
                                }
                                TextButton(
                                    enabled = !busy && permissionTarget == null,
                                    onClick = { respond(request.id, false) },
                                ) {
                                    Text("Decline")
                                }
                            }
                        }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
    )
}

@SuppressLint("MissingPermission")
private suspend fun currentLocation(context: Context): Location? =
    suspendCancellableCoroutine { continuation ->
        val manager = context.getSystemService(LocationManager::class.java)
        val provider =
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull {
                it in manager.allProviders && manager.isProviderEnabled(it)
            }
        if (provider == null) {
            continuation.resume(null)
        } else {
            val cancellation = CompatCancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            LocationManagerCompat.getCurrentLocation(
                manager,
                provider,
                cancellation,
                ContextCompat.getMainExecutor(context),
            ) {
                continuation.resume(it)
            }
        }
    }
