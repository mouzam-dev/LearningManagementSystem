package com.mujassir.daura.core.data.family

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.*
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

class MemoryVault(var key: String? = null) : KeyVault {
    override fun read() = key
    override fun write(key: String) { this.key = key }
    override fun delete() { key = null }
}

/** One phone with the app's real stores and database, talking to [service]. */
class Phone(val service: FakeService, val vault: MemoryVault = MemoryVault(), database: DauraDatabase? = null, private val file: File = File.createTempFile("settings", ".preferences_pb").also { it.delete() }) {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db = database ?: Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    val writer = DocWriter(db.docs(), scope)
    val settings = AppSettings(PreferenceDataStoreFactory.create(scope = scope) { file }, scope)
    val people = People(db.docs(), writer, settings, db.prayers(), scope)
    val recordings = Recordings(context)
    private val rows = LessonRows(db.docs(), scope)
    val qaida = QaidaLessonStore(rows, writer, people, recordings, scope)
    val quran = QuranLessonStore(rows, writer, people, recordings, scope)
    val comments = FamilyComments(db.docs(), writer, people, scope)
    private val api = FamilyApi(OkHttpClient(), service.address)
    val session = FamilySession(vault, settings, people, db.sync(), service.address)
    private val merge = FamilyMerge(people, qaida, quran, comments, writer)
    val sync = FamilySync(api, session, people, qaida, quran, comments, merge, db.docs(), db.sync(), writer, scope)
    var free = true
    val media = object : FamilyMedia {
        override suspend fun smallVoice(wave: File, into: File): Boolean { into.writeText("aac of ${wave.readText()}"); return true }
        override suspend fun keepVoice(sound: File, into: File): Boolean { into.writeText(sound.readText().removePrefix("aac of ")); return true }
        override suspend fun smallClip(clip: File, into: File): Boolean { into.writeText("small ${clip.readText()}"); return true }
    }
    val transfers = FamilyRecordings(api, session, sync, people, qaida, quran, recordings, db.sync(), media, { free }, context, scope)
    val messages = AppMessages()
    val family = Family(api, session, sync, transfers, merge, messages, settings, object : DeviceName { override val name = "Test phone" },
        object : FamilyPush { override fun register() {} override fun forget() {} }, scope)

    fun start() = apply { runBlocking { session.start(); people.awaitLoaded(); qaida.awaitLoaded(); quran.awaitLoaded(); comments.awaitLoaded() } }

    /** Signed in as a parent of the service's family. */
    fun parent(key: String) = start().apply { runBlocking {
        session.enter(key, FamilyRole.Parent, FamilyInfo("owner", family = FamilyInfo.Settings(service.familyId, consentAt = "2026-12-22T10:00:00.000Z")))
    } }

    fun child(name: String) = Child(name = name, age = 7).also { people.save(it) }
    fun lesson(child: Child, from: String = "a", to: String = "b") = QaidaLessonPlan(child = child.name, childID = child.id, from = from, to = to).also { qaida.save(it) }
    suspend fun edited(type: String, id: UUID, at: Instant) { writer.flush(); db.docs().edited(listOf(com.mujassir.daura.core.data.db.EditEntity(type, id.key, at.toEpochMilli()))) }
    suspend fun unsent(): List<String> { writer.flush(); return db.docs().edits().map { "${it.type}:${it.id}" } }

    fun stop() { scope.cancel(); db.close() }
}
