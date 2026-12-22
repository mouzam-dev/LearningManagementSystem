package com.mujassir.daura.core.data.family

import android.util.Log
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.DocDao
import com.mujassir.daura.core.data.db.DocEntity
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.KeepsUnknown
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.json.encodeKeeping
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.Id
import com.mujassir.daura.core.data.lessons.Time
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.PeopleListener
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

/** A parent's note on an attempt. */
@Serializable
data class FamilyComment(
    val id: Id = UUID.randomUUID(), val attempt: Id, val child: Id, val body: String, val date: Time = Instant.now(),
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<FamilyComment> {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)
}

/** The comments kept on this device. Written on a parent's, read on the child's. */
@Singleton
class FamilyComments @Inject constructor(private val dao: DocDao, private val writer: DocWriter, private val people: People, @AppScope scope: CoroutineScope) : PeopleListener {
    private val _all = MutableStateFlow<List<FamilyComment>>(emptyList())
    /** Oldest first. */
    val all: StateFlow<List<FamilyComment>> = _all

    private val loading = scope.async {
        runCatching { dao.all(listOf(Docs.COMMENT)) }.onSuccess { rows ->
            val kept = rows.mapNotNull { row ->
                runCatching { decodeKeeping(FamilyComment.serializer(), DauraJson.parseToJsonElement(row.json) as JsonObject) }.getOrNull()
            }
            synchronized(this@FamilyComments) { _all.value = kept.sortedBy { it.date } }
        }.onFailure { Log.e("Daura", "The comments could not be read", it) }.isSuccess
    }

    init { people.listen(this) }

    suspend fun awaitLoaded(): Boolean = loading.await()

    /** Only a signed-in parent writes, and not from a child's profile. */
    val canWrite: Boolean get() = people.now.let { it.canPlan && it.role == FamilyRole.Parent }

    @Synchronized
    fun save(attempt: UUID, child: UUID, text: String): Boolean {
        val body = clean(text)
        if (!canWrite || body.isEmpty()) return false
        put(listOf(FamilyComment(attempt = attempt, child = child, body = body)), local = true)
        return true
    }

    @Synchronized
    fun delete(id: UUID) { if (canWrite) drop(setOf(id), local = true) }

    /** Takes back a deletion. A comment deleted on the service stays deleted there, so this is a new one. */
    @Synchronized
    fun restore(comment: FamilyComment) { if (canWrite) put(listOf(comment.copy(id = UUID.randomUUID())), local = true) }

    /** Takes in comments written or deleted on another device. */
    @Synchronized
    fun merge(changed: List<FamilyComment>, removed: Set<UUID>) {
        drop(removed, local = false)
        put(changed, local = false)
    }

    @Synchronized
    override fun removed(child: Child, local: Boolean) = drop(_all.value.filter { it.child == child.id }.map { it.id }.toSet(), local = false)

    private fun put(comments: List<FamilyComment>, local: Boolean) {
        if (comments.isEmpty()) return
        val ids = comments.map { it.id }.toSet()
        _all.value = (_all.value.filter { it.id !in ids } + comments).sortedBy { it.date }
        writer.write(puts = comments.map { DocEntity(Docs.COMMENT, it.id.key, it.attempt.key, encodeKeeping(FamilyComment.serializer(), it).toString()) }, local = local)
    }

    private fun drop(ids: Set<UUID>, local: Boolean) {
        val gone = _all.value.filter { it.id in ids }
        if (gone.isEmpty()) return
        _all.value = _all.value.filter { it.id !in ids }
        writer.write(deletes = gone.map { Docs.COMMENT to it.id.key }, local = local)
    }

    companion object {
        const val LIMIT = 1000
        /** As the service counts: at most 1000, never half an emoji. */
        fun clean(text: String): String {
            val short = text.trim().take(LIMIT)
            return if (short.isNotEmpty() && short.last().isHighSurrogate()) short.dropLast(1) else short
        }
    }
}
