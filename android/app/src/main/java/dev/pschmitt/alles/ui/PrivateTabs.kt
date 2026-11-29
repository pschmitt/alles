package dev.pschmitt.alles.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** Device-local locks. Unlocks live only in memory and end when the app goes to the background. */
class PrivateTabs(context: Context) {
    enum class Section(val label: String) {
        Admin("Admin"),
        Stash("Stash"),
    }

    private val prefs = context.getSharedPreferences("private-tabs", Context.MODE_PRIVATE)
    private val _required = MutableStateFlow(Section.entries.filter {
        prefs.getBoolean(it.name, false)
    }.toSet())
    val required = _required.asStateFlow()
    private val _unlocked = MutableStateFlow<Set<Section>>(emptySet())
    val unlocked = _unlocked.asStateFlow()
    private var generation = 0

    fun lockAll() {
        generation++
        _unlocked.value = emptySet()
    }

    suspend fun unlock(context: Context, section: Section): String? {
        val requestedAt = generation
        val error = authenticate(context, "Unlock ${section.label}")
        if (error == null && requestedAt == generation) _unlocked.update { it + section }
        return error
    }

    suspend fun setRequired(context: Context, section: Section, enabled: Boolean): String? {
        val error = authenticate(context, "Change ${section.label} lock")
        if (error != null) return error
        prefs.edit().putBoolean(section.name, enabled).apply()
        _required.update { if (enabled) it + section else it - section }
        _unlocked.update { it - section }
        return null
    }

    private suspend fun authenticate(context: Context, title: String): String? {
        val manager = context.getSystemService(BiometricManager::class.java)
        val status =
            if (Build.VERSION.SDK_INT >= 30) {
                manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                manager.canAuthenticate()
            }
        if (status != BiometricManager.BIOMETRIC_SUCCESS) {
            return if (status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
                "Set up a supported biometric in Android Settings."
            else "Biometric authentication is unavailable."
        }
        val cancellation = CancellationSignal()
        return suspendCancellableCoroutine { continuation ->
            val builder =
                BiometricPrompt.Builder(context)
                    .setTitle(title)
                    .setNegativeButton("Cancel", context.mainExecutor) { _, _ ->
                        if (continuation.isActive) continuation.resume("Authentication cancelled.")
                    }
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            }
            continuation.invokeOnCancellation { cancellation.cancel() }
            builder.build().authenticate(cancellation, context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (continuation.isActive) continuation.resume(null)
                    }

                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        if (continuation.isActive) continuation.resume(message.toString())
                    }
                })
        }
    }
}

@Composable
fun LockedTab(locks: PrivateTabs, section: PrivateTabs.Section, title: String = section.label) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(section) { mutableStateOf(false) }
    var message by remember(section) { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.displayMedium)
        Button(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                try {
                    message = locks.unlock(context, section)
                } finally {
                    busy = false
                }
            }
        }) { Text("Unlock ${section.label}") }
        message?.let { Text(it) }
    }
}


/** Keep protected content out of screenshots, casting and the system's task preview. */
@Composable
fun ProtectPrivateContent(enabled: Boolean) {
    val context = LocalContext.current
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<Activity>().firstOrNull()
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val changed = enabled && window != null && window.attributes.flags and flag == 0
        if (changed) window?.addFlags(flag)
        onDispose {
            if (changed) window?.clearFlags(flag)
        }
    }
}
