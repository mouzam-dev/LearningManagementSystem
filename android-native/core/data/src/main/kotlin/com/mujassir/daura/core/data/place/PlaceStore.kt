package com.mujassir.daura.core.data.place

import android.content.Context
import android.icu.util.TimeZone
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** Where prayer times and the Qibla are worked out for. */
data class Place(
    val latitude: Double, val longitude: Double,
    /** Empty when a real place has no name yet. */
    val name: String,
    /** Not a location, only the main city of the phone's time zone. Good enough for times, not for the Qibla. */
    val isEstimate: Boolean = false,
) {
    val title get() = name.ifEmpty { "Your location" }
}

/**
 * The one place of this phone, for everyone who uses it: the last location found, otherwise an estimate from the time
 * zone, so that nothing has to ask for location. It never leaves the phone.
 */
@Singleton
class PlaceStore @Inject constructor(@ApplicationContext private val context: Context, private val settings: AppSettings, @AppScope scope: CoroutineScope) {
    private val zone = MutableStateFlow(ZoneId.systemDefault().id)

    /** null only until the list of time zones was read, on a phone without a location. */
    val place: StateFlow<Place?> = combine(settings.flow(Settings.placeLat), settings.flow(Settings.placeLng), settings.flow(Settings.placeName), zone) { _, _, _, zone ->
        saved() ?: estimate(zone)
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, saved())

    /** The place as it is now. Reads the time zone again, for a widget or a reminder that runs without the app. */
    suspend fun current(): Place {
        zoneChanged()
        return saved() ?: withContext(Dispatchers.IO) { estimate(zone.value) }
    }

    /** The place found by location, or null. */
    fun saved(): Place? {
        val lat = settings[Settings.placeLat]
        val lng = settings[Settings.placeLng]
        return if (lat == 0.0 && lng == 0.0) null else Place(lat, lng, settings[Settings.placeName])
    }

    /** A new location. The old name goes with the old place, so [name] is empty until the new one is known. */
    fun save(latitude: Double, longitude: Double, name: String = "") {
        settings[Settings.placeName] = name
        settings[Settings.placeLat] = latitude
        settings[Settings.placeLng] = longitude
    }

    /** The name of the place found, if it is still the place. */
    fun rename(latitude: Double, longitude: Double, name: String) {
        if (settings[Settings.placeLat] == latitude && settings[Settings.placeLng] == longitude) settings[Settings.placeName] = name
    }

    fun zoneChanged() { zone.value = ZoneId.systemDefault().id }

    @Volatile private var estimated: Pair<String, Place>? = null

    private fun estimate(zone: String): Place = estimated?.takeIf { it.first == zone }?.second ?: ZonePlaces.find(
        zone, runCatching { context.assets.open("timezones.txt").bufferedReader().use { it.readLines() } }.getOrDefault(emptyList()),
    ) { TimeZone.getCanonicalID(it) ?: it }.also { estimated = zone to it }
}

/** The main city of each time zone, from `timezones.txt`: "Asia/Karachi 24.87 67.05". */
internal object ZonePlaces {
    /** [canonical] gives one name for all names of a zone: Android may still say Asia/Calcutta where the list has Asia/Kolkata. */
    fun find(zone: String, lines: List<String>, canonical: (String) -> String): Place {
        fun read(line: String): Place? {
            val parts = line.split(' ')
            return if (parts.size == 3) Place(parts[1].toDoubleOrNull() ?: return null, parts[2].toDoubleOrNull() ?: return null, city(parts[0]), isEstimate = true) else null
        }
        lines.firstOrNull { it.substringBefore(' ') == zone }?.let(::read)?.let { return it }
        val same = canonical(zone)
        lines.firstOrNull { canonical(it.substringBefore(' ')) == same }?.let(::read)?.let { return it }
        // Unknown: the time zone's own meridian, at Makkah's latitude.
        val offset = runCatching { ZoneId.of(zone).rules.getOffset(Instant.now()).totalSeconds }.getOrDefault(0) / 3600.0
        return Place(21.42, offset * 15, city(zone), isEstimate = true)
    }

    private fun city(zone: String) = zone.substringAfterLast('/').replace('_', ' ')
}
