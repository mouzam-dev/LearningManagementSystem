package com.mujassir.daura.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mujassir.daura.core.data.db.AppScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** One setting: its name, and its value until somebody chooses one. */
class Setting<T : Any> internal constructor(val key: Preferences.Key<T>, val default: T) {
    /** The same setting kept apart for one person (agreed rule A1). [person] is [com.mujassir.daura.core.data.people.Who.person]. */
    @Suppress("UNCHECKED_CAST")
    fun of(person: String): Setting<T> {
        val name = "$person/${key.name}"
        val own = when (default) {
            is Boolean -> booleanPreferencesKey(name)
            is Int -> intPreferencesKey(name)
            is Long -> longPreferencesKey(name)
            is Double -> doublePreferencesKey(name)
            else -> stringPreferencesKey(name)
        }
        return Setting(own as Preferences.Key<T>, default)
    }
}

fun setting(name: String, default: Boolean) = Setting(booleanPreferencesKey(name), default)
fun setting(name: String, default: Int) = Setting(intPreferencesKey(name), default)
fun setting(name: String, default: Long) = Setting(longPreferencesKey(name), default)
fun setting(name: String, default: Double) = Setting(doublePreferencesKey(name), default)
fun setting(name: String, default: String) = Setting(stringPreferencesKey(name), default)

/**
 * The app's settings. Kept in memory, so they can be read at once anywhere, and written to DataStore in order.
 * The file is small and is read once as the app starts, because the theme and the profile decide the first frame.
 */
@Singleton
class AppSettings @Inject constructor(private val store: DataStore<Preferences>, @AppScope scope: CoroutineScope) {
    private val values = MutableStateFlow(runBlocking { store.data.first() })
    private val changes = Channel<(androidx.datastore.preferences.core.MutablePreferences) -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (change in changes) runCatching {
                store.updateData { it.toMutablePreferences().also(change) }
            }
        }
    }

    operator fun <T : Any> get(setting: Setting<T>): T = values.value[setting.key] ?: setting.default
    fun has(setting: Setting<*>): Boolean = setting.key in values.value
    fun <T : Any> flow(setting: Setting<T>): Flow<T> = values.map { it[setting.key] ?: setting.default }.distinctUntilChanged()

    operator fun <T : Any> set(setting: Setting<T>, value: T) = change { it[setting.key] = value }
    fun remove(setting: Setting<*>) = change { it.remove(setting.key) }
    /** Everything kept for one person, when their child is removed. */
    fun removePerson(person: String) = change { all ->
        all.asMap().keys.filter { it.name.startsWith("$person/") }.forEach { all.remove(it) }
    }

    private fun change(edit: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        values.update { it.toMutablePreferences().also(edit) }
        changes.trySend(edit)
    }
}

/** Settings read by more than one module. A module's own settings stay with it. */
object Settings {
    val appearance = setting("appearance", "system")
    val arabicFont = setting("arabic.font", "indopak")
    /** The version whose news were shown last, or that was installed first. */
    val newsSeen = setting("news.seen", "")
    /** Whether the letters a tajweed rule falls on are coloured, reading ayah by ayah. */
    val tajweed = setting("quran.tajweed", false)
    /** Whose colours: `tarteel`, `mushaf` or `qamar`. */
    val tajweedProfile = setting("quran.tajweed.profile", "tarteel")
    val tab = setting("tab", "today")
    /** Of the explanations in Learn Salah: `en`, `ro` or `ur`. */
    val salahLanguage = setting("salah.language", "en")
    /** Of the meanings in Duas, in the same way. */
    val duaLanguage = setting("dua.meaning", "en")
    /** Of the meanings in Hadith. Empty until chosen: then that of the whole app. */
    val hadithLanguage = setting("hadith.meaning", "")

    val placeLat = setting("place.lat", 0.0)
    val placeLng = setting("place.lng", 0.0)
    val placeName = setting("place.name", "")
    val azan = setting("azan", false)
    /** The parent is signed in, and has not agreed to the family's terms yet. The family feature keeps it. */
    val familyConsentMissing = setting("family.consentMissing", false)

    /** Reading Mode follows the user's own reading. */
    val readingMic = setting("quran.readingMic", false)

    // For each person: use `.of(person)`.
    val todayLayout = setting("today.layout", "")
    /** The next prayer card on Today: `small`, `medium` or `big`. */
    val todayPrayerSize = setting("today.prayerSize", "big")
    val lastReader = setting("quran.lastReader", "")
    val flowingSurah = setting("flowing.surah", 1)
    val flowingAyah = setting("flowing.ayah", 1)
    fun mushafPage(kind: String) = setting("mushaf.$kind.page", 0)
    /** The place kept in one mushaf page change, so that Today and widgets can show it: "surah:ayah". */
    val lastPlace = setting("quran.lastPlace", "")
    /** The ayah the microphone heard last in Reading Mode, "surah:ayah"; empty once the page was moved in another way. */
    val heardPlace = setting("quran.heardPlace", "")
    /** The words marked with a long press in Reading Mode, "surah:ayah:word:words", the word counted as the reciters do. The app opens there again when it was closed in Reading Mode. */
    val readingMark = setting("quran.readingMark", "")
    /** Reading Mode is open, or was when the app was closed. */
    val readingOpen = setting("quran.readingOpen", false)
    /** The ayah the recitation was last at, "surah:ayah". Reading has a place of its own. */
    val listenPlace = setting("listen.place", "")

    val qaidaPage = setting("qaida-page", 0)
    val qaidaStarted = setting("qaida-started", false)
    val lastSurah = setting("recite.lastSurah", 0)
}
