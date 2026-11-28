package dev.pschmitt.alles.auth

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import dev.pschmitt.alles.data.Repository
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Sign-in through the server's OIDC flow in a Custom Tab. The app proves it started the flow with
 * its own PKCE pair: the one-time code the server returns via `alles://auth` is worthless without
 * the verifier.
 */
object SignIn {
    private val random = SecureRandom()

    fun start(context: Context, repository: Repository) {
        val verifier = randomUrlSafe(48)
        val state = randomUrlSafe(16)
        repository.session.setPendingLogin(verifier, state)
        val url = repository.api.loginUrl(challenge(verifier), state)
        CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(
                CustomTabColorSchemeParams.Builder().setToolbarColor(0xFF0C0C0F.toInt()).build()
            )
            .setShowTitle(true)
            .build()
            .launchUrl(context, Uri.parse(url))
    }

    sealed interface Result {
        data class Success(val displayName: String) : Result

        data class Failure(val message: String) : Result
    }

    /** Handle `alles://auth?code=…&state=…` (or `?error=…`). */
    suspend fun complete(uri: Uri, repository: Repository): Result {
        val (verifier, expectedState) =
            repository.session.pendingLogin() ?: return Result.Failure("No sign-in in progress")
        repository.session.clearPendingLogin()
        if (uri.getQueryParameter("state") != expectedState)
            return Result.Failure("Sign-in expired, try again")
        uri.getQueryParameter("error")?.let {
            return Result.Failure(describe(it))
        }
        val code = uri.getQueryParameter("code") ?: return Result.Failure("Sign-in failed")
        return runCatching {
                val response =
                    repository.api.redeem(code, verifier, "${Build.MANUFACTURER} ${Build.MODEL}")
                repository.session.signIn(response.token, response.user.displayName)
                repository.refresh()
                Result.Success(response.user.displayName)
            }
            .getOrElse { Result.Failure("Sign-in failed: ${it.message}") }
    }

    private fun describe(error: String) =
        when (error) {
            "not_allowed" -> "This account may not use alles"
            "access_denied" -> "Sign-in was cancelled"
            else -> "Sign-in failed ($error)"
        }

    private fun randomUrlSafe(bytes: Int): String {
        val buffer = ByteArray(bytes).also(random::nextBytes)
        return Base64.encodeToString(buffer, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    fun challenge(verifier: String): String {
        val digest =
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}
