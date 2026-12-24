package com.mujassir.daura.feature.ask

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** The phone's own speech recognition: words so far, and why it stopped. For the main thread. */
interface SpeechEar {
    val exists: Boolean
    fun start(language: String, onText: (text: String, isLast: Boolean) -> Unit, onProblem: (code: Int) -> Unit)
    fun stop()
}

class PhoneEar @Inject constructor(@ApplicationContext private val context: Context) : SpeechEar {
    private var recognizer: SpeechRecognizer? = null
    override val exists get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun start(language: String, onText: (String, Boolean) -> Unit, onProblem: (Int) -> Unit) {
        stop()
        val ear = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = ear
        ear.setRecognitionListener(object : RecognitionListener {
            private fun tell(results: Bundle?, isLast: Boolean) {
                if (recognizer === ear) onText(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty(), isLast)
            }
            override fun onPartialResults(results: Bundle?) = tell(results, false)
            override fun onResults(results: Bundle?) = tell(results, true)
            override fun onError(error: Int) { if (recognizer === ear) onProblem(error) }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rms: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(type: Int, params: Bundle?) {}
        })
        ear.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
        )
    }

    override fun stop() {
        recognizer?.destroy()
        recognizer = null
    }
}

/** Turns a spoken question, or a recited ayah, into words for the question field. */
class AskVoice @Inject constructor(private val ear: SpeechEar) {
    enum class Language(val key: String, val title: String, val tag: String, val hint: String) {
        English("english", "English", "en-US", "Ask your question"), Urdu("urdu", "Urdu · اردو", "ur-PK", "Ask your question"), Arabic("arabic", "Arabic · العربية", "ar-SA", "Ask, or recite part of an ayah");
        companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: English }
    }
    data class State(val isListening: Boolean = false, val text: String = "", val problem: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    val exists get() = ear.exists

    fun start(language: Language) {
        stop()
        if (!exists) { _state.value = State(problem = "This phone has no speech recognition. You can type your question."); return }
        _state.value = State(isListening = true)
        ear.start(language.tag, { text, isLast ->
            if (_state.value.isListening) {
                if (text.isNotBlank()) _state.update { it.copy(text = text.trim()) }
                if (isLast) stop()
            }
        }) { code ->
            // Silence at the end of a question is not a problem.
            if (_state.value.isListening) { if (_state.value.text.isEmpty()) _state.update { it.copy(problem = problem(code, language)) }; stop() }
        }
    }

    fun stop() {
        if (!_state.value.isListening) return
        _state.update { it.copy(isListening = false) }
        ear.stop()
    }
    fun refused() { _state.value = State(problem = "To ask by voice, allow the microphone for Daura in the phone’s settings.") }
    fun seen() = _state.update { it.copy(problem = null) }

    private fun problem(code: Int, language: Language) = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nothing was heard. Please try again."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "${language.name} could not be heard on this phone. You can type your question."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "The phone’s speech recognition could not be reached. Check your connection, or type your question."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "To ask by voice, allow the microphone for Daura and for speech recognition in the phone’s settings."
        else -> "Your question could not be heard. Please try again, or type it."
    }
}
