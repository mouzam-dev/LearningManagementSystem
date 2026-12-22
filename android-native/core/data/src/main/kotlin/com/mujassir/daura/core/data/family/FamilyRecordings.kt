package com.mujassir.daura.core.data.family

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.db.SyncDao
import com.mujassir.daura.core.data.db.SyncKnownEntity
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext

/** Makes the small copies that are sent, and puts a voice back as the app keeps it. The family feature has the codecs. */
interface FamilyMedia {
    /** A WAV as AAC in an .m4a. false when it could not be made. */
    suspend fun smallVoice(wave: File, into: File): Boolean
    /** An .m4a as a 16-bit mono WAV. */
    suspend fun keepVoice(sound: File, into: File): Boolean
    /** A camera clip just big enough for the corner of a shared video. A clip that is small already goes as it is. */
    suspend fun smallClip(clip: File, into: File): Boolean
}

/** Whether this network costs nothing by the megabyte. Clips wait for one. */
fun interface FreeNetwork { fun isFree(): Boolean }

@Singleton
class DeviceNetwork @Inject constructor(@ApplicationContext private val context: Context) : FreeNetwork {
    override fun isFree(): Boolean {
        val networks = context.getSystemService(ConnectivityManager::class.java)
        val now = networks.getNetworkCapabilities(networks.activeNetwork ?: return false) ?: return false
        return now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
    }
}

/**
 * Sends the children's voices and camera clips when a parent has turned that on, and fetches the ones made on other devices
 * (document 06, section 16). It follows a sync on its own: nobody waits for it on a screen.
 */
@Singleton
class FamilyRecordings @Inject constructor(
    private val api: FamilyApi, private val session: FamilySession, private val sync: FamilySync, private val people: People, private val qaida: QaidaLessonStore,
    private val quran: QuranLessonStore, private val recordings: Recordings, private val store: SyncDao, private val media: FamilyMedia, private val network: FreeNetwork,
    @ApplicationContext private val context: Context, @AppScope private val scope: CoroutineScope,
) {
    private class Wanted(val attempt: UUID, val name: String, val date: Instant) {
        val isVideo get() = name.endsWith(".mp4")
        /** Its name on the service: a voice goes as AAC. */
        val sent get() = if (name.endsWith(".wav")) name.dropLast(4) + ".m4a" else name
        val id get() = "${attempt.key}/$name"
    }

    private val mutex = Mutex()
    @Volatile private var job: Job? = null

    /** Clips wait for a free network. */
    @Volatile var clipsWait = false
        private set

    @Synchronized
    fun start(): Job? {
        if (!session.now.recordingsOn) return null
        // One round at a time; another follows for what came meanwhile.
        return scope.launch { mutex.withLock {
            sync.transferring(true)
            try { transfer() } catch (_: FamilyError) { /* The next sync goes on. */ } finally { sync.transferring(false) }
        } }.also { job = it }
    }

    suspend fun stop() { job?.cancelAndJoin() }

    private suspend fun transfer() {
        val key = session.key ?: return
        val files = files()
        round(key, files.filter { !it.isVideo }, video = false)
        clipsWait = false
        if (!session.now.videosOn) return
        val clips = files.filter { it.isVideo && it.date > Instant.now().minus(CLIP_LIFE) }
        if (network.isFree()) round(key, clips, video = true) else clipsWait = clips.isNotEmpty()
    }

    /** The recordings of shared attempts, here or not. */
    private fun files(): List<Wanted> {
        val children = when (val role = session.now.role) {
            is FamilyRole.OwnDevice -> setOf(role.child)
            else -> people.now.all.map { it.id }.toSet()
        }
        val result = mutableListOf<Wanted>()
        for (lesson in qaida.now.lessons) if (lesson.childID in children) for (attempt in lesson.attempts) for (item in attempt.items) {
            val voice = item.recording ?: continue
            result += Wanted(attempt.id, voice, attempt.date)
            // The camera clip of a try goes only with its voice.
            item.clip?.let { result += Wanted(attempt.id, it, attempt.date) }
        }
        for (lesson in quran.now.lessons) if (lesson.quiz == null && lesson.childID in children) for (attempt in lesson.attempts) for (ayah in attempt.ayat) {
            ayah.recording?.let { result += Wanted(attempt.id, it, attempt.date) }
        }
        // Names from another device are used as file names here.
        return result.filter { NAME.matches(it.name) }.distinctBy { it.id }
    }

    private suspend fun round(key: String, files: List<Wanted>, video: Boolean) {
        val uploaded = store.known(UPLOADED).map { it.id }.toSet()
        val fetched = store.known(FETCHED).map { it.id }.toSet()
        val shared = store.known(Docs.ATTEMPT).map { it.id }.toSet()
        val missing = mutableMapOf<UUID, MutableList<Wanted>>()
        val work = File(context.cacheDir, "family").apply { mkdirs() }

        for (file in files) {
            currentCoroutineContext().ensureActive()
            val here = recordings.file(file.attempt, file.name)
            if (here == null) {
                if (mark(file.attempt, video) !in fetched) missing.getOrPut(file.attempt) { mutableListOf() } += file
                continue
            }
            if (file.id in uploaded || file.attempt.key !in shared) continue
            val copy = File(work, "send-${UUID.randomUUID()}")
            try {
                if (!(if (video) media.smallClip(here, copy) else media.smallVoice(here, copy))) continue
                api.upload("v1/recordings/${file.attempt.key}/${file.sent}", key, copy, if (video) "video/mp4" else "audio/mp4")
                store.know(listOf(SyncKnownEntity(UPLOADED, file.id, "1", "")))
            } catch (error: FamilyError.Server) {
                if (error.reason == "recordings_off" || error.reason == "videos_off" || error.isSignedOut) return
                // This one cannot be taken; the others may.
            } finally {
                copy.delete()
            }
            if (video && !network.isFree()) return
        }

        // A few attempts at a time, so that a long history does not hold up a sync: the latest first, and those whose files
        // had not reached the service after the others.
        val asked = store.known(ASKED).associate { it.id to (it.stamp.toLongOrNull() ?: 0) }
        val order = missing.entries.sortedWith(compareBy({ mark(it.key, video) in asked }, { -it.value.first().date.toEpochMilli() }))
        for ((attempt, wanted) in order.take(AT_ONCE)) {
            currentCoroutineContext().ensureActive()
            val mark = mark(attempt, video)
            val offered = try {
                api.get<FamilyRecordingList>("v1/recordings/${attempt.key}", key).recordings.map { it.name }.toSet()
            } catch (_: FamilyError.Server) { continue }
            var whole = true
            for (file in wanted) {
                // Recordings sent before they were made small are there under their own names.
                val name = listOf(file.sent, file.name).firstOrNull { it in offered }
                if (name == null || !fetch(key, file, name, work)) whole = false
                if (video && !network.isFree()) return
            }
            val first = asked[mark] ?: System.currentTimeMillis()
            // Some still missing may only mean that the child's phone is not done sending: asked again for two days.
            if (whole || System.currentTimeMillis() - first > PATIENCE) {
                store.know(listOf(SyncKnownEntity(FETCHED, mark, "1", "")))
                store.forget(ASKED, mark)
            } else {
                store.know(listOf(SyncKnownEntity(ASKED, mark, first.toString(), "")))
            }
        }
    }

    private suspend fun fetch(key: String, file: Wanted, name: String, work: File): Boolean {
        val came = File(work, "came-${UUID.randomUUID()}")
        val made = File(work, "made-${UUID.randomUUID()}")
        return try {
            api.download("v1/recordings/${file.attempt.key}/$name", key, came)
            val ready = if (name == file.name) came else if (media.keepVoice(came, made)) made else return false
            // Deleted here while it was on its way.
            if (files().none { it.id == file.id }) return true
            if (recordings.keep(file.attempt, file.name, ready) == null) return false
            // It came from the service, so it is never sent back.
            store.know(listOf(SyncKnownEntity(UPLOADED, file.id, "1", "")))
            true
        } catch (_: FamilyError.Server) {
            false
        } finally {
            came.delete()
            made.delete()
        }
    }

    private fun mark(attempt: UUID, video: Boolean) = if (video) "${attempt.key}/video" else attempt.key

    private companion object {
        val NAME = Regex("[0-9]{3}\\.(wav|m4a|mp4)")
        const val UPLOADED = "uploaded"
        const val FETCHED = "fetched"
        const val ASKED = "asked"
        const val AT_ONCE = 12
        const val PATIENCE = 2 * 24 * 3600 * 1000L
        /** The service keeps clips this long. */
        val CLIP_LIFE: Duration = Duration.ofDays(30)
    }
}
