package dev.pschmitt.alles.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.BuildConfig
import dev.pschmitt.alles.CrashReporting
import dev.pschmitt.alles.CrashTrace
import dev.pschmitt.alles.CrashTraceDialog
import dev.pschmitt.alles.data.SessionStore
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.Me
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.sync.LocationSharing
import dev.pschmitt.alles.sync.SyncWorker
import dev.pschmitt.alles.ui.PrivatePinDialog
import dev.pschmitt.alles.ui.PrivateTabs
import dev.pschmitt.alles.ui.components.AvatarEditor
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.SwitchRow
import dev.pschmitt.alles.ui.components.TabsCard
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import dev.pschmitt.alles.ui.theme.Appearance
import dev.pschmitt.alles.update.UpdateDialog
import kotlinx.coroutines.launch

/**
 * Everything that used to hang off the profile menu: notification delivery, location sharing, app
 * updates, admin, version and sign-out.
 */
@Composable
fun SettingsScreen(
    user: Me?,
    session: SessionStore,
    onAdmin: (() -> Unit)?,
    api: AllesApi,
    onAvatarChanged: () -> Unit,
    onMessage: (String) -> Unit,
    onAllowNotifications: () -> Unit,
    impersonating: Boolean = false,
    onLocationSharingChanged: () -> Unit,
    onDeviceSharingChanged: () -> Unit = {},
    onTabsChanged: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    onAccentChanged: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val accentScope = rememberCoroutineScope()
    var crashReporting by remember { mutableStateOf(CrashReporting.enabled(context)) }
    var canNotify by remember { mutableStateOf(canPostNotifications(context)) }
    var showUpdates by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        canNotify = canPostNotifications(context)
        onPauseOrDispose {}
    }
    if (showUpdates) UpdateDialog { showUpdates = false }
    val lastCrash = remember { CrashTrace.latest(context) }
    var showCrashTrace by remember { mutableStateOf(false) }
    if (showCrashTrace && lastCrash != null) {
        CrashTraceDialog(lastCrash) { showCrashTrace = false }
    }
    var profile by remember { mutableStateOf<Profile?>(null) }
    LaunchedEffect(user?.username) {
        user?.let { profile = runCatching { api.profile(it.username) }.getOrNull() }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            Modifier.fillMaxSize()
                .background(Alles.Ink)
                .statusBarsPadding()
                .navigationBarsPadding(),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .pressable(onClick = onBack, label = "Back"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Alles.Text)
                }
            }
            Text(
                "Settings",
                style = MaterialTheme.typography.displayMedium,
                color = Alles.Text,
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
            )
        }

        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(Alles.Surface)
                        .padding(18.dp),
            ) {
                Column {
                    Text(
                        user?.displayName.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        color = Alles.Text,
                    )
                    if (user != null) {
                        Text(
                            "@${user.username}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Alles.Muted,
                        )
                    }
                }
                if (user != null) {
                    AvatarEditor(user.username, user.displayName, api, onAvatarChanged, onMessage)
                }
            }
        }

        item { Label("Appearance") }
        item {
            Card {
                AccentSettings(profile?.settings?.accent, enabled = user != null) { name ->
                    val username = user?.username ?: return@AccentSettings
                    Alles.pendingAccent = name
                    accentScope.launch {
                        try {
                            val current = api.profile(username)
                            profile =
                                api.saveProfile(
                                    username,
                                    ProfileUpdate(
                                        current.version,
                                        settings = current.settings.copy(accent = name),
                                    ),
                                )
                            onAccentChanged()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Alles.pendingAccent = null
                            onMessage(e.message ?: "Couldn't save the accent color")
                        }
                    }
                }
            }
        }

        if (!impersonating) {
            item { Label("Notifications") }
            item {
                Card {
                    if (!canNotify) {
                        SettingRow(
                            icon = Icons.Rounded.NotificationsOff,
                            tint = Alles.Coral,
                            title = "Notifications are off",
                            subtitle = "Tap to allow Alles to show notifications.",
                            onClick = onAllowNotifications,
                        )
                    } else {
                        // Delivered through Google Play services: nothing of Alles runs or
                        // shows a status notification in the background.
                        SettingRow(
                            icon = Icons.Rounded.Notifications,
                            tint = Alles.Lime,
                            title = "Notifications are on",
                            subtitle =
                                "Delivered through Google Play services, with nothing running in the background.",
                            onClick = onAllowNotifications,
                        )
                    }
                }
            }

            item { Label("Location") }
            item { Card { LocationSharingSettings(session, onLocationSharingChanged) } }
            item { Card { DeviceSharingSettings(session, onDeviceSharingChanged) } }
        }

        profile?.let { current ->
            // Labelled above the card, like the other groups.
            item { Label("Tabs") }
            item {
                TabsCard(
                    current,
                    api,
                    onProfile = {
                        profile = it
                        onTabsChanged()
                    },
                    onMessage = onMessage,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
        }

        if (!impersonating && user?.admin == true) {
            item { Label("Privacy") }
            item { PrivateTabSettings(showStash = user.connectors.stash, onMessage = onMessage) }
        }

        item { Label("App") }
        item {
            Card {
                if (!impersonating && !BuildConfig.DEBUG) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Crash reporting",
                                style = MaterialTheme.typography.titleMedium,
                                color = Alles.Text,
                            )
                            Text(
                                "Send crash reports from this device to Sentry.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Alles.Muted,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = crashReporting,
                            onCheckedChange = { enabled ->
                                crashReporting = enabled
                                val app = AllesApplication.from(context)
                                CrashReporting.setEnabled(
                                    app,
                                    enabled,
                                    session.serverUrl,
                                    app.scope,
                                )
                            },
                        )
                    }
                    Divider()
                }
                if (lastCrash != null && !impersonating) {
                    SettingRow(
                        icon = Icons.Rounded.Info,
                        tint = Alles.Coral,
                        title = "Last crash report",
                        subtitle = "View and copy the stack trace on this device.",
                        onClick = { showCrashTrace = true },
                    )
                    Divider()
                }
                SettingRow(
                    icon = Icons.Rounded.SystemUpdate,
                    tint = Alles.Sky,
                    title = "Check for updates",
                    subtitle = "Installs signed releases from GitHub through Shizuku.",
                    onClick = { showUpdates = true },
                )
                if (onAdmin != null) {
                    Divider()
                    SettingRow(
                        icon = Icons.Rounded.AdminPanelSettings,
                        tint = Alles.Sun,
                        title = "Admin",
                        subtitle =
                            "Send notifications, request locations and manage people's apps.",
                        onClick = onAdmin,
                    )
                }
                Divider()
                SettingRow(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    tint = Alles.Coral,
                    title = if (impersonating) "Stop impersonating" else "Sign out",
                    subtitle =
                        if (impersonating) "Return to your account."
                        else "Removes this device's session and cached data.",
                    onClick = onSignOut,
                )
            }
        }

        item {
            Column(Modifier.padding(top = 16.dp)) {
                Text("alles ${BuildConfig.VERSION_NAME}", color = Alles.Muted)
                // The bare constant: release CI checks the APK carries it.
                Text(BuildConfig.GIT_REVISION, color = Alles.Faint, fontSize = 11.sp)
            }
        }
    }
}

private sealed interface PrivacyAction {
    data object EditPin : PrivacyAction

    data object RemovePin : PrivacyAction

    data class SetLock(val section: PrivateTabs.Section, val enabled: Boolean) : PrivacyAction
}

@Composable
private fun PrivateTabSettings(showStash: Boolean, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val locks = AllesApplication.from(context).privateTabs
    val required by locks.required.collectAsStateWithLifecycle()
    val hasPin by locks.hasPin.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<PrivacyAction?>(null) }
    Card {
        for (section in PrivateTabs.Section.entries) {
            if (section == PrivateTabs.Section.Stash && !showStash) continue
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Lock ${section.label}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = Alles.Text,
                )
                Switch(
                    checked = section in required,
                    enabled = !busy,
                    onCheckedChange = { enabled ->
                        if (hasPin) {
                            action = PrivacyAction.SetLock(section, enabled)
                        } else {
                            busy = true
                            scope.launch {
                                try {
                                    locks.setRequired(context, section, enabled)?.let(onMessage)
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(
                "Use biometrics or your Alles PIN to unlock protected tabs.",
                style = MaterialTheme.typography.bodyMedium,
                color = Alles.Muted,
            )
            TextButton(onClick = { action = PrivacyAction.EditPin }, enabled = !busy) {
                Text(if (hasPin) "Change Alles PIN" else "Set Alles PIN")
            }
            if (hasPin) {
                TextButton(onClick = { action = PrivacyAction.RemovePin }, enabled = !busy) {
                    Text("Remove Alles PIN")
                }
            }
        }
    }
    val dismiss = { action = null }
    when (val currentAction = action) {
        PrivacyAction.EditPin ->
            PrivatePinDialog(
                title = if (hasPin) "Change Alles PIN" else "Set Alles PIN",
                currentRequired = hasPin,
                newRequired = true,
                action = "Save",
                onDismiss = dismiss,
                submit = { current, new -> locks.setPin(context, current, new) },
            )
        PrivacyAction.RemovePin ->
            PrivatePinDialog(
                title = "Remove Alles PIN",
                currentRequired = true,
                newRequired = false,
                action = "Remove",
                onDismiss = dismiss,
                submit = { current, _ -> locks.setPin(context, current, "") },
            )
        is PrivacyAction.SetLock ->
            PrivatePinDialog(
                title =
                    if (currentAction.enabled) "Lock ${currentAction.section.label}"
                    else "Turn off ${currentAction.section.label} lock",
                currentRequired = true,
                newRequired = false,
                action = "Confirm",
                onDismiss = dismiss,
                submit = { current, _ ->
                    locks.setRequired(
                        context,
                        currentAction.section,
                        currentAction.enabled,
                        current,
                    )
                },
            )
        null -> Unit
    }
}

/** "Ask a phone": battery, network, sound and the like, answered without asking each time. */
@Composable
private fun DeviceSharingSettings(session: SessionStore, onChanged: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(session.automaticDeviceSharing) }
    fun toggle(on: Boolean) {
        session.automaticDeviceSharing = on
        enabled = on
        if (on) SyncWorker.kick(context)
        onChanged()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .pressable(onClick = { toggle(!enabled) }, label = "Answer status requests")
                .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        RowIcon(Icons.Rounded.PhoneAndroid, Alles.Sky)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Answer status requests",
                style = MaterialTheme.typography.titleMedium,
                color = Alles.Text,
            )
            Text(
                "Tells the Alles administrator your battery, network, sound and similar settings when they ask.",
                style = MaterialTheme.typography.bodyMedium,
                color = Alles.Muted,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = enabled,
            onCheckedChange = ::toggle,
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = Alles.Ink,
                    checkedTrackColor = Alles.Lime,
                    uncheckedThumbColor = Alles.Muted,
                    uncheckedTrackColor = Alles.SurfaceHigh,
                    uncheckedBorderColor = Alles.Outline,
                ),
        )
    }
}

@Composable
private fun LocationSharingSettings(session: SessionStore, onChanged: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(session.automaticLocationSharing) }
    var background by remember { mutableStateOf(LocationSharing.hasBackgroundPermission(context)) }
    var precise by remember { mutableStateOf(LocationSharing.hasPreciseLocation(context)) }
    var permissionDenied by remember { mutableStateOf(false) }

    fun enable() {
        session.automaticLocationSharing = true
        enabled = true
        permissionDenied = false
        SyncWorker.kick(context)
        onChanged()
    }

    // Precise and approximate together: Android lets the person pick, and
    // approximate alone still works (about 2 km).
    val locationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            precise = LocationSharing.hasPreciseLocation(context)
            if (LocationSharing.hasLocationPermission(context)) enable()
            else permissionDenied = true
        }
    val locationPermissions =
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    val backgroundPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            background = it
            if (it) SyncWorker.kick(context)
        }
    LifecycleResumeEffect(Unit) {
        background = LocationSharing.hasBackgroundPermission(context)
        precise = LocationSharing.hasPreciseLocation(context)
        if (enabled) SyncWorker.kick(context)
        onPauseOrDispose {}
    }

    fun toggle(on: Boolean) {
        when {
            !on -> {
                session.automaticLocationSharing = false
                enabled = false
                onChanged()
            }
            LocationSharing.hasPreciseLocation(context) -> enable()
            else -> locationPermission.launch(locationPermissions)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .pressable(onClick = { toggle(!enabled) }, label = "Share location")
                .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        RowIcon(Icons.Rounded.LocationOn, Alles.Coral)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Answer location requests",
                style = MaterialTheme.typography.titleMedium,
                color = Alles.Text,
            )
            Text(
                "Sends your precise location to the Alles administrator when they ask.",
                style = MaterialTheme.typography.bodyMedium,
                color = Alles.Muted,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = enabled,
            onCheckedChange = ::toggle,
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = Alles.Ink,
                    checkedTrackColor = Alles.Lime,
                    uncheckedThumbColor = Alles.Muted,
                    uncheckedTrackColor = Alles.SurfaceHigh,
                    uncheckedBorderColor = Alles.Outline,
                ),
        )
    }
    if (permissionDenied) {
        Note("Allow location for Alles in Android settings to turn this on.")
    }
    AnimatedVisibility(enabled && !precise) {
        Column {
            Divider()
            SettingRow(
                icon = Icons.Rounded.LocationOn,
                tint = Alles.Sun,
                title = "Use precise location",
                subtitle = "Approximate location is only good to about 2 km.",
                onClick = { locationPermission.launch(locationPermissions) },
            )
        }
    }
    AnimatedVisibility(enabled && !background) {
        Column {
            Divider()
            SettingRow(
                icon = Icons.Rounded.LocationOn,
                tint = Alles.Sun,
                title = "Allow background access",
                subtitle = "Lets Alles answer while the app is closed.",
                onClick = {
                    if (Build.VERSION.SDK_INT == 29) {
                        backgroundPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                        )
                    }
                },
            )
        }
    }
}

private fun canPostNotifications(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

@Composable
private fun Label(text: String) {
    SectionLabel(text, modifier = Modifier.padding(start = 4.dp, top = 14.dp))
}

/** The accent swatches (synced) and, on Android 12+, this phone's Material You colors. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentSettings(current: String?, enabled: Boolean, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val chosen = Alles.pendingAccent ?: current ?: "lime"
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Column {
            Text("Accent color", style = MaterialTheme.typography.titleMedium, color = Alles.Text)
            Text(
                "Here and on the web.",
                style = MaterialTheme.typography.bodySmall,
                color = Alles.Muted,
            )
        }
        // All seven in one row, sharing the width, as on the web.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.widthIn(max = 340.dp).alpha(if (Alles.deviceColors) .45f else 1f),
        ) {
            Alles.accents.forEach { (name, color) ->
                Box(
                    Modifier.weight(1f)
                        .aspectRatio(1f)
                        .then(
                            if (name == chosen)
                                Modifier.border(2.dp, color, CircleShape).padding(5.dp)
                            else Modifier
                        )
                        .clip(CircleShape)
                        .background(color)
                        .pressable(
                            onClick = { onPick(name) },
                            label = name.replaceFirstChar { it.uppercase() },
                            enabled = enabled,
                        )
                )
            }
        }
        if (Appearance.supportsDeviceColors) {
            SwitchRow(
                "Use device colors",
                "Follow this phone's Material You colors instead.",
                Alles.deviceColors,
                true,
            ) {
                Appearance.setDeviceColors(context, it)
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Alles.Surface)) {
        content()
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(color = Alles.Outline, modifier = Modifier.padding(start = 66.dp))
}

@Composable
private fun RowIcon(icon: ImageVector, tint: Color) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.16f)),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .pressable(onClick = onClick, label = title)
                .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        RowIcon(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Alles.Text)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Alles.Muted)
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = Alles.Coral,
        modifier = Modifier.padding(start = 66.dp, end = 18.dp, bottom = 14.dp),
    )
}
