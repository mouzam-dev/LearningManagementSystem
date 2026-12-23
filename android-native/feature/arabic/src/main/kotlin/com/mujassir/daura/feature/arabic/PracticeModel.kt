package com.mujassir.daura.feature.arabic

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.audio.mic.Microphone
import com.mujassir.daura.core.audio.mic.PhoneEnd
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.recitemodel.RecitationChecker
import com.mujassir.daura.recitemodel.ReciteModel
import com.mujassir.daura.reciteengine.SaidWord
import com.mujassir.daura.reciteengine.judge
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app says each of the learner's lines once before it listens. */
internal val PLAY_FIRST = setting("arabic.practice.playFirst", false)
internal val CHECK_WORDS = setting("arabic.practice.check", true)

/** The phone's own player, microphone and speech checker. Not shared: each practice has a microphone of its own. */
internal class PhonePracticeStage @Inject constructor(
    @ApplicationContext context: Context, private val player: ArabicPlayer, private val recitation: RecitationPlayer, val microphone: Microphone,
    private val checker: RecitationChecker, private val model: ReciteModel, private val settings: AppSettings,
) : PracticeStage {
    private val audio = context.getSystemService(AudioManager::class.java)
    /** Held from the first line to the last, or music from another app would come back between two lines. */
    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        // The player and the microphone, which take turns, notice a call themselves.
        .setOnAudioFocusChangeListener {}.build()

    override val mayListen get() = microphone.isAllowed
    override val checks get() = settings[CHECK_WORDS] && model.state.value.ready
    override val playsFirst get() = settings[PLAY_FIRST]
    override suspend fun say(item: ArabicPlayer.Item) = player.playToEnd(item)
    override fun hush() = player.stop()
    override suspend fun listen(end: PhoneEnd?, onSound: (ShortArray) -> Unit) = microphone.start(end = end) { sound, _ -> onSound(sound) }
    override fun stopListening() = microphone.stop()

    override suspend fun check(sound: FloatArray, words: List<String>): List<SaidWord?>? = try {
        val heard = checker.listen(sound)
        if (heard.isEmpty) null else withContext(Dispatchers.Default) { heard.judge(words) }
    } catch (reason: CancellationException) {
        throw reason
    } catch (_: Exception) {
        null // practice goes on without the colours
    }

    suspend fun open() {
        recitation.pause()
        audio.requestAudioFocus(quiet)
        // Loads the model, so that the first line does not wait for it.
        if (checks) try { checker.prepare() } catch (reason: CancellationException) { throw reason } catch (_: Exception) {}
    }

    fun close() { audio.abandonAudioFocusRequest(quiet) }
}

/** A practice stays when the phone is turned. */
@HiltViewModel
internal class PracticeModel @Inject constructor(saved: SavedStateHandle, private val content: ArabicContent, private val stage: PhonePracticeStage) : ViewModel() {
    private val place = ArabicPlace(saved["unit"] ?: "", saved["lesson"] ?: 1)
    private val way = PracticeWay.entries.firstOrNull { it.name == saved.get<String>("way") } ?: PracticeWay.Myself
    val title = "Lesson ${place.lesson}"
    private val _practice = MutableStateFlow<Practice?>(null)
    val mayListen get() = stage.mayListen
    /** The system's question about the microphone was shown. */
    var asked = false
    /** null while the lesson is read. */
    val practice: StateFlow<Practice?> = _practice

    init {
        viewModelScope.launch {
            val lines = content.lesson(place)?.dialogue.orEmpty()
            if (lines.isNotEmpty()) _practice.value = Practice(way, items(place, lines, "d"), stage, viewModelScope)
        }
        viewModelScope.launch { stage.microphone.trouble.collect { _practice.value?.pause() } }
        viewModelScope.launch { stage.open() }
    }

    override fun onCleared() {
        _practice.value?.close()
        stage.close()
    }
}
