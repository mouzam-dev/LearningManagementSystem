package com.mujassir.daura.feature.prayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.content.prayer.DuaVoice
import com.mujassir.daura.core.content.prayer.LearnDuas
import com.mujassir.daura.core.content.prayer.PrayerBooks
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.prayer.SalahRead
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.data.settings.setting
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class DuaOptions(val language: SalahLanguage, val pronunciation: Boolean, val voice: DuaVoice, /** For the duas from the Qur'an, the same as in Learn Arabic. */ val reciter: Int)

/** What every screen of Duas needs. */
@HiltViewModel
class LearnDuaModel @Inject constructor(books: PrayerBooks, val player: ArabicPlayer, private val settings: AppSettings, private val support: SupportLanguages) : ViewModel() {
    private val _duas = MutableStateFlow(books.learnDuasNow)
    val duas: StateFlow<LearnDuas?> = _duas

    private fun options() = DuaOptions(SalahLanguage.of(settings[Settings.duaLanguage]), settings[PRONUNCIATION], DuaVoice.of(settings[VOICE]), settings[ArabicPlayer.RECITER])
    internal val options: StateFlow<DuaOptions> = combine(settings.flow(Settings.duaLanguage), settings.flow(PRONUNCIATION), settings.flow(VOICE), settings.flow(ArabicPlayer.RECITER)) { language, pronunciation, voice, reciter ->
        DuaOptions(SalahLanguage.of(language), pronunciation, DuaVoice.of(voice), reciter)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, options())
    val read: StateFlow<SalahRead> = settings.flow(READ).map(SalahRead::of).stateIn(viewModelScope, SharingStarted.Eagerly, SalahRead.of(settings[READ]))
    /** The dua opened last. */
    val last: StateFlow<String> = settings.flow(LAST).stateIn(viewModelScope, SharingStarted.Eagerly, settings[LAST])

    init { viewModelScope.launch { _duas.value = books.learnDuas() } }

    fun choose(language: SalahLanguage) { settings[Settings.duaLanguage] = language.key; support.chose(language.key) }
    fun pronunciation(on: Boolean) { settings[PRONUNCIATION] = on }
    fun choose(voice: DuaVoice) { player.stop(); settings[VOICE] = voice.key }
    fun choose(reciter: Reciter) { player.stop(); settings[ArabicPlayer.RECITER] = reciter.id }

    fun mark(duas: Collection<String>, isRead: Boolean) { settings[READ] = SalahRead.of(settings[READ]).with(duas, isRead).toString() }
    fun opened(dua: String) { settings[LAST] = dua }
    fun startAgain() { settings[READ] = ""; settings[LAST] = "" }

    private companion object {
        val PRONUNCIATION = setting("dua.pronunciation", true)
        val VOICE = setting("dua.voice", "hamdan")
        val LAST = setting("dua.last", "")
        val READ = setting("dua.read", "")
    }
}
