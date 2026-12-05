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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Device-local locks. Unlocks live only in memory and end when the app goes to the background. */
class PrivateTabs(context: Context) {
    enum class Section(val label: String) {
        Admin("Admin"),
        Stash("Stash"),
    }

    private val prefs = context.getSharedPreferences("private-tabs", Context.MODE_PRIVATE)
    private val _required =
        MutableStateFlow(
            Section.entries
                .filter {
                    prefs.getBoolean(it.name, false)
                }
                .toSet()
        )
    val required = _required.asStateFlow()
    private val _unlocked = MutableStateFlow<Set<Section>>(emptySet())
    val unlocked = _unlocked.asStateFlow()
    private var generation = 0
    private val pinMutex = Mutex()
    private val _hasPin = MutableStateFlow(prefs.contains(PIN_SALT) && prefs.contains(PIN_HASH))
    val hasPin = _hasPin.asStateFlow()

    fun lockAll() {
        generation++
        _unlocked.value = emptySet()
    }

    suspend fun unlock(context: Context, section: Section, pin: String? = null): String? {
        val requestedAt = generation
        val error =
            if (pin == null) authenticate(context, "Unlock ${section.label}") else verifyPin(pin)
        if (error == null && requestedAt == generation) _unlocked.update { it + section }
        return error
    }

    suspend fun setRequired(
        context: Context,
        section: Section,
        enabled: Boolean,
        pin: String? = null,
    ): String? {
        val requestedAt = generation
        val error =
            if (pin == null) authenticate(context, "Change ${section.label} lock")
            else verifyPin(pin)
        if (error != null) return error
        if (requestedAt != generation) return "Authentication expired."
        prefs.edit().putBoolean(section.name, enabled).apply()
        _required.update { if (enabled) it + section else it - section }
        _unlocked.update { it - section }
        return null
    }

    suspend fun setPin(context: Context, current: String, new: String): String? {
        if (new.isEmpty() && required.value.isNotEmpty()) {
            return "Turn off the Stash and Admin locks before removing your PIN."
        }
        if (new.isNotEmpty() && !validPin(new)) return "Enter 6 to 12 digits."
        val requestedAt = generation
        val error =
            when {
                hasPin.value -> verifyPin(current)
                required.value.isNotEmpty() -> authenticate(context, "Set Alles PIN")
                else -> null
            }
        if (error != null) return error
        if (requestedAt != generation) return "Authentication expired."
        if (new.isEmpty()) {
            prefs.edit().remove(PIN_SALT).remove(PIN_HASH).apply()
            _hasPin.value = false
        } else {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val hash = withContext(Dispatchers.Default) { digestPin(new, salt) }
            if (requestedAt != generation) return "Authentication expired."
            prefs
                .edit()
                .putString(PIN_SALT, Base64.getEncoder().encodeToString(salt))
                .putString(PIN_HASH, Base64.getEncoder().encodeToString(hash))
                .apply()
            _hasPin.value = true
        }
        lockAll()
        return null
    }

    private suspend fun verifyPin(pin: String): String? = pinMutex.withLock {
        val wait = prefs.getLong(PIN_RETRY_AT, 0) - System.currentTimeMillis()
        if (wait > 0)
            return@withLock "Too many attempts. Try again in ${(wait + 999) / 1000} seconds."
        val salt = prefs.getString(PIN_SALT, null) ?: return@withLock "Set an Alles PIN first."
        val expected = prefs.getString(PIN_HASH, null) ?: return@withLock "Set an Alles PIN first."
        if (!validPin(pin)) return@withLock "Enter 6 to 12 digits."
        val matches =
            withContext(Dispatchers.Default) {
                MessageDigest.isEqual(
                    Base64.getDecoder().decode(expected),
                    digestPin(pin, Base64.getDecoder().decode(salt)),
                )
            }
        val attempts = if (matches) 0 else prefs.getInt(PIN_ATTEMPTS, 0) + 1
        val locked = attempts >= 5
        withContext(Dispatchers.IO) {
            prefs
                .edit()
                .putInt(PIN_ATTEMPTS, if (locked) 0 else attempts)
                .putLong(PIN_RETRY_AT, if (locked) System.currentTimeMillis() + 30_000 else 0)
                .commit()
        }
        when {
            matches -> null
            locked -> "Too many attempts. Try again in 30 seconds."
            else -> "Incorrect PIN."
        }
    }

    private fun digestPin(pin: String, salt: ByteArray): ByteArray {
        val digits = pin.toCharArray()
        val spec = PBEKeySpec(digits, salt, 600_000, 256)
        digits.fill(Char.MIN_VALUE)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private suspend fun authenticate(context: Context, title: String): String? {
        val manager = context.getSystemService(BiometricManager::class.java)
        val status =
            if (Build.VERSION.SDK_INT >= 30) {
                manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION") manager.canAuthenticate()
            }
        if (status != BiometricManager.BIOMETRIC_SUCCESS) {
            return if (status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
                "Set up a supported biometric in Android Settings."
            else "Biometric authentication is unavailable."
        }
        val cancellation = CancellationSignal()
        return suspendCancellableCoroutine { continuation ->
            val builder =
                BiometricPrompt.Builder(context).setTitle(title).setNegativeButton(
                    "Cancel",
                    context.mainExecutor,
                ) { _, _ ->
                    if (continuation.isActive) continuation.resume("Authentication cancelled.")
                }
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            }
            continuation.invokeOnCancellation { cancellation.cancel() }
            builder
                .build()
                .authenticate(
                    cancellation,
                    context.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(
                            result: BiometricPrompt.AuthenticationResult
                        ) {
                            if (continuation.isActive) continuation.resume(null)
                        }

                        override fun onAuthenticationError(code: Int, message: CharSequence) {
                            if (continuation.isActive) continuation.resume(message.toString())
                        }
                    },
                )
        }
    }

    companion object {
        private const val PIN_SALT = "pin-salt"
        private const val PIN_HASH = "pin-hash"
        private const val PIN_ATTEMPTS = "pin-attempts"
        private const val PIN_RETRY_AT = "pin-retry-at"
    }
}

/**
 * The lock screen of a private section. It asks for biometrics as soon as it shows (also when the
 * app comes back from the background, which locks everything); the buttons only appear once that
 * prompt fails. [onFailed] replaces them, e.g. to hide a peeked Stash tab again.
 */
@Composable
fun LockedTab(
    locks: PrivateTabs,
    section: PrivateTabs.Section,
    onFailed: (suspend (String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasPin by locks.hasPin.collectAsStateWithLifecycle()
    var showPin by remember(section) { mutableStateOf(false) }
    var busy by remember(section) { mutableStateOf(true) }
    var message by remember(section) { mutableStateOf<String?>(null) }
    val failed by rememberUpdatedState(onFailed)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(section) {
        // A prompt raised while the app is still coming back gets cancelled.
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        val error = locks.unlock(context, section)
        val onFail = failed
        if (error != null && onFail != null) onFail(error)
        else {
            message = error
            busy = false
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(section.label, style = MaterialTheme.typography.displayMedium)
        // Nothing to press while the first prompt is up.
        if (busy && message == null && !showPin) return@Column
        Button(
            enabled = !busy,
            onClick = {
                busy = true
                scope.launch {
                    try {
                        message = locks.unlock(context, section)
                    } finally {
                        busy = false
                    }
                }
            },
        ) {
            Text(if (hasPin) "Use biometrics" else "Unlock ${section.label}")
        }
        if (hasPin)
            OutlinedButton(onClick = { showPin = true }, enabled = !busy) { Text("Use PIN") }
        message?.let { Text(it) }
    }
    if (showPin) {
        PrivatePinDialog(
            title = "Unlock ${section.label}",
            currentRequired = true,
            newRequired = false,
            action = "Unlock",
            onDismiss = { showPin = false },
            submit = { current, _ -> locks.unlock(context, section, current) },
        )
    }
}

private fun validPin(pin: String) = pin.length in 6..12 && pin.all { it in '0'..'9' }

@Composable
fun PrivatePinDialog(
    title: String,
    currentRequired: Boolean,
    newRequired: Boolean,
    action: String,
    onDismiss: () -> Unit,
    submit: suspend (current: String, new: String) -> String?,
) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentRequired)
                    PinField(if (newRequired) "Current PIN" else "PIN", current) { current = it }
                if (newRequired) {
                    Text("Use 6 to 12 digits.")
                    PinField("New PIN", new) { new = it }
                    PinField("Confirm PIN", confirm) { confirm = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                enabled =
                    !busy &&
                        (!currentRequired || validPin(current)) &&
                        (!newRequired || validPin(new) && validPin(confirm)),
                onClick = {
                    if (newRequired && new != confirm) {
                        error = "PINs don't match."
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                error = submit(current, new)
                                if (error == null) onDismiss()
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            ) {
                Text(action)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun PinField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c in '0'..'9' }.take(12)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = PasswordVisualTransformation(),
    )
}

/** Keep protected content out of screenshots, casting and the system's task preview. */
@Composable
fun ProtectPrivateContent(enabled: Boolean) {
    val context = LocalContext.current
    val activity =
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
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
