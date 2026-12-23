package com.mujassir.daura.feature.arabic

import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.audio.mic.Microphone
import com.mujassir.daura.core.audio.mic.PhoneEnd
import com.mujassir.daura.core.audio.mic.toFloats
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.content.arabic.ArabicRoles
import com.mujassir.daura.core.content.arabic.ArabicTurnTaking
import com.mujassir.daura.reciteengine.SaidWord
import java.io.IOException
import kotlin.math.log10
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Practising a dialogue out loud, alone or with a partner. The microphone notices when someone has said their line. If the
// speech checker is on the phone, the words are then coloured by how they were said, and practice goes on whatever they
// were. A line's sound is only held until it is checked: nothing is kept or sent.

/** How a dialogue is practised. */
internal enum class PracticeWay(val roles: ArabicRoles) {
    Myself(ArabicRoles.Myself), Male(ArabicRoles.Part(ArabicPart.Male)), Female(ArabicRoles.Part(ArabicPart.Female)),
    /** Next to each other, with one microphone for both. */
    SideBySide(ArabicRoles.Partners),
    /** Opposite each other: each has half of the screen, turned to them, and the microphone nearest to them. */
    FaceToFace(ArabicRoles.Partners);

    val isShared get() = roles == ArabicRoles.Partners
}

/** What practice needs from the phone. */
internal interface PracticeStage {
    val mayListen: Boolean
    /** The words are checked: it is turned on, and the speech checker is on the phone. */
    val checks: Boolean
    /** The app says each of the learner's lines once before it listens. */
    val playsFirst: Boolean
    /** Says a line to its end. false: something stopped it, or it could not play. */
    suspend fun say(item: ArabicPlayer.Item): Boolean
    fun hush()
    /** [onSound] is called on another thread. Throws an [IOException] when the microphone cannot be used. */
    suspend fun listen(end: PhoneEnd?, onSound: (ShortArray) -> Unit)
    fun stopListening()
    /** How each word was said, or null if it could not be checked. */
    suspend fun check(sound: FloatArray, words: List<String>): List<SaidWord?>?
}

/** Goes through a dialogue, line by line. All functions are for the main thread, which [scope] is on too. */
internal class Practice(val way: PracticeWay, val items: List<ArabicPlayer.Item>, private val stage: PracticeStage, private val scope: CoroutineScope) {
    enum class Phase {
        Ready,
        /** The app says the line: its own, or one it was asked to say first. */
        Speaking,
        Listening,
        /** The line has just been said. */
        Heard,
        Paused, Finished,
    }

    data class State(
        val phase: Phase = Phase.Ready,
        val index: Int = 0,
        /** The voice of this turn has begun. */
        val hasStarted: Boolean = false,
        /** Without it the learner taps when a line is said. */
        val hasMicrophone: Boolean = true,
        /** How the words of a line were said, by its place in the dialogue. */
        val said: Map<Int, List<SaidWord?>> = emptyMap(),
        /** The part of the partner at the top of the phone, or on the right. */
        val far: ArabicPart = ArabicPart.Female,
    )

    // Whoever speaks first holds the near end of the phone.
    private val _state = MutableStateFlow(State(far = items.firstNotNullOfOrNull { it.line.part.takeIf { part -> part != ArabicPart.Everyone } }?.other ?: ArabicPart.Female))
    val state: StateFlow<State> = _state
    private val _levels = MutableStateFlow<List<Float>>(emptyList())
    /** How loud the voice was over the last moments, from 0 to 1. Apart from the state, as it changes 25 times a second. */
    val levels: StateFlow<List<Float>> = _levels

    private var job: Job? = null
    private var turn = ArabicTurnTaking("")
    /** Sound still on its way from an earlier turn is left out. */
    private var turnNumber = 0
    private var voice = ArrayList<ShortArray>()
    private var isOpen = false

    fun line(state: State) = items[state.index].line
    /** Whose turn it is; null for the app. */
    fun speaker(state: State) = way.roles.speaker(line(state))

    /** The line a seat says now, or else its next one, or its last. For its character's name. */
    fun line(part: ArabicPart?, index: Int): ArabicLine? {
        val isTheirs = { item: ArabicPlayer.Item -> way.roles.speaker(item.line).let { it == part || part != null && it == ArabicPart.Everyone } }
        return (items.drop(index).firstOrNull(isTheirs) ?: items.take(index).lastOrNull(isTheirs))?.line
    }

    fun begin() {
        if (isOpen) return
        isOpen = true
        go(0)
    }

    fun close() {
        isOpen = false
        halt()
    }

    fun pause() {
        if (_state.value.phase in setOf(Phase.Paused, Phase.Finished, Phase.Ready)) return
        halt()
        _state.update { it.copy(phase = Phase.Paused) }
    }

    fun resume() { if (_state.value.phase == Phase.Paused) go(_state.value.index) }

    fun again() {
        _state.update { it.copy(said = emptyMap()) }
        go(0)
    }

    fun back() { if (_state.value.index > 0) go(_state.value.index - 1) }

    /** The learner says the line is done, or the app's line is skipped. */
    fun skip() {
        val now = _state.value
        if (now.phase == Phase.Finished || now.phase == Phase.Ready) return
        if (now.phase == Phase.Listening && now.hasStarted) check()
        go(now.index + 1)
    }

    /** The partners sit the other way round. */
    fun swap() {
        _state.update { it.copy(far = it.far.other) }
        // The other microphone.
        if (way == PracticeWay.FaceToFace && _state.value.phase == Phase.Listening) go(_state.value.index)
    }

    /** The app says the learner's line, and then it is their turn again. */
    fun hearLine() {
        halt()
        job = scope.launch { if (say()) listen() }
    }

    private fun halt() {
        job?.cancel()
        job = null
        stage.hush()
        stopListening()
    }

    private fun go(index: Int) {
        halt()
        if (!isOpen) return
        if (index !in items.indices) { _state.update { it.copy(phase = Phase.Finished) }; return }
        _state.update { it.copy(index = index) }
        job = scope.launch {
            if (speaker(_state.value) != null) {
                if (!stage.playsFirst || say()) listen()
            } else if (say()) {
                delay(250)
                go(index + 1)
            }
        }
    }

    /** What cannot be said pauses practice: it must not go on under the message that says why. */
    private suspend fun say(): Boolean {
        _state.update { it.copy(phase = Phase.Speaking) }
        return stage.say(items[_state.value.index]).also { if (!it) _state.update { state -> state.copy(phase = Phase.Paused) } }
    }

    // The microphone

    private suspend fun listen() {
        val number = ++turnNumber
        val now = _state.value
        turn = ArabicTurnTaking(line(now).ar, turn.room)
        voice = ArrayList()
        _levels.value = emptyList()
        _state.update { it.copy(phase = Phase.Listening, hasStarted = false, said = it.said - it.index, hasMicrophone = stage.mayListen) }
        if (!stage.mayListen) return
        val end = if (way != PracticeWay.FaceToFace) null else if (speaker(now) == now.far) PhoneEnd.Top else PhoneEnd.Bottom
        try {
            stage.listen(end) { sound -> scope.launch { hear(sound, number) } }
        } catch (_: IOException) {
            _state.update { it.copy(hasMicrophone = false) }
        }
    }

    private fun stopListening() {
        turnNumber++
        stage.stopListening()
        _levels.value = emptyList()
        _state.update { it.copy(hasStarted = false) }
    }

    private fun hear(sound: ShortArray, number: Int) {
        if (number != turnNumber || _state.value.phase != Phase.Listening) return
        keep(sound)
        val isDone = turn.hear(loudness(sound), sound.size.toDouble() / Microphone.RATE)
        _levels.update { it.takeLast(LEVELS - 1) + turn.level.toFloat() }
        if (turn.hasStarted != _state.value.hasStarted) _state.update { it.copy(hasStarted = turn.hasStarted) }
        if (isDone) done()
    }

    /** The voice of this turn, with a second before it began. */
    private fun keep(sound: ShortArray) {
        if (!stage.checks) return
        voice += sound
        if (!turn.hasStarted) while (voice.sumOf { it.size } - voice[0].size >= Microphone.RATE) voice.removeAt(0)
    }

    /** Colours the line's words once they are checked, while practice goes on. */
    private fun check() {
        val sound = voice
        voice = ArrayList()
        val length = sound.sumOf { it.size }
        // The model takes in 28 s at most.
        if (!stage.checks || length <= Microphone.RATE / 5 || length >= Microphone.RATE * 28) return
        val index = _state.value.index
        scope.launch {
            val all = ShortArray(length)
            sound.fold(0) { at, piece -> piece.copyInto(all, at); at + piece.size }
            val marks = stage.check(all.toFloats(), items[index].line.spokenWords) ?: return@launch
            // Not when they are saying it again by now.
            val now = _state.value
            if (isOpen && !(now.index == index && now.phase == Phase.Listening)) _state.update { it.copy(said = it.said + (index to marks)) }
        }
    }

    private fun done() {
        val index = _state.value.index
        stopListening()
        _state.update { it.copy(phase = Phase.Heard) }
        val checks = stage.checks
        check()
        job = scope.launch {
            // Long enough to see the colours.
            delay(if (checks) 1300 else 450)
            go(index + 1)
        }
    }

    companion object {
        /** How many moments [levels] holds. */
        const val LEVELS = 24

        /** In decibels below the loudest there can be. */
        fun loudness(sound: ShortArray): Double {
            var sum = 0.0
            for (x in sound) sum += (x / 32768.0) * (x / 32768.0)
            return 10 * log10(sum / maxOf(1, sound.size) + 1e-10)
        }
    }
}
