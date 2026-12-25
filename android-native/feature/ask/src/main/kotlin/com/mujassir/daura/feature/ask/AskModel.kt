package com.mujassir.daura.feature.ask

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.ListenSettings
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.hadith.HadithEntry
import com.mujassir.daura.core.content.hadith.HadithLibrary
import com.mujassir.daura.core.content.prayer.PrayerBooks
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.Translation
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.data.settings.setting
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Module
@InstallIn(SingletonComponent::class)
internal interface AskModule { @Binds fun ear(ear: PhoneEar): SpeechEar }

/** Whether questions may be sent to the AI. Asked once, before the first question. */
enum class AskPermission(val key: String) {
    NotAsked("notAsked"), Allowed("allowed"), Declined("declined");
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: NotAsked }
}

/**
 * Ask AI: a question in someone's own words, and the places in Daura that cover it. The AI names the places and writes nothing.
 * A child's view searches by words only, in what a parent chose for them.
 */
@HiltViewModel
class AskModel @Inject constructor(
    private val service: AskService, val voice: AskVoice, private val quran: QuranContent, private val books: PrayerBooks, private val arabic: ArabicContent,
    private val translations: TranslationTexts, private val people: People, private val settings: AppSettings,
    val hadith: HadithLibrary, private val support: SupportLanguages,
) : ViewModel() {
    enum class Note { NotFound, Unreachable, Limit, ByWords, Broad, Count }
    data class State(
        /** Empty before a question. */
        val asked: String = "", val places: List<AskPlace> = emptyList(), val note: Note? = null, val isSearching: Boolean = false,
        /** Show More: whether there are more places, whether they are on their way, and why they did not come. */
        val hasMore: Boolean = false, val isAdding: Boolean = false, val trouble: String? = null,
        /** The next question can follow up on this one. */
        val canFollowUp: Boolean = false, val library: AskLibrary? = null,
        /** From the six books on this phone, apart from the other places. */
        val hadith: List<HadithEntry> = emptyList(), val isFindingHadith: Boolean = false,
    ) {
        val isEmpty get() = places.isEmpty() && hadith.isEmpty()
        /** Someone who asks for a hadith sees those first. */
        val wantsHadith get() = HADITH.any { asked.contains(it, ignoreCase = true) }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    val isChild: StateFlow<Boolean> = people.who.map { it.isChildView }.stateIn(viewModelScope, SharingStarted.Eagerly, people.who.value.isChildView)
    val permission = settings.flow(PERMISSION).map(AskPermission::of).stateIn(viewModelScope, SharingStarted.Eagerly, AskPermission.of(settings[PERMISSION]))
    val language = settings.flow(LANGUAGE).map(AskVoice.Language::of).stateIn(viewModelScope, SharingStarted.Eagerly, AskVoice.Language.of(settings[LANGUAGE]))
    val salahLanguage = settings.flow(Settings.salahLanguage).stateIn(viewModelScope, SharingStarted.Eagerly, settings[Settings.salahLanguage])
    /** Of the meanings of the hadith. */
    val hadithLanguage = settings.flow(Settings.hadithLanguage).map(::hadithLanguage).stateIn(viewModelScope, SharingStarted.Eagerly, hadithLanguage(settings[Settings.hadithLanguage]))
    private fun hadithLanguage(key: String) = SalahLanguage.of(key.ifEmpty { support.now.key })
    val translation = settings.flow(ListenSettings.translation).map(::translation).stateIn(viewModelScope, SharingStarted.Eagerly, translation(settings[ListenSettings.translation]))
    private fun translation(id: Int) = Translation.find(id) ?: Translation.offered.first()
    val hasService get() = service.exists

    private var loading: Deferred<AskLibrary>? = null
    private var job: Job? = null
    /** The questions the AI may be told about, so that a follow-up makes sense. Kept only while the screen is open. */
    private var talk = emptyList<AskService.Turn>()
    /** What came before the question on screen. */
    private var earlier = emptyList<AskService.Turn>()

    init {
        load()
        // Books that are here already are opened; they are only downloaded when someone asks for them.
        if (!people.who.value.isChildView && hadith.isDownloaded) hadith.prepare()
    }

    private fun load(): Deferred<AskLibrary> = loading ?: viewModelScope.async(Dispatchers.Default) {
        val course = arabic.course()
        val lessons = course.units.associate { it.id to arabic.lessons(it.id) }
        AskLibrary(quran.text(), books.duas(), books.salah(), course) { lessons.getValue(it) }.also { library -> _state.update { it.copy(library = library) } }
    }.also { loading = it }

    fun allow(on: Boolean) {
        settings[PERMISSION] = (if (on) AskPermission.Allowed else AskPermission.Declined).key
        // What is on screen came from the AI.
        if (!on) clear()
    }
    /** Never in a child's view: the phone's speech recognition may send the sound to Google. */
    fun speak(language: AskVoice.Language = this.language.value) {
        if (people.who.value.isChildView) return
        settings[LANGUAGE] = language.key
        voice.start(language)
    }

    fun clear() {
        job?.cancel()
        voice.stop()
        talk = emptyList()
        earlier = emptyList()
        _state.update { State(library = it.library) }
    }

    /** [ai]: it was allowed. */
    fun search(question: String, ai: Boolean = permission.value == AskPermission.Allowed) {
        job?.cancel()
        val who = people.who.value
        val usesAi = ai && hasService && !who.isChildView
        // Nothing asked without the AI is told to it later.
        if (!usesAi) talk = emptyList()
        earlier = talk.takeLast(2)
        _state.update { State(question, isSearching = true, canFollowUp = talk.isNotEmpty(), library = it.library) }
        job = viewModelScope.launch {
            val library = load().await()
            val parts = parts(who)
            val books = hadith.takeIf { !who.isChildView }
            // "Bukhari 52" is known for certain.
            if (books != null && withContext(Dispatchers.IO) { books.isNamed(question) }) {
                val named = books.suggest(emptyList(), question)
                _state.update { it.copy(hadith = named) }
                return@launch show(emptyList(), null)
            }
            val exact = if (AskLibrary.Part.Quran in parts) withContext(Dispatchers.Default) { library.exact(question) } else emptyList()
            if (exact.isNotEmpty()) {
                if (usesAi) remember(question, exact)
                return@launch show(exact, null)
            }
            val why = if (!usesAi) Note.ByWords else try {
                val answer = service.ask(question, earlier, hadith = books?.state?.value?.canSearch == true)
                val places = library.known(answer.places)
                if (places.isNotEmpty()) remember(question, places)
                val words = answer.words.takeIf { books != null }.orEmpty()
                _state.update { it.copy(isFindingHadith = words.isNotEmpty()) }
                show(places, if (answer.count) Note.Count else if (places.isNotEmpty()) null else if (answer.broad) Note.Broad else Note.NotFound, answer.more)
                if (books != null && words.isNotEmpty()) findHadith(question, words, books, places)
                return@launch
            } catch (_: AskLimit) { Note.Limit } catch (_: IOException) { Note.Unreachable }

            // By words: what is on the phone at once, then ayat whose translation has them, which Daura's server knows.
            val found = withContext(Dispatchers.Default) { library.find(question, parts) }
            val named = books?.suggest(listOf(hadithSubject(question)), question, 5).orEmpty()
            _state.update { it.copy(hadith = named) }
            if (found.isNotEmpty() || named.isNotEmpty()) show(found, why)
            val more = translated(question, who, library).filter { it !in found }
            show(found + more, if (found.isEmpty() && more.isEmpty() && named.isEmpty() && why == Note.ByWords) Note.NotFound else why)
        }
    }

    /** The phone searches its books with the AI's words, and the AI chooses among what was found. It cannot name any other. */
    private suspend fun findHadith(question: String, words: List<String>, books: HadithLibrary, places: List<AskPlace>) {
        val found = books.suggest(words, question)
        val chosen = if (found.isEmpty()) found else try {
            service.choose(found.map { AskService.Piece(it.place, it.piece(words)) }, question, earlier).mapNotNull { id -> found.firstOrNull { it.place == id } }
        } catch (_: IOException) {
            // Not chosen by the AI: the best by words.
            found.take(3)
        }
        if (chosen.isNotEmpty()) talk = earlier + AskService.Turn(question, places.map { it.id } + chosen.map { it.place })
        // With hadith to show, nothing else being found is no reason to be sorry.
        _state.update { it.copy(hadith = chosen, isFindingHadith = false, canFollowUp = talk.isNotEmpty(), note = if (chosen.isNotEmpty() && (it.note == Note.NotFound || it.note == Note.Broad)) null else it.note) }
    }

    /** The next places for the question on screen. */
    fun addMore() {
        val now = _state.value
        val library = now.library
        if (!now.hasMore || now.isAdding || now.isFindingHadith || library == null) return
        _state.update { it.copy(isAdding = true, trouble = null) }
        job = viewModelScope.launch {
            try {
                val answer = service.ask(now.asked, earlier, now.places)
                val new = library.known(answer.places, now.places)
                val all = now.places + new
                if (talk.isNotEmpty()) talk = talk.dropLast(1) + AskService.Turn(now.asked, (_state.value.hadith.map { it.place } + all.map { it.id }).take(AskService.MOST))
                _state.update { it.copy(places = all, hasMore = answer.more && new.isNotEmpty() && all.size < AskService.MOST, isAdding = false, trouble = if (new.isEmpty()) "No more places were found." else null) }
            } catch (_: AskLimit) {
                _state.update { it.copy(hasMore = false, isAdding = false, trouble = "You have reached today's limit for Ask AI. Please try again tomorrow.") }
            } catch (_: IOException) {
                _state.update { it.copy(isAdding = false, trouble = "Ask AI could not be reached. Please try again in a little while.") }
            }
        }
    }

    private fun remember(question: String, places: List<AskPlace>) { talk = earlier + AskService.Turn(question, places.map { it.id }) }
    private fun show(places: List<AskPlace>, note: Note?, more: Boolean = false) =
        _state.update { it.copy(places = places, note = note, isSearching = false, hasMore = more && places.isNotEmpty(), canFollowUp = talk.isNotEmpty()) }

    private suspend fun translated(question: String, who: Who, library: AskLibrary): List<AskPlace> {
        val subject = AskLibrary.subject(question)
        if (who.isChildView || subject.length < 2) return emptyList()
        return try { library.known(service.translated(subject).take(5)) } catch (_: IOException) { emptyList() }
    }

    /** An ayah in the chosen translation: kept on this phone, or fetched once for each surah. */
    suspend fun meaning(place: AskPlace.Ayah, translation: Translation): String? =
        try { translations.surah(place.surah, translation.id).getOrNull(place.ayah - 1) } catch (_: IOException) { null }

    override fun onCleared() = voice.stop()

    companion object {
        private val PERMISSION = setting("ask.permission", "notAsked")
        private val LANGUAGE = setting("ask.language", "english")

        private val HADITH = listOf("hadith", "hadees", "hadis", "ahadith", "حديث", "حدیث", "احادیث", "أحاديث")
        /** The subject to look for in the hadith books, where hardly any text has the word "hadith" itself. */
        internal fun hadithSubject(question: String) = AskLibrary.subject(question).split(' ').filter { word -> HADITH.none { word.contains(it, ignoreCase = true) } }.joinToString(" ")

        /** What may be searched: a child only finds what is in the places chosen for them. */
        fun parts(who: Who): Set<AskLibrary.Part> = if (!who.isChildView) AskLibrary.Part.entries.toSet() else buildSet {
            if (Stage.Qaida in who.places) add(AskLibrary.Part.Qaida)
            if (Stage.Nazra in who.places || Stage.Hifz in who.places) add(AskLibrary.Part.Quran)
        }
    }
}
