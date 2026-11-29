package dev.pschmitt.alles

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.pschmitt.alles.auth.SignIn
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.push.DirectNotificationService
import dev.pschmitt.alles.push.Push
import dev.pschmitt.alles.ui.AllesRoot
import dev.pschmitt.alles.ui.theme.AllesTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Deep link target (`alles://chat/<id>`, `alles://tasks`) for the UI. */
    private val deepLink = MutableStateFlow<Uri?>(null)
    private val signInError = MutableStateFlow<String?>(null)

    private var lastCrash by mutableStateOf<CrashTrace.Report?>(null)
    private var showNotificationSettings by mutableStateOf(false)
    private var permissionForDirect = false

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) applyNotificationMode(permissionForDirect)
        }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    private fun selectNotificationMode(direct: Boolean) {
        showNotificationSettings = false
        if (canPostNotifications()) {
            applyNotificationMode(direct)
        } else {
            permissionForDirect = direct
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun applyNotificationMode(direct: Boolean, fromServer: Boolean = false) {
        val repository = AllesApplication.from(this).repository
        val session = repository.session
        if (session.token.value == null) return
        session.directNotifications = direct
        if (direct) {
            DirectNotificationService.start(this)
        } else {
            DirectNotificationService.stop(this)
            Push.setUp(this)
        }
        if (!fromServer) {
            lifecycleScope.launch { repository.pushSettings(Repository.NOTIFICATION_MODE) }
        }
    }

    override fun onResume() {
        super.onResume()
        val session = AllesApplication.from(this).repository.session
        if (session.token.value != null && session.directNotifications && canPostNotifications()) {
            DirectNotificationService.start(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lastCrash = CrashTrace.unseen(this)
        val repository = AllesApplication.from(this).repository
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.notificationModeChanges.collect { direct ->
                    if (canPostNotifications()) applyNotificationMode(direct, fromServer = true)
                    else repository.session.directNotifications = direct
                }
            }
        }
        setContent {
            AllesTheme {
                val crash = lastCrash
                if (crash != null) {
                    CrashTraceDialog(crash) {
                        CrashTrace.markSeen(this, crash)
                        lastCrash = null
                    }
                } else {
                    AllesRoot(
                        repository = repository,
                        deepLink = deepLink,
                        signInError = signInError,
                        onSignIn = { SignIn.start(this, repository) },
                        onNotificationMode = ::selectNotificationMode,
                    )
                    if (showNotificationSettings) {
                        AlertDialog(
                            onDismissRequest = { showNotificationSettings = false },
                            title = { Text("Notifications") },
                            text = {
                                Text(
                                    "Always-on delivery connects directly to Alles and keeps a status notification visible. UnifiedPush uses a distributor such as ntfy."
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { selectNotificationMode(true) }) {
                                    Text("Always-on delivery")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { selectNotificationMode(false) }) {
                                    Text("Use UnifiedPush")
                                }
                            },
                        )
                    }
                }
            }
        }
        if (lastCrash == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "alles") return
        if (uri.host == "auth") {
            val repository = AllesApplication.from(this).repository
            lifecycleScope.launch {
                when (val result = SignIn.complete(uri, repository)) {
                    is SignIn.Result.Success -> {
                        signInError.value = null
                        if (repository.session.directNotifications && canPostNotifications()) {
                            DirectNotificationService.start(this@MainActivity)
                        } else {
                            showNotificationSettings = true
                        }
                    }
                    is SignIn.Result.Failure -> signInError.value = result.message
                }
            }
        } else {
            deepLink.value = uri
        }
    }
}
