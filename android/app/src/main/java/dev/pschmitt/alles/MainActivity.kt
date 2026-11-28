package dev.pschmitt.alles

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import dev.pschmitt.alles.auth.SignIn
import dev.pschmitt.alles.push.Push
import dev.pschmitt.alles.ui.AllesRoot
import dev.pschmitt.alles.ui.theme.AllesTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Deep link target (`alles://chat/<id>`, `alles://tasks`) for the UI. */
    private val deepLink = MutableStateFlow<Uri?>(null)
    private val signInError = MutableStateFlow<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { Push.setUp(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val repository = AllesApplication.from(this).repository
        setContent {
            AllesTheme {
                AllesRoot(
                    repository = repository,
                    deepLink = deepLink,
                    signInError = signInError,
                    onSignIn = { SignIn.start(this, repository) },
                    onNotifications = {
                        if (
                            Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                    android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            Push.setUp(this)
                        }
                    },
                )
            }
        }
        handle(intent)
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
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            Push.setUp(this@MainActivity)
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
