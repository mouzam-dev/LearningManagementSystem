package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.db.DocEntity
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.family.FamilyRecords.text
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.json.encodeKeeping
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.QaidaAttempt
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QaidaTrack
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranTrack
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Puts what changed on the family's other devices into the app's own stores, which stay the one place it is kept. */
@Singleton
class FamilyMerge @Inject constructor(
    private val people: People, private val qaida: QaidaLessonStore, private val quran: QuranLessonStore, private val comments: FamilyComments, private val writer: DocWriter,
) {
    fun apply(changes: List<FamilyChange>) {
        val children = mutableListOf<Child>()
        val qaidaLessons = mutableListOf<QaidaLessonPlan>()
        val quranLessons = mutableListOf<QuranLessonPlan>()
        val qaidaAttempts = mutableListOf<Pair<UUID, QaidaAttempt>>()
        val quranAttempts = mutableListOf<Pair<UUID, QuranAttempt>>()
        val qaidaTracks = mutableMapOf<UUID, QaidaTrack>()
        val quranTracks = mutableMapOf<Pair<QuranPractice, UUID>, QuranTrack>()
        val notes = mutableListOf<FamilyComment>()
        val gone = changes.filter { it.deleted == true }.groupBy({ it.type }, { uuidOrNull(it.id) }).mapValues { it.value.filterNotNull().toSet() }
        // What this version cannot read is kept as it came, for a later one, and never taken for deleted.
        val unread = mutableListOf<DocEntity>()

        for (change in changes) {
            val data = change.data
            if (change.deleted == true || data == null) continue
            val id = change.id.lowercase()
            fun <T> read(json: JsonObject, type: String, parent: String? = null, work: () -> T): T? =
                runCatching(work).getOrElse { unread += DocEntity(type, id, parent, json.toString()); null }

            when (change.type) {
                Docs.CHILD -> {
                    val json = JsonObject(data + ("id" to JsonPrimitive(id)))
                    read(json, Docs.CHILD) { decodeKeeping(Child.serializer(), json) }?.let(children::add)
                }
                Docs.LESSON -> {
                    val child = data.text("childId") ?: continue
                    val plan = data["plan"] as? JsonObject ?: continue
                    // The outer ids win over those inside.
                    val json = JsonObject(plan + mapOf("id" to JsonPrimitive(id.uppercase()), "childID" to JsonPrimitive(child.uppercase())))
                    if (data.text("kind") == "qaida") read(json, Docs.LESSON) { decodeKeeping(QaidaLessonPlan.serializer(), json) }?.let(qaidaLessons::add)
                    else read(json, Docs.LESSON) { decodeKeeping(QuranLessonPlan.serializer(), json) }?.let(quranLessons::add)
                }
                Docs.ATTEMPT -> {
                    val lesson = uuidOrNull(data.text("lessonId")) ?: continue
                    val result = data["result"] as? JsonObject ?: continue
                    val json = JsonObject(result + ("id" to JsonPrimitive(id.uppercase())))
                    if (data.text("kind") == "qaida") read(json, Docs.ATTEMPT, lesson.toString()) { decodeKeeping(QaidaAttempt.serializer(), json) }?.let { qaidaAttempts += lesson to it }
                    else read(json, Docs.ATTEMPT, lesson.toString()) { decodeKeeping(QuranAttempt.serializer(), json) }?.let { quranAttempts += lesson to it }
                }
                Docs.TRACK -> {
                    val child = uuidOrNull(id.substringBefore(':')) ?: continue
                    val track = data["track"] as? JsonObject ?: continue
                    val kind = id.substringAfter(':')
                    if (kind == "qaida") {
                        // A child's device sends only the page that is open; what is not named stays as it is here.
                        val whole = JsonObject(encodeKeeping(QaidaTrack.serializer(), qaida.now.track(child)) + track)
                        read(whole, Docs.TRACK) { decodeKeeping(QaidaTrack.serializer(), whole) }?.let { qaidaTracks[child] = it }
                    } else {
                        val practice = QuranPractice.of(kind) ?: continue
                        read(track, Docs.TRACK) { decodeKeeping(QuranTrack.serializer(), track) }?.let { quranTracks[practice to child] = it }
                    }
                }
                Docs.COMMENT -> {
                    val attempt = uuidOrNull(data.text("attemptId")) ?: continue
                    val child = uuidOrNull(data.text("childId")) ?: continue
                    val body = data.text("body") ?: continue
                    notes += FamilyComment(uuidOrNull(id) ?: continue, attempt, child, body, FamilyTime.read(data.text("createdAt")) ?: Instant.now())
                }
            }
        }

        people.merge(children, gone[Docs.CHILD].orEmpty())
        // The names lessons carry follow the children as they are now.
        val names = people.now.all.associate { it.id to it.name }
        val lessons = gone[Docs.LESSON].orEmpty()
        val attempts = gone[Docs.ATTEMPT].orEmpty()
        qaida.merge(qaidaLessons.map { it.copy(child = names[it.childID] ?: it.child) }, lessons, qaidaAttempts, attempts, qaidaTracks)
        quran.merge(quranLessons.map { it.copy(child = names[it.childID] ?: it.child) }, lessons, quranAttempts, attempts, quranTracks)
        comments.merge(notes, gone[Docs.COMMENT].orEmpty())
        writer.write(puts = unread, local = false)
    }

    /** Only the page of a child's book, while the rest of the track was changed here later. */
    fun applyPage(child: UUID, page: Int) =
        qaida.merge(emptyList(), emptySet(), emptyList(), emptySet(), mapOf(child to qaida.now.track(child).copy(page = page)))
}

