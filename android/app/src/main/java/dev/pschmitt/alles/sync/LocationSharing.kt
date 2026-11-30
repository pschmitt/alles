package dev.pschmitt.alles.sync

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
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
     * A fresh fix, as precise as allowed, quickly: a fix another app got in the last minute when it
     * is good to [GOOD_ENOUGH_M]; else the fused provider at high accuracy (Wi-Fi, cell, GPS); when
     * that is still coarser and precise location is granted, GPS for a moment longer. The best one
     * wins.
     */
    private suspend fun currentLocation(context: Context): Location? {
        val manager = context.getSystemService(LocationManager::class.java)
        val precise = hasPreciseLocation(context)
        val usable = { provider: String ->
            provider in manager.allProviders && manager.isProviderEnabled(provider)
        }
        fun fresh(fix: Location?, maxAgeMs: Long) = fix?.takeIf {
            it.hasAccuracy() &&
                (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) in
                    0..maxAgeMs * 1_000_000
        }
        var best: Location? = null
        fun consider(fix: Location?): Location? {
            fix ?: return best
            return (best?.takeIf { it.accuracy <= fix.accuracy } ?: fix).also { best = it }
        }
        if (precise) {
            listOf(
                    "fused",
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER,
                )
                .filter { it in manager.allProviders }
                .forEach { consider(fresh(lastKnown(manager, it), 60_000)) }
            best
                ?.takeIf { it.accuracy <= GOOD_ENOUGH_M }
                ?.let {
                    return it
                }
        }
        val providers =
            if (precise)
                listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            else listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        for (provider in providers) {
            if (!usable(provider)) continue
            val wait = if (provider == LocationManager.GPS_PROVIDER) 15_000L else 8_000L
            val fix = withTimeoutOrNull(wait) { readLocation(context, manager, provider, wait) }
            val chosen = consider(fresh(fix, 120_000)) ?: continue
            if (!precise || chosen.accuracy <= GOOD_ENOUGH_M) return chosen
        }
        return best
    }

    private const val GOOD_ENOUGH_M = 50f

    @SuppressLint("MissingPermission")
    private fun lastKnown(manager: LocationManager, provider: String): Location? =
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun readLocation(
        context: Context,
        manager: LocationManager,
        provider: String,
        waitMs: Long,
    ): Location? = suspendCancellableCoroutine { continuation ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // High accuracy: the fused provider scans Wi-Fi and uses GPS instead of a cell guess.
            val cancellation = android.os.CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            manager.getCurrentLocation(
                provider,
                LocationRequest.Builder(0L)
                    .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                    .setDurationMillis(waitMs)
                    .build(),
                cancellation,
                ContextCompat.getMainExecutor(context),
            ) {
                continuation.resume(it)
            }
            return@suspendCancellableCoroutine
        }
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
