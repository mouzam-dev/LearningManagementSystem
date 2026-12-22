package com.mujassir.daura.core.data.db

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/**
 * Writes the stores' records in the order they were changed. The stores keep their lists in memory and change them at
 * once; the database follows.
 */
@Singleton
class DocWriter @Inject constructor(private val dao: DocDao, @AppScope scope: CoroutineScope) {
    private class Batch(
        val puts: List<DocEntity>, val deletes: List<Pair<String, String>>, val edits: List<EditEntity>, val done: CompletableDeferred<Unit>?,
    )

    private val queue = Channel<Batch>(Channel.UNLIMITED)
    private val _edits = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)

    /** Something shared was edited here. The family sync listens. */
    val edits: SharedFlow<Unit> = _edits

    init {
        scope.launch {
            for (batch in queue) {
                runCatching { dao.write(batch.puts, batch.deletes, batch.edits) }
                    .onFailure { Log.e("Daura", "A change could not be saved", it) }
                batch.done?.complete(Unit)
                if (batch.edits.isNotEmpty()) _edits.tryEmit(Unit)
            }
        }
    }

    /** [local]: edited on this device, so the sync has to send it. false for what the sync brought. */
    fun write(puts: List<DocEntity> = emptyList(), deletes: List<Pair<String, String>> = emptyList(), local: Boolean) {
        if (puts.isEmpty() && deletes.isEmpty()) return
        val now = System.currentTimeMillis()
        val edits = if (!local) emptyList() else
            (puts.map { it.type to it.id } + deletes).filter { it.first in Docs.SHARED }.map { EditEntity(it.first, it.second, now) }
        queue.trySend(Batch(if (local) puts.map { it.copy(edited = now) } else puts, deletes, edits, null))
    }

    /** Waits until everything changed so far is in the database. */
    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        queue.send(Batch(emptyList(), emptyList(), emptyList(), done))
        done.await()
    }
}

/** The types of records in the `docs` table. */
object Docs {
    const val CHILD = "child"
    const val LESSON = "lesson"
    const val ATTEMPT = "attempt"
    const val TRACK = "track"
    const val COMMENT = "comment"
    /** Nazra and Hifz quizzes stay on this device (rule A11). */
    const val QUIZ = "quiz"
    /** A Qaida lesson closed before its end; its id is the lesson's. Never shared. */
    const val UNFINISHED = "unfinished"
    val SHARED = setOf(CHILD, LESSON, ATTEMPT, TRACK, COMMENT)
}
