package dev.pschmitt.alles

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.os.BundleCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import dev.pschmitt.alles.auth.SignIn
import dev.pschmitt.alles.push.Push
import dev.pschmitt.alles.ui.AllesRoot
import dev.pschmitt.alles.ui.theme.AllesTheme
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class SharedChatDraft(val conversationId: String, val uris: List<Uri>)

class MainActivity : ComponentActivity() {
    /** Deep link target (`alles://chat/<id>`, `alles://tasks`) for the UI. */
    private val deepLink = MutableStateFlow<Uri?>(null)
    private val signInError = MutableStateFlow<String?>(null)
    private val sharedChatDraft = MutableStateFlow<SharedChatDraft?>(null)

    private var lastCrash by mutableStateOf<CrashTrace.Report?>(null)
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) Push.ensureRegistered(this)
        }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    /** Notifications come through the built-in FCM distributor: ask once, then register. */
    private fun allowNotifications() {
        if (canPostNotifications()) Push.ensureRegistered(this)
        else notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            val id = savedInstanceState.getString("shareConversation")
            val uris =
                BundleCompat.getParcelableArrayList(
                    savedInstanceState,
                    "sharedFiles",
                    Uri::class.java,
                )
            if (id != null && !uris.isNullOrEmpty())
                sharedChatDraft.value = SharedChatDraft(id, uris)
        }
        lastCrash = CrashTrace.unseen(this)
        val repository = AllesApplication.from(this).repository
        if (repository.session.token.value != null && canPostNotifications()) {
            Push.ensureRegistered(this)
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
                        sharedChatDraft = sharedChatDraft,
                        onSignIn = { SignIn.start(this, repository) },
                        onAllowNotifications = ::allowNotifications,
                    )
                }
            }
        }
        if (lastCrash == null && savedInstanceState == null) handle(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        sharedChatDraft.value?.let {
            outState.putString("shareConversation", it.conversationId)
            outState.putParcelableArrayList("sharedFiles", ArrayList(it.uris))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handleShare(intent: Intent) {
        val uris =
            try {
                val extras =
                    if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                        IntentCompat.getParcelableArrayListExtra(
                                intent,
                                Intent.EXTRA_STREAM,
                                Uri::class.java,
                            )
                            .orEmpty()
                    } else {
                        listOfNotNull(
                            IntentCompat.getParcelableExtra(
                                intent,
                                Intent.EXTRA_STREAM,
                                Uri::class.java,
                            )
                        )
                    }
                val clip = intent.clipData
                if (extras.size > 4 || (clip?.itemCount ?: 0) > 4) {
                    Toast.makeText(this, "Share up to 4 files at a time.", Toast.LENGTH_SHORT)
                        .show()
                    return
                }
                val clips =
                    clip?.let { data -> List(data.itemCount) { data.getItemAt(it).uri } }.orEmpty()
                (extras + clips.filterNotNull()).distinct()
            } catch (_: BadParcelableException) {
                emptyList()
            } catch (_: ClassCastException) {
                emptyList()
            }
        if (uris.size > 4) {
            Toast.makeText(this, "Share up to 4 files at a time.", Toast.LENGTH_SHORT).show()
            return
        }
        if (
            uris.isEmpty() ||
                uris.any { uri ->
                    uri.scheme != "content" ||
                        uri.authority == "$packageName.chat-attachments" ||
                        checkUriPermission(
                            uri,
                            Process.myPid(),
                            Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        ) != PackageManager.PERMISSION_GRANTED
                }
        ) {
            Toast.makeText(this, "No readable files were shared.", Toast.LENGTH_SHORT).show()
            return
        }
        sharedChatDraft.value = SharedChatDraft(UUID.randomUUID().toString(), uris)
    }

    private fun handle(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            handleShare(intent)
            return
        }
        val uri = intent.data ?: return
        if (uri.scheme != "alles") return
        if (uri.host == "auth") {
            val repository = AllesApplication.from(this).repository
            lifecycleScope.launch {
                when (val result = SignIn.complete(uri, repository)) {
                    is SignIn.Result.Success -> {
                        signInError.value = null
                        allowNotifications()
                    }
                    is SignIn.Result.Failure -> signInError.value = result.message
                }
            }
        } else {
            deepLink.value = uri
        }
    }
}
