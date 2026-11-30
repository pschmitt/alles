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
            PackageManager.PERMISSION_GRANTED || hasPreciseLocation(context)

    /** Precise (GPS, Wi-Fi) rather than approximate (about 2 km). */
    fun hasPreciseLocation(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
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

    /**
     * A fresh fix, as precise as allowed: the fused provider first (Wi-Fi, cell, GPS); when that is
     * coarser than [GOOD_ENOUGH_M] and precise location is granted, GPS for a moment longer, and
     * the better of the two.
     */
    private suspend fun currentLocation(context: Context): Location? {
        val manager = context.getSystemService(LocationManager::class.java)
        val precise = hasPreciseLocation(context)
        val providers =
            if (precise)
                listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            else listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        var best: Location? = null
        for (provider in providers) {
            if (provider !in manager.allProviders || !manager.isProviderEnabled(provider)) continue
            val wait = if (provider == LocationManager.GPS_PROVIDER) 20_000L else 7_000L
            val fix =
                withTimeoutOrNull(wait) { readLocation(context, manager, provider) } ?: continue
            val age = SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos
            if (age !in 0..120_000_000_000L || !fix.hasAccuracy()) continue
            val chosen = best?.takeIf { it.accuracy <= fix.accuracy } ?: fix
            best = chosen
            if (!precise || chosen.accuracy <= GOOD_ENOUGH_M) return chosen
        }
        return best
    }

    private const val GOOD_ENOUGH_M = 50f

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
