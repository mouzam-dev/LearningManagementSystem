package com.mujassir.daura.feature.prayer

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.place.PlaceStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Finds this phone's place once, when somebody asks for it. Approximate, and only while the app is open. */
@Singleton
class Locator @Inject constructor(@ApplicationContext private val context: Context, private val places: PlaceStore, @AppScope private val scope: CoroutineScope) {
    enum class Problem(val text: String) {
        Refused("Location is turned off for Daura. In Settings, tap Permissions, then Location, and allow it while using the app."),
        PhoneOff("Location is turned off on this phone. Turn it on, then try again."),
        NotFound("Your location could not be found. Try again outdoors or with Wi-Fi on."),
    }
    /** [news]: what the search found, shown for a few seconds. [alert]: [problem] is new, and a dialog should say it. */
    data class State(val searching: Boolean = false, val problem: Problem? = null, val news: String? = null, val alert: Boolean = false)

    private val manager = context.getSystemService(LocationManager::class.java)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    val allowed get() = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun refused() = fail(Problem.Refused)
    private fun fail(problem: Problem) { _state.value = State(problem = problem, alert = true) }
    /** The dialog was closed. The problem stays. */
    fun alerted() = _state.update { it.copy(alert = false) }

    /** Back from the phone's settings: goes on with what was asked for, once it can. */
    fun resumed() {
        val solved = when (_state.value.problem) {
            Problem.Refused -> allowed
            Problem.PhoneOff -> manager.isLocationEnabled
            else -> false
        }
        if (solved) locate()
    }

    /** Ask for the permission first. */
    fun locate() {
        if (!allowed) return refused()
        if (!manager.isLocationEnabled) return fail(Problem.PhoneOff)
        synchronized(this) { if (_state.value.searching) return; _state.value = State(searching = true) }
        scope.launch {
            val found = runCatching { withTimeoutOrNull(LIMIT) { fused() } }.getOrNull() ?: runCatching { withTimeoutOrNull(LIMIT) { platform() } }.getOrNull()
            if (found == null) return@launch fail(Problem.NotFound)
            // The place counts at once. Its name needs a network and may come later, or never: until then the old name
            // stays if this is still the same town.
            val old = places.saved()
            places.save(found.latitude, found.longitude, old?.takeIf { it.isNear(found) }?.name.orEmpty())
            val naming = async { name(found)?.let { places.rename(found.latitude, found.longitude, it) } }
            withTimeoutOrNull(PATIENCE) { naming.await() }
            val news = locationNews(old?.name, places.saved()?.name.orEmpty())
            _state.value = State(news = news)
            delay(NEWS_TIME)
            _state.update { if (it.news === news) it.copy(news = null) else it }
        }
    }

    private fun Place.isNear(other: Location) = FloatArray(1).also { Location.distanceBetween(latitude, longitude, other.latitude, other.longitude, it) }[0] < SAME_TOWN

    @SuppressLint("MissingPermission")
    private suspend fun fused(): Location? {
        val stop = CancellationTokenSource()
        val request = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY).setMaxUpdateAgeMillis(MAX_AGE).build()
        @OptIn(ExperimentalCoroutinesApi::class)
        return LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, stop.token).await(stop)
    }

    /** For a phone without Google Play services, or when they find nothing. */
    @SuppressLint("MissingPermission")
    private suspend fun platform(): Location? {
        val provider = listOfNotNull(if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { LocationManagerCompat.hasProvider(manager, it) && manager.isProviderEnabled(it) } ?: return null
        return suspendCancellableCoroutine { next ->
            val stop = CancellationSignal()
            next.invokeOnCancellation { stop.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, stop, Executor { it.run() }) { if (next.isActive) next.resume(it) }
        } ?: manager.getLastKnownLocation(provider)
    }

    /** "City, Region". */
    private suspend fun name(place: Location): String? {
        if (!Geocoder.isPresent()) return null
        val address = withTimeoutOrNull(NAME_LIMIT) {
            // Before Android 13 it answers on the thread that asks.
            if (Build.VERSION.SDK_INT < 33) runInterruptible(Dispatchers.IO) {
                @Suppress("DEPRECATION") runCatching { Geocoder(context).getFromLocation(place.latitude, place.longitude, 1)?.firstOrNull() }.getOrNull()
            } else suspendCancellableCoroutine<Address?> { next ->
                Geocoder(context).getFromLocation(place.latitude, place.longitude, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) { if (next.isActive) next.resume(addresses.firstOrNull()) }
                    override fun onError(message: String?) { if (next.isActive) next.resume(null) }
                })
            }
        } ?: return null
        return listOfNotNull(address.locality ?: address.subAdminArea, address.adminArea).distinct().joinToString(", ").ifEmpty { null }
    }

    private companion object {
        const val LIMIT = 15_000L
        const val NAME_LIMIT = 15_000L
        /** How long the search waits for the name before it says that it is done. */
        const val PATIENCE = 4_000L
        const val NEWS_TIME = 10_000L
        const val SAME_TOWN = 10_000f
        const val MAX_AGE = 5 * 60_000L
    }
}

/** What a search found, by the [old] name of the place (null: there was none) and the [new] one (empty: not known). */
internal fun locationNews(old: String?, new: String) = when (new) {
    "" -> "Location updated. Prayer times are for where you are now."
    old -> "You’re still in $new. Prayer times are up to date."
    else -> "Updated to $new."
}
