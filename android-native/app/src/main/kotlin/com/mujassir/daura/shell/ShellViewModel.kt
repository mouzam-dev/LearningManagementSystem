package com.mujassir.daura.shell

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.ParentCheck
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Profile
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.design.Links
import com.mujassir.daura.core.design.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Something to open: a tab, and a screen on top of it. */
data class Place(val tab: Tab, val route: Any? = null)

@HiltViewModel
class ShellViewModel @Inject constructor(
    private val saved: SavedStateHandle, val people: People, val messages: AppMessages, private val settings: AppSettings, private val check: ParentCheck, val support: SupportLanguages,
) : ViewModel() {
    val ready = people.ready
    val who = people.who
    val fontNow get() = settings[Settings.arabicFont]
    val font = settings.flow(Settings.arabicFont)

    /** What a link asked for. The shell opens it once somebody is chosen, and clears it. */
    private val _asked = MutableStateFlow<Place?>(null)
    val asked: StateFlow<Place?> = _asked
    fun opened() { _asked.value = null }
    fun openSettings() { support.answered(); _asked.value = Place(Tab.Settings) }

    var tab: Tab
        get() = Tab.entries.firstOrNull { it.key == saved.get<String>("tab") } ?: Tab.Today
        set(value) { saved["tab"] = value.key }

    init {
        viewModelScope.launch {
            people.ready.first { it }
            // Android stopped the app and brings the same task back.
            people.restore(uuidOrNull(saved.get<String>("child")))
            people.who.collect { saved["child"] = (it.profile as? Profile.OfChild)?.id?.toString() }
        }
        viewModelScope.launch { messages.forParent.collect { if (it != null) forParent(it) } }
    }

    /** A `daura://` link. Unknown ones are ignored. */
    fun open(link: String) {
        val place = place(link)
        if (place != null) _asked.value = place
        else if (host(link) == "pair" || host(link) == "result") messages.openForParent(link)
    }

    private fun host(link: String) = link.takeIf { it.startsWith("${Links.SCHEME}://") }?.substringAfter("://")?.substringBefore('?')?.trimEnd('/')
    private fun query(link: String, name: String) =
        link.substringAfter('?', "").split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.let(android.net.Uri::decode)

    private fun place(link: String): Place? = when (host(link)) {
        "today" -> Place(Tab.Today)
        "quran" -> Place(Tab.Quran)
        "learn" -> Place(Tab.Learn)
        "qaida" -> Place(Tab.Learn, Routes.Qaida())
        "nazra" -> Place(Tab.Learn, Routes.Nazra())
        "hifz" -> Place(Tab.Learn, Routes.Hifz())
        "ask" -> Place(Tab.Ask)
        // Prayer times open from Today.
        "prayer" -> Place(Tab.Today, Routes.Prayer)
        "tracker" -> Place(Tab.Today, Routes.Tracker)
        "qibla" -> Place(Tab.Today, Routes.Qibla)
        else -> null
    }

    /** A pairing link or a tapped result is for the parent: at once in Myself, after the check in a child's profile. */
    private suspend fun forParent(link: String) {
        people.ready.first { it }
        val somebody = people.who.first { !it.isChoosing }
        if (somebody.isOn && !somebody.isMyself) {
            // Chosen on the profile screen while the link waited, or opened behind the parent's check now.
            if (waited || !check.ask()) { waited = false; messages.handled(); return }
            people.openMyself()
        }
        waited = false
        messages.handled()
        when (host(link)) {
            "pair" -> if (somebody.role == FamilyRole.None && BuildConfig.FAMILY_API_URL.isNotEmpty()) _asked.value = Place(Tab.Settings, Routes.Pair(query(link, "code").orEmpty()))
            "result" -> {
                val lesson = query(link, "lesson") ?: return
                _asked.value = Place(Tab.Learn, Routes.FinishedLesson(query(link, "kind") ?: "qaida", lesson, query(link, "attempt")))
            }
        }
    }

    private var waited = false
    /** The profile screen is showing: what is for the parent waits for Myself. */
    fun choosing() { waited = messages.forParent.value != null }
}
