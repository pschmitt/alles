package dev.pschmitt.alles.sync

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.LocationResponse
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object LocationSharing {
    private val requestLock = Mutex()

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private suspend fun canLocate(context: Context): Boolean =
        hasLocationPermission(context) &&
            (hasBackgroundPermission(context) ||
                withContext(Dispatchers.Main.immediate) {
                    ProcessLifecycleOwner.get()
                        .lifecycle
                        .currentState
                        .isAtLeast(Lifecycle.State.STARTED)
                })

    suspend fun answerPending(context: Context, repository: Repository): Boolean =
        requestLock.withLock {
            val session = repository.session
            val token = session.token.value ?: return@withLock true
            if (!session.automaticLocationSharing || !canLocate(context)) return@withLock true
            try {
                val pending = repository.api.locationRequests()
                if (pending.isEmpty()) return@withLock true
                val location = currentLocation(context) ?: return@withLock false
                val response =
                    LocationResponse(
                        "share",
                        location.latitude,
                        location.longitude,
                        location.accuracy,
                    )
                for (request in pending) {
                    if (
                        session.token.value != token ||
                            !session.automaticLocationSharing ||
                            !canLocate(context)
                    ) {
                        return@withLock true
                    }
                    try {
                        repository.api.answerLocation(request.id, response)
                    } catch (error: ApiException) {
                        if (error.code != 404) throw error
                    }
                }
                true
            } catch (error: ApiException) {
                error.permanent
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                true
            }
        }

    private suspend fun currentLocation(context: Context): Location? {
        val manager = context.getSystemService(LocationManager::class.java)
        for (provider in
            listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)) {
            if (provider !in manager.allProviders || !manager.isProviderEnabled(provider)) continue
            val fix =
                withTimeoutOrNull(7_000) { readLocation(context, manager, provider) } ?: continue
            val age = SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos
            if (age in 0..120_000_000_000L && fix.hasAccuracy()) return fix
        }
        return null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun readLocation(
        context: Context,
        manager: LocationManager,
        provider: String,
    ): Location? = suspendCancellableCoroutine { continuation ->
        val cancellation = CancellationSignal()
        continuation.invokeOnCancellation { cancellation.cancel() }
        LocationManagerCompat.getCurrentLocation(
            manager,
            provider,
            cancellation,
            ContextCompat.getMainExecutor(context),
        ) {
            continuation.resume(it)
        }
    }
}
