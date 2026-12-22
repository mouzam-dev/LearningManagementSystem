package com.mujassir.daura.core.data.family

import android.util.Log
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.DocDao
import com.mujassir.daura.core.data.db.DocHead
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.db.StateEntity
import com.mujassir.daura.core.data.db.SyncDao
import com.mujassir.daura.core.data.db.SyncKnownEntity
import com.mujassir.daura.core.data.family.FamilyRecords.text
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** How the sharing stands, for Account Setup. */
data class SyncStatus(
    val syncing: Boolean = false, val problem: String? = null, val last: Instant? = null,
    /** How many changes wait to be sent. */
    val waiting: Int = 0,
    /** Recordings are on their way. Lessons and results are already here. */
    val transferring: Boolean = false,
)

/**
 * Sends what changed on this device and fetches what changed elsewhere (document 06, section 12). Everything is saved on the
 * device first; this only follows. Sending something twice never makes two of it, since ids are made on the device.
 *
 * **Something is deleted for the family only when it was deleted here**, which leaves a row in `edits`. A record that is
 * merely not there any more was lost: then the device forgets what it knew and fetches everything again.
 */
@Singleton
class FamilySync @Inject constructor(
    private val api: FamilyApi, private val session: FamilySession, private val people: People, private val qaida: QaidaLessonStore, private val quran: QuranLessonStore,
    private val comments: FamilyComments, private val merge: FamilyMerge, private val docs: DocDao, private val store: SyncDao, private val writer: DocWriter,
    @AppScope private val scope: CoroutineScope,
) {
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status
    internal fun transferring(on: Boolean) = _status.update { it.copy(transferring = on) }

    private val mutex = Mutex()
    @Volatile private var running: Deferred<Unit>? = null

    /**
     * One at a time: a call made meanwhile runs after it. It goes on when the caller's screen closes. Throws a [FamilyError]
     * when the service was not reached or refused. false: this device has nothing to sync, or its own data could not be read.
     */
    suspend fun run(): Boolean {
        session.awaitStarted()
        if (!session.now.isSetUp || session.now.role == FamilyRole.None || session.now.needsConsent) return false
        // Data that could not be read must never be taken for deleted.
        if (!people.awaitLoaded() || !qaida.awaitLoaded() || !quran.awaitLoaded() || !comments.awaitLoaded()) return false
        return scope.async { mutex.withLock { runNow() } }.await()
    }

    private suspend fun runNow(): Boolean {
        val key = session.key ?: return false
        _status.update { it.copy(syncing = true) }
        val work = scope.async(start = CoroutineStart.LAZY) { exchange(key) }
        running = work
        var problem: String? = null
        try {
            work.await()
            _status.update { it.copy(last = Instant.now()) }
            return true
        } catch (_: CancellationException) {
            return false // by [reset]
        } catch (error: FamilyError) {
            // These two show in a way of their own.
            if (!error.isSignedOut && error.reason != "consent_required") problem = error.message
            throw error
        } catch (error: Exception) {
            Log.e("Daura", "The sync failed", error)
            problem = "Could not sync."
            throw FamilyError.Server(0, "failed", problem)
        } finally {
            running = null
            _status.update { it.copy(syncing = false, problem = problem) }
        }
    }

    /** Forgets what the service has, when the device joins or leaves a family. Nothing on the device is deleted. */
    suspend fun reset() {
        running?.cancelAndJoin()
        mutex.withLock { forget() }
        _status.value = SyncStatus()
    }

    private suspend fun forget() {
        store.forgetAll()
        store.clearState(CURSOR)
        store.clearState(STARTED)
        writer.flush()
        docs.forgetDeletions()
    }

    // The exchange

    private suspend fun exchange(key: String) {
        // Another family's service state says nothing about this one.
        val family = session.now.info?.family?.id
        if (family != null) {
            if (store.state(FAMILY).let { it != null && it != family }) forget()
            store.setState(StateEntity(FAMILY, family))
        }
        var fetchedAgain = false
        fetchAll(key)
        for (round in 0 until 200) {
            val found = pending()
            if (found == null) {
                // This device lost some of its data. Nothing is deleted on the service; it is all fetched again.
                if (fetchedAgain) return
                fetchedAgain = true
                Log.w("Daura", "Records are missing here; fetching everything again")
                store.forgetAll()
                store.clearState(CURSOR)
                store.clearState(STARTED)
                fetchAll(key)
                continue
            }
            _status.update { it.copy(waiting = found.size) }
            val sent = batch(found)
            val response: FamilySyncResponse =
                api.send("POST", "v1/sync", key, FamilySyncRequest(cursor(), changes = sent.map { it.change }))
            settle(sent, response)
            take(response)
            _status.update { it.copy(waiting = found.size - sent.size) }
            if (sent.size == found.size && !response.more) return
        }
    }

    private suspend fun cursor() = store.state(CURSOR)?.toLongOrNull() ?: 0

    /**
     * The first time, everything on the service is fetched before anything is sent, so that a device signing in again meets
     * what it already has. If it is interrupted it goes on from the last page.
     */
    private suspend fun fetchAll(key: String) {
        if (store.state(STARTED) != null) return
        do {
            val response: FamilySyncResponse = api.send("POST", "v1/sync", key, FamilySyncRequest(cursor(), full = true, changes = emptyList()))
            take(response)
        } while (response.more)
        store.setState(StateEntity(STARTED, "1"))
    }

    // What to send

    private class Pending(val change: FamilyChange, val at: Long, val stamp: String?, val child: String, val lesson: String?)
    private data class Key(val type: String, val id: String)
    private class Built(val data: JsonObject, val stamp: String, val child: String, val lesson: String?)

    /** Makes records out of rows. The lessons are read once. */
    private inner class Builder(private val role: FamilyRole, private val attemptsOf: Map<String?, Int>) {
        private var plans: Map<String, JsonObject>? = null
        private val attempts = mutableMapOf<String, List<JsonObject>>()
        private var children: Set<String>? = null
        private val isChild = role is FamilyRole.OwnDevice

        /** The children this device answers for: its own, or on a parent's device every child, whichever profile is open. */
        private suspend fun answersFor(child: String?): Boolean {
            val all = children ?: ((role as? FamilyRole.OwnDevice)?.let { setOf(it.child.key) }
                ?: docs.heads(listOf(Docs.CHILD)).map { it.id }.toSet()).also { children = it }
            return child in all
        }

        private suspend fun plan(id: String): JsonObject? {
            val all = plans ?: docs.all(listOf(Docs.LESSON)).mapNotNull { row -> FamilyRecords.json(row.json)?.let { row.id to it } }.toMap().also { plans = it }
            return all[id]
        }

        /** null: not shared from here, or not yet. */
        suspend fun build(type: String, id: String, parent: String?): Built? {
            val data: JsonObject
            val child: String
            var lesson: String? = null
            when (type) {
                Docs.LESSON -> {
                    val plan = plan(id) ?: return null
                    child = FamilyRecords.childOf(plan) ?: return null
                    val quick = FamilyRecords.isQuick(plan)
                    // A child's device sends results and its own practice, not plans.
                    if (!answersFor(child) || FamilyRecords.staysHere(plan) || isChild && !quick) return null
                    // A quick practice that was never practised is not worth sharing.
                    if (quick && (attemptsOf[id] ?: 0) == 0) return null
                    data = FamilyRecords.lesson(plan, child)
                }
                Docs.ATTEMPT -> {
                    lesson = parent ?: return null
                    val plan = plan(lesson) ?: return null
                    child = FamilyRecords.childOf(plan) ?: return null
                    if (!answersFor(child) || FamilyRecords.staysHere(plan)) return null
                    val all = attempts.getOrPut(lesson) { docs.under(Docs.ATTEMPT, lesson).mapNotNull { FamilyRecords.json(it.json) } }
                    data = FamilyRecords.attempt(plan, all, id) ?: return null
                }
                Docs.CHILD -> {
                    if (isChild) return null
                    child = id
                    data = docs.one(type, id)?.let { FamilyRecords.json(it.json) }?.let(FamilyRecords::child) ?: return null
                }
                Docs.TRACK -> {
                    child = id.substringBefore(':')
                    val kind = id.substringAfter(':')
                    if (!answersFor(child) || isChild && kind != "qaida") return null
                    val track = docs.one(type, id)?.let { FamilyRecords.json(it.json) } ?: return null
                    data = FamilyRecords.track(track, child, kind, onlyPage = isChild, page = people.now.away.none { it.key == child }) ?: return null
                }
                Docs.COMMENT -> {
                    if (isChild) return null
                    data = docs.one(type, id)?.let { FamilyRecords.json(it.json) }?.let(FamilyRecords::comment) ?: return null
                    child = data.text("childId")!!
                    if (!answersFor(child)) return null
                }
                else -> return null
            }
            return Built(data, FamilyRecords.stamp(type, data), child, lesson)
        }
    }

    private fun builder(role: FamilyRole, heads: List<DocHead>) =
        Builder(role, heads.filter { it.type == Docs.ATTEMPT }.groupingBy { it.parent }.eachCount())

    /** The changes to send, in order; null when this device seems to have lost data. */
    private suspend fun pending(): List<Pending>? {
        writer.flush()
        val role = session.now.role
        val now = System.currentTimeMillis()
        // The edits before the records: a change made in between then goes again, instead of being taken for sent.
        val edits = docs.edits().associate { Key(it.type, it.id) to it.at }
        val heads = docs.heads(Docs.SHARED.toList())
        val here = heads.map { Key(it.type, it.id) }.toSet()
        val rows = store.known()
        val known = rows.filter { it.type in Docs.SHARED }.associateBy { Key(it.type, it.id) }
        val refused = rows.filter { it.type == REFUSED }.associate { it.id to it.stamp }
        val builder = builder(role, heads)
        val result = mutableListOf<Pending>()

        for (head in heads) {
            val key = Key(head.type, head.id)
            val before = known[key]
            val edit = edits[key]
            if (before != null && edit == null) continue
            val built = builder.build(head.type, head.id, head.parent) ?: continue
            if (before?.stamp == built.stamp) {
                docs.settle(head.type, head.id, edit!!)
                continue
            }
            if (refused["${head.type}:${head.id}"] == built.stamp) continue
            val at = edit ?: now
            result += Pending(FamilyChange(head.type, head.id, FamilyTime.text(Instant.ofEpochMilli(at)), data = built.data), at, built.stamp, built.child, built.lesson)
        }

        val gone = known.filterKeys { it !in here }
        if (role is FamilyRole.OwnDevice) {
            // Only a parent deletes.
            for (key in gone.keys) {
                store.forget(key.type, key.id)
                edits[key]?.let { docs.settle(key.type, key.id, it) }
            }
        } else {
            val deleted = gone.filterKeys { it in edits }
            val children = deleted.keys.filter { it.type == Docs.CHILD }.map { it.id }.toSet()
            val lessons = deleted.keys.filter { it.type == Docs.LESSON }.map { it.id }.toSet()
            for ((key, record) in gone) {
                // What goes with its child or its lesson is not sent separately.
                if (key.type != Docs.CHILD && record.child in children || record.lesson != null && record.lesson in lessons) continue
                val at = edits[key] ?: return null
                if (key.type == Docs.TRACK) { store.forget(key.type, key.id); continue }
                if (refused["${key.type}:${key.id}"] == DELETED) continue
                result += Pending(FamilyChange(key.type, key.id, FamilyTime.text(Instant.ofEpochMilli(at)), deleted = true), at, null, record.child, record.lesson)
            }
        }
        // Made and deleted here before the service ever heard of it.
        for ((key, at) in edits) if (key !in here && key !in known) docs.settle(key.type, key.id, at)
        return result.sortedWith(compareBy({ ORDER.indexOf(it.change.type) }, { it.change.data?.text("practisedAt") ?: "" }, { it.change.id }))
    }

    /** At most 50, and well under the 2 MB the service takes. */
    private fun batch(all: List<Pending>): List<Pending> {
        var size = 0
        val some = all.take(BATCH).takeWhile { one -> size += one.change.data.toString().encodeToByteArray().size + 200; size <= BYTES }
        return some.ifEmpty { all.take(1) }
    }

    // The answer

    private suspend fun settle(sent: List<Pending>, response: FamilySyncResponse) = withContext(NonCancellable) {
        val rejected = response.rejected.associate { Key(it.type, it.id.lowercase()) to it.reason }
        val known = mutableListOf<SyncKnownEntity>()
        for (one in sent) {
            val (type, id) = one.change
            when (val reason = rejected[Key(type, id)]) {
                // The service cannot take it as it is. It waits here until it changes; nothing is lost.
                "invalid", "gone" -> {
                    Log.w("Daura", "The service did not take a $type: $reason")
                    known += SyncKnownEntity(REFUSED, "$type:$id", one.stamp ?: DELETED, one.child, one.lesson)
                }
                // Taken, or settled by what the service has, which is in the same answer.
                else -> {
                    docs.settle(type, id, one.at)
                    store.forget(REFUSED, "$type:$id")
                    if (one.stamp == null) forget(type, id)
                    else {
                        known += SyncKnownEntity(type, id, one.stamp, one.child, one.lesson)
                        // What waited for it can go now.
                        if (reason == null && type in listOf(Docs.CHILD, Docs.LESSON, Docs.ATTEMPT)) for (waiting in store.known(REFUSED)) {
                            if (waiting.id != "$type:$id" && (waiting.child == id || waiting.lesson == id)) store.forget(REFUSED, waiting.id)
                        }
                    }
                }
            }
        }
        store.know(known)
    }

    /** Forgets a record that is gone, with what went with it. */
    private suspend fun forget(type: String, id: String) {
        store.forget(type, id)
        if (type == Docs.CHILD) store.forgetChild(id)
        if (type == Docs.LESSON) store.forgetLesson(id)
    }

    /** Takes in a page of changes. Where the same record was changed here later and not sent yet, that one stays. */
    private suspend fun take(response: FamilySyncResponse) = withContext(NonCancellable) {
        session.now.info?.let { info ->
            val family = info.family.copy(recordings = response.family.recordings, videos = response.family.videos)
            if (family != info.family) session.keep(info.copy(family = family))
        }
        if (response.changes.isNotEmpty()) {
            writer.flush()
            val edits = docs.edits().associateBy { Key(it.type, it.id) }
            val incoming = response.changes.map { it.copy(id = it.id.lowercase()) }
            val later = incoming.filter { change ->
                val edit = edits[Key(change.type, change.id)]
                val changed = FamilyTime.read(change.changedAt)
                edit != null && change.deleted != true && changed != null && edit.at > changed.toEpochMilli()
            }.toSet()
            // A child removed here comes with nothing of theirs: it would show under Myself.
            val removed = edits.keys.filter { it.type == Docs.CHILD && docs.one(it.type, it.id) == null && it !in incoming.minus(later).map { change -> Key(change.type, change.id) } }
                .map { it.id }.toSet()
            fun childOf(change: FamilyChange) =
                if (change.type == Docs.CHILD) change.id else change.data?.text("childId")?.lowercase() ?: change.id.substringBefore(':')
            merge.apply(incoming.filter { it !in later && (it.deleted == true || childOf(it) !in removed) })
            for (change in later) if (change.type == Docs.TRACK && change.id.endsWith(":qaida")) {
                // The open page comes from the child's device and is never decided by time.
                val page = ((change.data?.get("track") as? JsonObject)?.get("page") as? JsonPrimitive)?.intOrNull ?: continue
                val child = uuidOrNull(change.id.substringBefore(':')) ?: continue
                if (child in people.now.away) merge.applyPage(child, page)
            }
            writer.flush()

            // What is here now is what the service has, for these records.
            val heads = docs.heads(Docs.SHARED.toList())
            val here = heads.associateBy { Key(it.type, it.id) }
            val builder = builder(session.now.role, heads)
            val known = mutableListOf<SyncKnownEntity>()
            for (change in incoming) {
                val key = Key(change.type, change.id)
                if (change.deleted == true) {
                    forget(change.type, change.id)
                    edits[key]?.let { docs.settle(it.type, it.id, it.at) }
                    continue
                }
                val child = childOf(change)
                val lesson = change.data?.text("lessonId")?.lowercase()
                if (change in later) {
                    known += SyncKnownEntity(change.type, change.id, DIFFERENT, child, lesson)
                } else if (key in here) {
                    val stamp = builder.build(change.type, change.id, here[key]?.parent)?.stamp ?: DIFFERENT
                    known += SyncKnownEntity(change.type, change.id, stamp, child, lesson)
                    edits[key]?.let { docs.settle(it.type, it.id, it.at) }
                    store.forget(REFUSED, "${change.type}:${change.id}")
                }
            }
            store.know(known)
        }
        // Last, so that a page that was cut short is asked for again.
        store.setState(StateEntity(CURSOR, maxOf(cursor(), response.cursor).toString()))
    }

    private companion object {
        const val CURSOR = "family.cursor"
        const val STARTED = "family.started"
        const val FAMILY = "family.id"
        const val REFUSED = "refused"
        const val DELETED = "deleted"
        /** The service has something else than this device. */
        const val DIFFERENT = "?"
        const val BATCH = 50
        const val BYTES = 1_500_000
        val ORDER = listOf(Docs.CHILD, Docs.LESSON, Docs.ATTEMPT, Docs.TRACK, Docs.COMMENT)
    }
}
