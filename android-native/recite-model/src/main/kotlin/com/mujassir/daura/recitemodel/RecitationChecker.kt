package com.mujassir.daura.recitemodel

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.reciteengine.Ear
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.Heard
import com.mujassir.daura.reciteengine.Likeness
import com.mujassir.daura.reciteengine.Listening
import com.mujassir.daura.reciteengine.SurahSounds
import com.mujassir.daura.reciteengine.listen
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The speech model is not on the phone, or its file was damaged: offer the download ([ReciteModel]). */
class ModelMissing : Exception("The speech checker is not downloaded yet.")

/**
 * Checks recitations on the phone: nothing is sent anywhere. One for the whole app. It does one thing at a time, away from
 * the main thread; every call may be made from any thread.
 *
 * To follow a recitation: [surah], [prepare] as early as possible, [begin], then [feed] with each piece of sound.
 * For the Qaida: [listen] to the teacher's recording once and keep the answer, then [compare] each try with it.
 */
@Singleton
class RecitationChecker @Inject constructor(
    @ApplicationContext private val context: Context, private val model: ReciteModel, @AppScope private val scope: CoroutineScope,
) {
    private val alone = Dispatchers.Default.limitedParallelism(1)

    // Only used by one coroutine at a time, on `alone`.
    private var opened: OnnxEar? = null
    private var follower: Follower? = null
    private var current = 0

    /** Opens the model when it is needed, also again after its memory was given back. */
    private val ear = object : Ear {
        override fun hear(audio: FloatArray, count: Int): Heard = open().hear(audio, count)
    }

    init {
        context.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                // Only once another app is in front, and has been for a while.
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) scope.launch(alone) { opened?.close(); opened = null }
            }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() {}
        })
    }

    private val reading = Mutex()
    private var recent = emptyList<Pair<Int, SurahSounds>>()

    /**
     * The surah's words, and how each should sound. Not in the queue of the other calls, so that a surah opens at once even
     * while the model is still loading.
     */
    suspend fun surah(number: Int): SurahSounds = reading.withLock {
        recent.firstOrNull { it.first == number }?.second ?: withContext(Dispatchers.IO) {
            context.assets.open("recite-sounds/recite-%03d.json".format(Locale.ROOT, number)).use(SurahSounds::read)
        }.also { recent = (recent + (number to it)).takeLast(2) }
    }

    /** Loads the model, which must have been downloaded, and keeps it. Screens call it early. Throws [ModelMissing]. */
    suspend fun prepare() = withContext(alone) { open(); Unit }

    private fun open(): OnnxEar {
        opened?.let { return it }
        val file = model.saved ?: throw ModelMissing()
        return try {
            OnnxEar(file)
        } catch (reason: Exception) {
            if (model.checkFile()) throw reason
            throw ModelMissing()
        }.also { opened = it }
    }

    /**
     * Begins a recitation at word [from], counted from 0 in [surah]. The number it gives goes with every piece of sound, so
     * that late pieces of an earlier recitation are dropped. [keepGoing]: mark mistakes and missed words without stopping
     * for them (see [Follower]). Throws [ModelMissing].
     */
    suspend fun begin(surah: SurahSounds, from: Int = 0, keepGoing: Boolean): Int = withContext(alone) {
        open()
        follower = Follower(surah, ear, start = from, keepGoing = keepGoing)
        ++current
    }

    /** The next piece of sound, 16 kHz and 16-bit mono, as the microphone gives it. Null if [id] is not the newest recitation. */
    suspend fun feed(sound: ShortArray, id: Int): Follower.Answer? = withContext(alone) {
        if (id != current) null else follower?.feed(FloatArray(sound.size) { sound[it] / 32768f })
    }

    /** What a recording holds: 16 kHz mono sound, -1 to 1, shorter than 28 s. Keep a teacher's, to compare many tries with. */
    suspend fun listen(sound: FloatArray): Listening = withContext(alone) { ear.listen(sound) }

    /** A try against the teacher's recording of the same letter or line, and against the [others] on the page. */
    suspend fun compare(attempt: FloatArray, teacher: Listening, others: List<Listening>): Likeness =
        withContext(alone) { ear.listen(attempt).likeness(teacher, others) }
}
