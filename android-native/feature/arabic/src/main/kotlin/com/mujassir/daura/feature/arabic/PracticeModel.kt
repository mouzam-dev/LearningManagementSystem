package com.mujassir.daura.feature.arabic

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.WordAudio
import com.mujassir.daura.core.audio.arabic.ArabicClips
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.audio.mic.Microphone
import com.mujassir.daura.core.audio.mic.PhoneEnd
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicWords
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.core.media.SoundFiles
import com.mujassir.daura.recitemodel.RecitationChecker
import com.mujassir.daura.recitemodel.ReciteModel
import com.mujassir.daura.reciteengine.Listening
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** The app says each of the learner's lines once before it listens. */
internal val PLAY_FIRST = setting("arabic.practice.playFirst", false)
internal val CHECK_WORDS = setting("arabic.practice.check", true)

/** The phone's own player, microphone and speech checker. Not shared: each practice has a microphone of its own. */
internal class PhonePracticeStage @Inject constructor(
    @ApplicationContext context: Context, private val player: ArabicPlayer, private val recitation: RecitationPlayer, private val microphone: Microphone,
    private val checker: RecitationChecker, private val model: ReciteModel, private val settings: AppSettings,
) : PracticeStage {
    private val audio = context.getSystemService(AudioManager::class.java)
    /** The learner speaks: the microphone does not notice a call by itself while the app's own player may use the sound. */
    private var isTurn = false
    private val _calls = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Something else took the sound, or the microphone failed. */
    val trouble: Flow<Any> = merge(_calls, microphone.trouble)
    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        // While the app speaks, its player has the sound and notices a call itself.
        .setOnAudioFocusChangeListener { if (it < 0 && it != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && isTurn) _calls.tryEmit(Unit) }.build()

    override val mayListen get() = microphone.isAllowed
    override val hasModel get() = model.state.value.ready
    override val colours get() = settings[CHECK_WORDS] && hasModel
    override val playsFirst get() = settings[PLAY_FIRST]
    override suspend fun say(item: ArabicPlayer.Item): Boolean { isTurn = false; return player.playToEnd(item) }
    override fun hush() { isTurn = false; player.stop() }
    override suspend fun open(onSound: (ShortArray, Long) -> Unit) = microphone.start(takeSound = false, onSound = onSound)
    override fun close() = microphone.stop()
    override fun now() = System.nanoTime()

    override fun turn(end: PhoneEnd?): Boolean {
        if (end != null) microphone.turnTo(end)
        // Held from line to line, or music from another app would come back between two of them.
        return (audio.requestAudioFocus(quiet) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED).also { isTurn = it }
    }

    override suspend fun hear(sound: FloatArray): Listening? = try { checker.listen(sound) } catch (reason: CancellationException) { throw reason } catch (_: Exception) { null }

    suspend fun prepare() {
        recitation.pause()
        audio.requestAudioFocus(quiet)
        // Loads the model, so that the first line does not wait for it.
        if (hasModel) try { checker.prepare() } catch (reason: CancellationException) { throw reason } catch (_: Exception) {}
    }

    fun finish() { isTurn = false; audio.abandonAudioFocusRequest(quiet) }
}

/** A practice stays when the phone is turned. */
@HiltViewModel
internal class PracticeModel @Inject constructor(saved: SavedStateHandle, private val content: ArabicContent, private val stage: PhonePracticeStage, private val quran: QuranContent,
    private val audio: WordAudio, private val clips: ArabicClips, @ApplicationContext private val context: Context,
) : ViewModel(), VoiceSource {
    private val place = ArabicPlace(saved["unit"] ?: "", saved["lesson"] ?: 1)
    private val way = PracticeWay.entries.firstOrNull { it.name == saved.get<String>("way") } ?: PracticeWay.Myself
    val title = "Lesson ${place.lesson}"
    private val _practice = MutableStateFlow<Practice?>(null)
    val mayListen get() = stage.mayListen
    /** The system's question about the microphone was shown. */
    var asked = false
    /** null while the lesson is read. */
    val practice: StateFlow<Practice?> = _practice

    /** The words and lines to hear at the end. */
    val voices = WordVoices(this, File(context.cacheDir, "practice"), viewModelScope)
    private var position = ""
    private var topic: ArabicWords? = null

    /** How the practice went, by now. */
    fun report(practice: Practice): DialogueReport = practice.state.value.let { state ->
        DialogueReport(title, position, topic, state.seconds, practice.way.isShared, practice.items.mapIndexed { index, item ->
            DialogueReport.Line(index, item.line, practice.way.roles.speaker(item.line), state.said[index], state.voices[index])
        })
    }

    override suspend fun hear(sound: FloatArray) = stage.hear(sound)
    override suspend fun clip(line: ArabicLine): FloatArray? = try { line.audio?.let { SoundFiles.read(context, clips.fetch(it), to = 27.0) } } catch (_: IOException) { null }
    override suspend fun recited(place: Int, line: ArabicLine): File? = quran.text().recited(place, line)?.let { audio.clear(it.surah, it.ayah, it.number) }
    override suspend fun play(file: File) = audio.play(file)

    init {
        viewModelScope.launch {
            val course = content.course()
            position = position(place, course)
            topic = course.lesson(place)?.title
            val lines = content.lesson(place)?.dialogue.orEmpty()
            if (lines.isNotEmpty()) _practice.value = Practice(way, items(place, lines, "d"), stage, viewModelScope)
        }
        viewModelScope.launch { stage.trouble.collect { _practice.value?.pause() } }
        viewModelScope.launch { stage.prepare() }
    }

    override fun onCleared() {
        _practice.value?.close()
        voices.clear()
        stage.finish()
    }
}
