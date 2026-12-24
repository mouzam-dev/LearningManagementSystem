package com.mujassir.daura.feature.prayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.prayer.SalahBook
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

/** What is shown of the prayer book. */
internal data class SalahOptions(val language: SalahLanguage = SalahLanguage.English, val pronunciation: Boolean = true, val pictures: Boolean = true, val notes: Boolean = true)

/** What every screen of Learn Salah needs. The settings' names are the iPhone app's. */
@HiltViewModel
class SalahModel @Inject constructor(internal val books: Books, private val settings: AppSettings, private val support: SupportLanguages) : ViewModel() {
    private val _book = MutableStateFlow(books.texts.salahNow)
    val book: StateFlow<SalahBook?> = _book

    private fun options() = SalahOptions(SalahLanguage.of(settings[Settings.salahLanguage]), settings[PRONUNCIATION], settings[PICTURES], settings[NOTES])
    internal val options: StateFlow<SalahOptions> = combine(settings.flow(Settings.salahLanguage), settings.flow(PRONUNCIATION), settings.flow(PICTURES), settings.flow(NOTES)) { language, pronunciation, pictures, notes ->
        SalahOptions(SalahLanguage.of(language), pronunciation, pictures, notes)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, options())
    val read: StateFlow<SalahRead> = settings.flow(READ).map(SalahRead::of).stateIn(viewModelScope, SharingStarted.Eagerly, SalahRead.of(settings[READ]))
    /** The lesson opened last. */
    val last: StateFlow<String> = settings.flow(LAST).stateIn(viewModelScope, SharingStarted.Eagerly, settings[LAST])

    init { viewModelScope.launch { _book.value = books.texts.salah() } }

    internal fun choose(options: SalahOptions) {
        if (options.language.key != settings[Settings.salahLanguage]) support.chose(options.language.key)
        settings[Settings.salahLanguage] = options.language.key
        settings[PRONUNCIATION] = options.pronunciation
        settings[PICTURES] = options.pictures
        settings[NOTES] = options.notes
    }
    fun mark(lessons: Collection<String>, isRead: Boolean) { settings[READ] = SalahRead.of(settings[READ]).with(lessons, isRead).toString() }
    fun opened(lesson: String) { settings[LAST] = lesson }
    fun startAgain() { settings[READ] = ""; settings[LAST] = "" }

    private companion object {
        val PRONUNCIATION = setting("salah.pronunciation", true)
        val PICTURES = setting("salah.pictures", true)
        val NOTES = setting("salah.notes", true)
        val LAST = setting("salah.lesson", "")
        val READ = setting("salah.lessons", "")
    }
}
