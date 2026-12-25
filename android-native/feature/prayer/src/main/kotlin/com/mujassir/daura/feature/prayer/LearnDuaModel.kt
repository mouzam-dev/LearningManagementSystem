package com.mujassir.daura.feature.prayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.content.hadith.HadithLibrary
import com.mujassir.daura.core.content.prayer.DuaVoice
import com.mujassir.daura.core.content.prayer.LearnBook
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
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class DuaOptions(val language: SalahLanguage, val pronunciation: Boolean, val voice: DuaVoice, /** For the duas from the Qur'an, the same as in Learn Arabic. */ val reciter: Int)

@HiltViewModel
class LearnDuaModel @Inject constructor(books: PrayerBooks, player: ArabicPlayer, settings: AppSettings, support: SupportLanguages) : LearnBookModel(LearnBook.Duas, books, player, settings, support)

@HiltViewModel
class LearnHadithModel @Inject constructor(books: PrayerBooks, player: ArabicPlayer, settings: AppSettings, support: SupportLanguages, library: HadithLibrary) : LearnBookModel(LearnBook.Hadith, books, player, settings, support, library)

/** What every screen of Duas and of Hadith needs. */
abstract class LearnBookModel(val book: LearnBook, books: PrayerBooks, val player: ArabicPlayer, private val settings: AppSettings, private val support: SupportLanguages, /** The six books, for Hadith. */ val library: HadithLibrary? = null) : ViewModel() {
    private val meaning = if (book == LearnBook.Duas) Settings.duaLanguage else Settings.hadithLanguage
    private val spoken = setting("${book.key}.pronunciation", false)
    private val speaker = setting("${book.key}.voice", "hamdan")
    private val opened = setting("${book.key}.last", "")
    private val seen = setting("${book.key}.read", "")
    /** When the green card was closed, in milliseconds. 0 when it never was. */
    private val closed = setting("${book.key}.coverClosed", 0L)
    private fun language(key: String) = SalahLanguage.of(key.ifEmpty { support.now.key })

    private val _duas = MutableStateFlow(books.learnNow(book))
    val duas: StateFlow<LearnDuas?> = _duas

    private fun options() = DuaOptions(language(settings[meaning]), settings[spoken], DuaVoice.of(settings[speaker]), settings[ArabicPlayer.RECITER])
    internal val options: StateFlow<DuaOptions> = combine(settings.flow(meaning), settings.flow(spoken), settings.flow(speaker), settings.flow(ArabicPlayer.RECITER)) { key, pronunciation, voice, reciter ->
        DuaOptions(language(key), pronunciation, DuaVoice.of(voice), reciter)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, options())
    val read: StateFlow<SalahRead> = settings.flow(seen).map(SalahRead::of).stateIn(viewModelScope, SharingStarted.Eagerly, SalahRead.of(settings[seen]))
    /** The dua opened last. */
    val last: StateFlow<String> = settings.flow(opened).stateIn(viewModelScope, SharingStarted.Eagerly, settings[opened])

    /** A closed card comes back after five days. Either way from now, so that a changed clock cannot hide it for longer. */
    private fun isShown(closed: Long) = abs(System.currentTimeMillis() - closed) >= 5 * 24 * 60 * 60 * 1000L
    val showsCover: StateFlow<Boolean> = settings.flow(closed).map(::isShown).stateIn(viewModelScope, SharingStarted.Eagerly, isShown(settings[closed]))

    init { viewModelScope.launch { _duas.value = books.learn(book) } }

    fun choose(language: SalahLanguage) { settings[meaning] = language.key; support.chose(language.key) }
    fun pronunciation(on: Boolean) { settings[spoken] = on }
    fun choose(voice: DuaVoice) { player.stop(); settings[speaker] = voice.key }
    fun choose(reciter: Reciter) { player.stop(); settings[ArabicPlayer.RECITER] = reciter.id }

    fun mark(duas: Collection<String>, isRead: Boolean) { settings[seen] = SalahRead.of(settings[seen]).with(duas, isRead).toString() }
    fun open(dua: String) { settings[opened] = dua }
    fun closeCover() { settings[closed] = System.currentTimeMillis() }
    fun startAgain() { settings[seen] = ""; settings[opened] = "" }
}
