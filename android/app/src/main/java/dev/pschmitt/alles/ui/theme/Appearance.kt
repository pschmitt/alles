package dev.pschmitt.alles.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext

/** The accent color: synced in the profile, or this phone's Material You colors. */
object Appearance {
    private const val PREFS = "alles-appearance"
    private const val DEVICE_COLORS = "device-colors"

    /** Material You exists from Android 12 on. */
    val supportsDeviceColors: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun load(context: Context) {
        Alles.deviceColors =
            supportsDeviceColors &&
                context
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(DEVICE_COLORS, false)
    }

    /** Per phone, as each phone has its own wallpaper colors. */
    fun setDeviceColors(context: Context, on: Boolean) {
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(DEVICE_COLORS, on)
            .apply()
        Alles.deviceColors = on && supportsDeviceColors
    }
}

/** Keeps [Alles.Lime] on the accent: device colors, a just-picked one, or the synced [name]. */
@Composable
fun ApplyAccent(name: String?) {
    val context = LocalContext.current
    // Read this phone's choice once; the accent follows as soon as it is loaded.
    LaunchedEffect(Unit) { Appearance.load(context) }
    val color =
        if (Alles.deviceColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicDarkColorScheme(context).primary
        } else {
            Alles.accents[Alles.pendingAccent ?: name] ?: Alles.accents.getValue("lime")
        }
    SideEffect { Alles.setAccent(color) }
    LaunchedEffect(name) { if (Alles.pendingAccent == name) Alles.pendingAccent = null }
}
