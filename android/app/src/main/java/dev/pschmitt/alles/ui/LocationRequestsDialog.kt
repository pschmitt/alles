package dev.pschmitt.alles.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.pschmitt.alles.data.SessionStore
import dev.pschmitt.alles.sync.LocationSharing
import dev.pschmitt.alles.sync.SyncWorker

@Composable
fun LocationRequestsDialog(session: SessionStore, dismiss: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(session.automaticLocationSharing) }
    var background by remember { mutableStateOf(LocationSharing.hasBackgroundPermission(context)) }
    var permissionDenied by remember { mutableStateOf(false) }

    fun enable() {
        session.automaticLocationSharing = true
        enabled = true
        permissionDenied = false
        SyncWorker.kick(context)
    }

    val locationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) enable() else permissionDenied = true
        }
    val backgroundPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            background = it
            if (it) SyncWorker.kick(context)
        }
    LifecycleResumeEffect(Unit) {
        background = LocationSharing.hasBackgroundPermission(context)
        if (enabled) SyncWorker.kick(context)
        onPauseOrDispose {}
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Location sharing") },
        text = {
            Column {
                Text(
                    "When enabled, Alles sends your approximate location to the Alles administrator on request. Each request is answered automatically."
                )
                if (permissionDenied)
                    Text("Allow approximate location in Android settings to enable sharing.")
                if (enabled && !background) {
                    Text(
                        "To answer while the app is closed, allow location access all the time in Android settings."
                    )
                    TextButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT == 29) {
                                backgroundPermission.launch(
                                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                                )
                            } else {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    )
                                )
                            }
                        }
                    ) {
                        Text("Allow background access")
                    }
                }
            }
        },
        confirmButton = {
            if (enabled) {
                TextButton(
                    onClick = {
                        session.automaticLocationSharing = false
                        enabled = false
                    }
                ) {
                    Text("Turn off")
                }
            } else {
                TextButton(
                    onClick = {
                        if (LocationSharing.hasLocationPermission(context)) enable()
                        else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                ) {
                    Text("Enable automatic sharing")
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Close") } },
    )
}
