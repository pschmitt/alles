package dev.pschmitt.alles.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import dev.pschmitt.alles.BuildConfig
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The device token (AES-GCM with a non-exportable Android Keystore key), the server URL and the
 * sign-in values that must survive the trip through the browser.
 */
class SessionStore(context: Context, private val temporary: Boolean = false) {
    private val prefs: SharedPreferences =
        context
            .getSharedPreferences(
                if (temporary) "alles-temporary-session" else "alles-session",
                Context.MODE_PRIVATE,
            )
            .also { if (temporary) it.edit { clear() } }

    private val _token = MutableStateFlow(prefs.getString(KEY_TOKEN, null)?.let(::decrypt))
    val token: StateFlow<String?> = _token.asStateFlow()

    val serverUrl: String
        get() = prefs.getString(KEY_SERVER, null) ?: BuildConfig.DEFAULT_SERVER_URL

    fun setServerUrl(url: String) = prefs.edit { putString(KEY_SERVER, url.trimEnd('/')) }

    fun signIn(token: String, displayName: String) {
        prefs.edit {
            if (!temporary) putString(KEY_TOKEN, encrypt(token))
            putString(KEY_NAME, displayName)
        }
        _token.value = token
    }

    /**
     * Home Assistant's address and the user's token, for calling it directly (encrypted like the
     * session token). Null until the server hands them out, or when it refuses.
     */
    var haDirect: Pair<String, String>?
        get() {
            val url = prefs.getString(KEY_HA_URL, null) ?: return null
            val token = prefs.getString(KEY_HA_TOKEN, null)?.let(::decrypt) ?: return null
            return url to token
        }
        set(value) = prefs.edit {
            if (value == null || temporary) {
                remove(KEY_HA_URL)
                remove(KEY_HA_TOKEN)
            } else {
                putString(KEY_HA_URL, value.first)
                putString(KEY_HA_TOKEN, encrypt(value.second))
            }
        }

    fun signOut() {
        prefs.edit {
            remove(KEY_TOKEN)
            remove(KEY_HA_URL)
            remove(KEY_HA_TOKEN)
            remove(KEY_PUSH_ENDPOINT)
            remove(KEY_AUTO_LOCATION)
            remove(KEY_SETTINGS_DIRTY)
            remove(KEY_LAST_RECIPIENT)
            remove(KEY_LOCATION_RECIPIENT)
            remove(KEY_TV)
        }
        _token.value = null
    }

    val displayName: String?
        get() = prefs.getString(KEY_NAME, null)

    /** PKCE verifier and state of a sign-in that is in the browser right now. */
    fun pendingLogin(): Pair<String, String>? {
        val verifier = prefs.getString(KEY_VERIFIER, null) ?: return null
        val state = prefs.getString(KEY_STATE, null) ?: return null
        return verifier to state
    }

    fun setPendingLogin(verifier: String, state: String) = prefs.edit {
        putString(KEY_VERIFIER, verifier)
        putString(KEY_STATE, state)
    }

    fun clearPendingLogin() = prefs.edit {
        remove(KEY_VERIFIER)
        remove(KEY_STATE)
    }

    var automaticLocationSharing: Boolean
        get() = prefs.getBoolean(KEY_AUTO_LOCATION, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_LOCATION, value) }

    /** Home's layout edited offline, as JSON, until the server has it. */
    var pendingHomeLayout: String?
        get() = prefs.getString(KEY_PENDING_HOME, null)
        set(value) = prefs.edit {
            if (value == null) remove(KEY_PENDING_HOME) else putString(KEY_PENDING_HOME, value)
        }

    var automaticDeviceSharing: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DEVICE, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_DEVICE, value) }

    /** The Admin tab's last "Ask a phone" choice. */
    var lastDeviceProperty: String?
        get() = prefs.getString(KEY_DEVICE_PROPERTY, null)
        set(value) = prefs.edit { putString(KEY_DEVICE_PROPERTY, value) }

    /** The Admin tab's last recipient. */
    var lastRecipient: String?
        get() = prefs.getString(KEY_LAST_RECIPIENT, null)
        set(value) = prefs.edit { putString(KEY_LAST_RECIPIENT, value) }

    var lastLocationRecipient: String?
        get() = prefs.getString(KEY_LOCATION_RECIPIENT, null)
        set(value) = prefs.edit { putString(KEY_LOCATION_RECIPIENT, value) }

    /** The last TV overview the server sent (JSON): the offline copy of the TV tab. */
    var tvCache: String?
        get() = prefs.getString(KEY_TV, null)
        set(value) {
            if (!temporary) prefs.edit { putString(KEY_TV, value) }
        }

    /** Profile settings changed on this phone that the server has not received yet. */
    var unsentSettings: Set<String>
        get() = prefs.getStringSet(KEY_SETTINGS_DIRTY, emptySet()).orEmpty()
        set(value) = prefs.edit { putStringSet(KEY_SETTINGS_DIRTY, value) }

    var pushEndpoint: String?
        get() = prefs.getString(KEY_PUSH_ENDPOINT, null)
        set(value) = prefs.edit { putString(KEY_PUSH_ENDPOINT, value) }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let {
            return it
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec.Builder(
                            KEY_ALIAS,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                        )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
            }
            .generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray())
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    /** Null when the key is gone (app data restored elsewhere): sign in again. */
    private fun decrypt(value: String): String? =
        runCatching {
                val sealed = Base64.decode(value, Base64.NO_WRAP)
                val cipher =
                    Cipher.getInstance(TRANSFORMATION).apply {
                        init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
                    }
                String(cipher.doFinal(sealed, 12, sealed.size - 12))
            }
            .getOrNull()

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "alles-session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_TOKEN = "token"
        const val KEY_HA_URL = "ha_url"
        const val KEY_HA_TOKEN = "ha_token"
        const val KEY_NAME = "display_name"
        const val KEY_SERVER = "server_url"
        const val KEY_VERIFIER = "pkce_verifier"
        const val KEY_STATE = "pkce_state"
        const val KEY_AUTO_LOCATION = "automatic_location_sharing"
        const val KEY_AUTO_DEVICE = "automatic_device_sharing"
        const val KEY_PENDING_HOME = "pending_home_layout"
        const val KEY_DEVICE_PROPERTY = "device_property"
        const val KEY_PUSH_ENDPOINT = "push_endpoint"
        const val KEY_SETTINGS_DIRTY = "settings_dirty"
        const val KEY_LAST_RECIPIENT = "last_recipient"
        const val KEY_LOCATION_RECIPIENT = "location_recipient"
        const val KEY_TV = "tv_overview"
    }
}
