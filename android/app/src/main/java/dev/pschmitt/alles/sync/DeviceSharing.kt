package dev.pschmitt.alles.sync

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.Formatter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dev.pschmitt.alles.BuildConfig
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.DeviceAnswer
import dev.pschmitt.alles.net.DeviceFact
import dev.pschmitt.alles.net.DeviceLocation
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * "Ask a phone": answers an admin's status requests (battery, network, sound, ...) with a short
 * list of facts, when the person turned on Answer status requests. Nothing here needs a permission
 * the app doesn't already have; what Android hides (the Wi-Fi name without location access) says
 * so.
 */
object DeviceSharing {
    private val lock = Mutex()

    /**
     * Answers this phone's pending requests that the person allowed: a location with "Answer
     * location requests", the rest with "Answer status requests" (Everything adds the location when
     * that is allowed too). Others stay pending; the server already told the person. False asks the
     * worker to try again later.
     */
    suspend fun answerPending(context: Context, repository: Repository): Boolean = lock.withLock {
        val session = repository.session
        val token = session.token.value ?: return@withLock true
        if (!session.automaticDeviceSharing && !session.automaticLocationSharing) {
            return@withLock true
        }
        var complete = true
        try {
            val pending = repository.api.deviceRequests()
            if (pending.isEmpty()) return@withLock true
            // One fix for every request in this round.
            var located = false
            var fix: DeviceLocation? = null
            var fixAge: DeviceFact? = null
            suspend fun location(): DeviceLocation? {
                if (!located) {
                    located = true
                    val found = LocationSharing.locate(context)
                    fix = found?.let {
                        DeviceLocation(it.latitude, it.longitude, it.accuracy.toDouble())
                    }
                    // An old fix (the phone dozes): say how old.
                    fixAge =
                        found
                            ?.let(LocationSharing::ageMs)
                            ?.takeIf { it > 2 * 60_000 }
                            ?.let {
                                DeviceFact("Fix taken", "${duration(it)} ago", "mdi:clock-outline")
                            }
                    // Allowed and permitted, but no fix: try again later.
                    if (fix == null && LocationSharing.hasLocationPermission(context))
                        complete = false
                }
                return fix
            }
            for (request in pending) {
                if (session.token.value != token) break
                val answer =
                    when (request.property) {
                        "location" -> {
                            if (!session.automaticLocationSharing) continue
                            val where = location() ?: continue
                            DeviceAnswer("share", deviceName(context), listOfNotNull(fixAge), where)
                        }
                        else -> {
                            if (!session.automaticDeviceSharing) continue
                            val facts =
                                runCatching {
                                        if (request.property == "debug") debug(context, repository)
                                        else facts(context, request.property)
                                    }
                                    .getOrElse {
                                        listOf(DeviceFact("Error", it.javaClass.simpleName))
                                    }
                                    .ifEmpty { listOf(DeviceFact("Answer", "Nothing to report")) }
                            val withLocation =
                                request.property == "everything" && session.automaticLocationSharing
                            val where = if (withLocation) location() else null
                            DeviceAnswer(
                                "share",
                                deviceName(context),
                                facts + listOfNotNull(fixAge.takeIf { where != null }),
                                where,
                            )
                        }
                    }
                try {
                    repository.api.answerDevice(request.id, answer)
                } catch (error: ApiException) {
                    if (error.code != 404) throw error
                }
            }
            complete
        } catch (error: ApiException) {
            error.permanent
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            true
        }
    }

    /** The facts for one property; an unknown one (a newer server) says so. */
    suspend fun facts(context: Context, property: String): List<DeviceFact> =
        when (property) {
            "battery" -> battery(context)
            "network" -> network(context)
            "sound" -> sound(context)
            "screen" -> screen(context)
            "storage" -> storage(context)
            "phone" -> phone(context)
            "everything" ->
                battery(context) +
                    network(context) +
                    sound(context) +
                    screen(context) +
                    storage(context) +
                    phone(context)
            else -> listOf(DeviceFact("Not supported", "Update Alles on this phone"))
        }

    /**
     * What helps when something is off on this phone: the app's build, what Android lets it do
     * (permissions, battery and background limits), its own settings, sync and push state, and the
     * last crash with its first app frames.
     */
    private suspend fun debug(context: Context, repository: Repository): List<DeviceFact> {
        val facts = mutableListOf<DeviceFact>()
        val session = repository.session
        facts +=
            DeviceFact(
                "Alles",
                "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})",
                "mdi:update",
            )
        facts += DeviceFact("Revision", BuildConfig.GIT_REVISION.take(12), "mdi:source-commit")
        facts +=
            DeviceFact(
                "Android",
                "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
                "mdi:android",
            )
        fun granted(permission: String) =
            androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        fun permission(label: String, permission: String, icon: String) {
            facts += DeviceFact(label, if (granted(permission)) "Granted" else "Not granted", icon)
        }
        facts +=
            DeviceFact(
                "Notifications",
                if (
                    androidx.core.app.NotificationManagerCompat.from(context)
                        .areNotificationsEnabled()
                )
                    "On"
                else "Off",
                "mdi:bell",
            )
        permission(
            "Precise location",
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            "mdi:crosshairs-gps",
        )
        permission(
            "Approximate location",
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            "mdi:map-marker-radius",
        )
        permission(
            "Background location",
            android.Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            "mdi:map-marker-path",
        )
        val power = context.getSystemService(PowerManager::class.java)
        facts +=
            DeviceFact(
                "Battery optimization",
                if (power.isIgnoringBatteryOptimizations(context.packageName)) "Unrestricted"
                else "Optimized",
                "mdi:battery-heart-variant",
            )
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        facts +=
            DeviceFact(
                "Background data",
                when (connectivity.restrictBackgroundStatus) {
                    ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> "Restricted"
                    ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED ->
                        "Allowed (saver on)"
                    else -> "Allowed"
                },
                "mdi:swap-vertical",
            )
        runCatching {
                val usage =
                    context.getSystemService(android.app.usage.UsageStatsManager::class.java)
                when (usage.appStandbyBucket) {
                    android.app.usage.UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "Active"
                    android.app.usage.UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "Working set"
                    android.app.usage.UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "Frequent"
                    android.app.usage.UsageStatsManager.STANDBY_BUCKET_RARE -> "Rare"
                    android.app.usage.UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "Restricted"
                    else -> "Unknown"
                }
            }
            .getOrNull()
            ?.let { facts += DeviceFact("Standby bucket", it, "mdi:sleep") }
        facts +=
            DeviceFact(
                "Shizuku (updates)",
                runCatching {
                        when {
                            !rikka.shizuku.Shizuku.pingBinder() -> "Not running"
                            rikka.shizuku.Shizuku.checkSelfPermission() ==
                                android.content.pm.PackageManager.PERMISSION_GRANTED ->
                                "Running, authorized"
                            else -> "Running, not authorized"
                        }
                    }
                    .getOrDefault("Not available"),
                "mdi:package-down",
            )
        facts +=
            DeviceFact(
                "Location sharing",
                if (session.automaticLocationSharing) "On" else "Off",
                "mdi:map-marker",
            )
        facts +=
            DeviceFact(
                "Status sharing",
                if (session.automaticDeviceSharing) "On" else "Off",
                "mdi:cellphone-information",
            )
        facts +=
            DeviceFact(
                "Push",
                if (session.pushEndpoint != null) "Registered" else "Not registered",
                "mdi:access-point",
            )
        val state = runCatching { repository.state.first() }.getOrNull()
        state?.let {
            facts +=
                DeviceFact(
                    "Last sync",
                    it.fetchedAt?.let { at -> "${duration(System.currentTimeMillis() - at)} ago" }
                        ?: "Never",
                    "mdi:sync",
                )
            facts +=
                DeviceFact(
                    "Outbox",
                    if (it.pending.isEmpty()) "Empty" else "${it.pending.size} waiting",
                    "mdi:tray-full",
                )
            facts +=
                DeviceFact(
                    "Connection to Alles",
                    when {
                        it.serverDown -> "Server down"
                        it.online -> "Online"
                        else -> "Offline"
                    },
                    "mdi:server-network",
                )
        }
        if (repository.pendingHome.value != null) {
            facts += DeviceFact("Home layout", "Edited offline, not sent yet", "mdi:cloud-upload")
        }
        // The last crash: when, what, and where in Alles.
        val crash = dev.pschmitt.alles.CrashTrace.latest(context)
        if (crash == null) {
            facts += DeviceFact("Last crash", "None", "mdi:check-circle")
        } else {
            facts +=
                DeviceFact(
                    "Last crash",
                    "${duration(System.currentTimeMillis() - crash.modifiedAt)} ago",
                    "mdi:alert-octagon",
                )
            val lines = crash.trace.lines().map { it.trim() }.filter { it.isNotEmpty() }
            lines
                .firstOrNull { !it.startsWith("Alles Android") && !it.startsWith("at ") }
                ?.let { facts += DeviceFact("Crash", it.take(200), "mdi:bug") }
            lines
                .filter { it.startsWith("at dev.pschmitt.alles") }
                .take(8)
                .forEachIndexed { index, frame ->
                    facts += DeviceFact("Frame ${index + 1}", frame.removePrefix("at ").take(200))
                }
            lines
                .firstOrNull { it.startsWith("Caused by:") }
                ?.let {
                    facts += DeviceFact("Caused by", it.removePrefix("Caused by:").trim().take(200))
                }
        }
        return facts
    }

    private fun deviceName(context: Context): String =
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf {
            it.isNotBlank()
        } ?: "${Build.MANUFACTURER} ${Build.MODEL}"

    private fun yesNo(value: Boolean) = if (value) "Yes" else "No"

    private fun duration(ms: Long): String {
        val minutes = ms / 60_000
        return when {
            minutes < 1 -> "under a minute"
            minutes < 60 -> "$minutes min"
            minutes < 48 * 60 -> "${minutes / 60} h ${minutes % 60} min"
            else -> "${minutes / (24 * 60)} days"
        }
    }

    private fun battery(context: Context): List<DeviceFact> {
        val status =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return listOf(DeviceFact("Battery", "Unknown", "mdi:battery-unknown"))
        val manager = context.getSystemService(BatteryManager::class.java)
        val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
        val state = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging =
            state == BatteryManager.BATTERY_STATUS_CHARGING ||
                state == BatteryManager.BATTERY_STATUS_FULL
        val plugged =
            when (status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "Charger"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless charger"
                BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
                else -> null
            }
        val tens = ((percent ?: 0) / 10).coerceIn(1, 10) * 10
        val icon =
            when {
                charging && tens == 100 -> "mdi:battery-charging-100"
                charging -> "mdi:battery-charging-$tens"
                tens == 100 -> "mdi:battery"
                else -> "mdi:battery-$tens"
            }
        val facts = mutableListOf<DeviceFact>()
        facts += DeviceFact("Battery", percent?.let { "$it %" } ?: "Unknown", icon)
        facts +=
            DeviceFact(
                "Charging",
                when (state) {
                    BatteryManager.BATTERY_STATUS_FULL -> "Full" + (plugged?.let { ", $it" } ?: "")
                    BatteryManager.BATTERY_STATUS_CHARGING ->
                        "Yes" + (plugged?.let { ", $it" } ?: "")
                    else -> "No"
                },
                "mdi:power-plug",
            )
        if (charging && state != BatteryManager.BATTERY_STATUS_FULL) {
            manager
                .computeChargeTimeRemaining()
                .takeIf { it > 0 }
                ?.let { facts += DeviceFact("Full in", duration(it), "mdi:timer-outline") }
        }
        val tenths = status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        if (tenths != Int.MIN_VALUE) {
            facts += DeviceFact("Temperature", "%.1f °C".format(tenths / 10.0), "mdi:thermometer")
        }
        val health =
            when (status.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
                else -> null
            }
        health?.let { facts += DeviceFact("Health", it, "mdi:heart-pulse") }
        val power = context.getSystemService(PowerManager::class.java)
        facts += DeviceFact("Battery saver", if (power.isPowerSaveMode) "On" else "Off", "mdi:leaf")
        return facts
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun network(context: Context): List<DeviceFact> {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val facts = mutableListOf<DeviceFact>()
        if (caps == null) {
            facts += DeviceFact("Connection", "Offline", "mdi:wifi-off")
        } else {
            val kind =
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    else -> "Other"
                }
            facts += DeviceFact("Connection", kind, "mdi:signal")
            facts +=
                DeviceFact(
                    "Internet",
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "Working"
                    else "Not confirmed",
                    "mdi:earth",
                )
            facts +=
                DeviceFact(
                    "Metered",
                    yesNo(!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)),
                    "mdi:cash",
                )
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                facts += DeviceFact("VPN", "On", "mdi:vpn")
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
                val info = wifi.connectionInfo
                val ssid = info?.ssid?.removeSurrounding("\"")
                facts +=
                    DeviceFact(
                        "Wi-Fi",
                        if (ssid.isNullOrBlank() || ssid == WifiManager.UNKNOWN_SSID)
                            "Name hidden (Alles needs location access)"
                        else ssid,
                        "mdi:wifi",
                    )
                if (info != null && info.rssi > -127) {
                    val bars = WifiManager.calculateSignalLevel(info.rssi, 5)
                    facts +=
                        DeviceFact(
                            "Wi-Fi signal",
                            "$bars of 4 bars (${info.rssi} dBm)",
                            "mdi:wifi-strength-3",
                        )
                }
                if (info != null && info.linkSpeed > 0) {
                    facts += DeviceFact("Link speed", "${info.linkSpeed} Mbit/s", "mdi:speedometer")
                }
            }
        }
        val telephony = context.getSystemService(TelephonyManager::class.java)
        telephony
            ?.networkOperatorName
            ?.takeIf { it.isNotBlank() }
            ?.let {
                facts += DeviceFact("Carrier", it, "mdi:sim")
            }
        telephony?.signalStrength?.level?.let {
            facts += DeviceFact("Mobile signal", "$it of 4 bars", "mdi:signal")
        }
        return facts
    }

    private fun sound(context: Context): List<DeviceFact> {
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val facts = mutableListOf<DeviceFact>()
        val (ringer, ringerIcon) =
            when (audio.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent" to "mdi:bell-off"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate" to "mdi:vibrate"
                else -> "Ring" to "mdi:bell-ring"
            }
        facts += DeviceFact("Ringer", ringer, ringerIcon)
        val dnd =
            when (notifications.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_ALL -> "Off"
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "On (priority only)"
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> "On (alarms only)"
                NotificationManager.INTERRUPTION_FILTER_NONE -> "On (total silence)"
                else -> "Unknown"
            }
        facts += DeviceFact("Do Not Disturb", dnd, "mdi:minus-circle-outline")
        fun volume(label: String, stream: Int, icon: String) {
            val max = audio.getStreamMaxVolume(stream).takeIf { it > 0 } ?: return
            val percent = (audio.getStreamVolume(stream) * 100f / max).roundToInt()
            facts += DeviceFact(label, "$percent %", icon)
        }
        volume("Ring volume", AudioManager.STREAM_RING, "mdi:phone-ring")
        volume("Media volume", AudioManager.STREAM_MUSIC, "mdi:music-note")
        volume("Alarm volume", AudioManager.STREAM_ALARM, "mdi:alarm")
        val output =
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstNotNullOfOrNull { device ->
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_USB_HEADSET ->
                        device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Headphones"
                    else -> null
                }
            }
        facts += DeviceFact("Audio output", output ?: "Phone speaker", "mdi:headphones")
        facts += DeviceFact("Music playing", yesNo(audio.isMusicActive), "mdi:music-note")
        return facts
    }

    private suspend fun screen(context: Context): List<DeviceFact> {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val facts = mutableListOf<DeviceFact>()
        facts +=
            DeviceFact(
                "Screen",
                if (power.isInteractive) "On" else "Off",
                "mdi:monitor-cellphone",
            )
        facts +=
            DeviceFact(
                "Locked",
                yesNo(keyguard.isDeviceLocked),
                if (keyguard.isDeviceLocked) "mdi:lock" else "mdi:lock-open",
            )
        val inFront =
            withContext(Dispatchers.Main.immediate) {
                ProcessLifecycleOwner.get()
                    .lifecycle
                    .currentState
                    .isAtLeast(Lifecycle.State.STARTED)
            }
        facts += DeviceFact("Alles open", yesNo(inFront), "mdi:application")
        runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }
            .getOrNull()
            ?.let {
                val auto =
                    runCatching {
                            Settings.System.getInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                            ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                        }
                        .getOrDefault(false)
                facts +=
                    DeviceFact(
                        "Brightness",
                        "${it * 100 / 255} %" + if (auto) ", automatic" else "",
                        "mdi:brightness-6",
                    )
            }
        return facts
    }

    private fun storage(context: Context): List<DeviceFact> {
        val stat = StatFs(Environment.getDataDirectory().path)
        val free = stat.availableBytes
        val total = stat.totalBytes
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        return listOf(
            DeviceFact(
                "Free storage",
                "${Formatter.formatShortFileSize(context, free)} of " +
                    "${Formatter.formatShortFileSize(context, total)} (${free * 100 / total.coerceAtLeast(1)} %)",
                "mdi:harddisk",
            ),
            DeviceFact(
                "Free memory",
                "${Formatter.formatShortFileSize(context, memory.availMem)} of " +
                    Formatter.formatShortFileSize(context, memory.totalMem),
                "mdi:memory",
            ),
        )
    }

    private fun phone(context: Context): List<DeviceFact> {
        val now = ZonedDateTime.now()
        return listOf(
            DeviceFact("Phone", deviceName(context), "mdi:cellphone"),
            DeviceFact(
                "Model",
                "${Build.MANUFACTURER} ${Build.MODEL}",
                "mdi:cellphone-information",
            ),
            DeviceFact(
                "Android",
                "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "mdi:android",
            ),
            DeviceFact("Security patch", Build.VERSION.SECURITY_PATCH, "mdi:shield-check"),
            DeviceFact(
                "Alles",
                "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                "mdi:update",
            ),
            DeviceFact("Up for", duration(SystemClock.elapsedRealtime()), "mdi:timer-outline"),
            DeviceFact(
                "Local time",
                now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) +
                    " (${TimeZone.getDefault().id})",
                "mdi:map-clock",
            ),
            DeviceFact("Language", Locale.getDefault().displayName, "mdi:translate"),
        )
    }
}
