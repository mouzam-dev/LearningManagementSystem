package com.mujassir.daura.core.audio.arabic

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** How a sound ended. */
enum class Heard { Whole, /** It could not be played: something else may be tried. */ Failed, /** A call, unplugged headphones or another sound. */ Interrupted }

/** The phone's own Arabic voice, for a clip that cannot be fetched. **It must never read the Qur'an.** */
interface ArabicVoice {
    suspend fun speak(text: String): Heard
    fun stop()
}

internal class PhoneArabicVoice @Inject constructor(@ApplicationContext private val context: Context) : ArabicVoice {
    private var engine: TextToSpeech? = null
    private var opened: CompletableDeferred<Boolean>? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    /** What is being said: an earlier one may report its end late. */
    @Volatile private var saying: Pair<String, CompletableDeferred<Heard>>? = null
    private var count = 0

    private suspend fun ready(): TextToSpeech? {
        val answer = opened ?: CompletableDeferred<Boolean>().also { answer ->
            opened = answer
            engine = TextToSpeech(context) { answer.complete(it == TextToSpeech.SUCCESS) }
        }
        val works = withTimeoutOrNull(5_000) { answer.await() } == true
        val engine = engine
        if (!works || engine == null || engine.setLanguage(Locale.forLanguageTag("ar")) < TextToSpeech.LANG_AVAILABLE) {
            // Somebody may install a voice meanwhile: look again next time.
            engine?.shutdown()
            this.engine = null
            opened = null
            return null
        }
        engine.setSpeechRate(0.8f)
        engine.setAudioAttributes(ATTRIBUTES)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = end(id, Heard.Whole)
            override fun onStop(id: String?, interrupted: Boolean) = end(id, Heard.Interrupted)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = end(id, Heard.Failed)
        })
        return engine
    }

    private fun end(id: String?, how: Heard) { saying?.takeIf { it.first == id }?.second?.complete(how) }

    override suspend fun speak(text: String): Heard {
        val engine = ready() ?: return Heard.Failed
        val id = "arabic-${++count}"
        val done = CompletableDeferred<Heard>()
        saying = id to done
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(ATTRIBUTES)
            .setOnAudioFocusChangeListener { if (it < 0) done.complete(Heard.Interrupted) }.build()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return Heard.Interrupted
        val unplugged = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { done.complete(Heard.Interrupted) } }
        ContextCompat.registerReceiver(context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        return try {
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) Heard.Failed
            // A voice that never answers must not hold up the dialogue.
            else withTimeoutOrNull(60_000) { done.await() } ?: Heard.Failed
        } finally {
            context.unregisterReceiver(unplugged)
            audio.abandonAudioFocusRequest(focus)
            if (saying?.first == id) { saying = null; engine.stop() }
        }
    }

    override fun stop() { saying?.second?.complete(Heard.Interrupted) }

    private companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }
}
