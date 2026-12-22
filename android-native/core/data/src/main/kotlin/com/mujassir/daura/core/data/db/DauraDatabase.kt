package com.mujassir.daura.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * One record of the app: a child, lesson, attempt, track, comment, quiz or unfinished attempt. Its content is the same
 * JSON the family service and the iPhone app use, one row each, so that a record that cannot be read never harms others.
 */
@Entity(tableName = "docs", primaryKeys = ["type", "id"], indices = [Index("type", "parent")])
data class DocEntity(
    val type: String,
    val id: String,
    /** An attempt's lesson. */
    val parent: String? = null,
    val json: String,
    /** When it was last edited on this device, in milliseconds. 0 when it came from another device. */
    @ColumnInfo(defaultValue = "0") val edited: Long = 0,
)

data class DocHead(val type: String, val id: String, val parent: String?)

/** The latest edit of a shared record made here and not yet sent, also for one that was deleted. */
@Entity(tableName = "edits", primaryKeys = ["type", "id"])
data class EditEntity(val type: String, val id: String, val at: Long)

/** What one person ticked on one day. `prayers` is a list with commas; "excused" stands for an excused day. */
@Entity(tableName = "prayer_log", primaryKeys = ["person", "day"])
data class PrayerDayEntity(val person: String, val day: String, val prayers: String)

/** What the sync knows about one record on the service. */
@Entity(tableName = "sync_known", primaryKeys = ["type", "id"])
data class SyncKnownEntity(val type: String, val id: String, val stamp: String, val child: String, val lesson: String? = null)

/** Small state that belongs together with the records, such as the sync's cursor. */
@Entity(tableName = "state")
data class StateEntity(@androidx.room.PrimaryKey val key: String, val value: String)

@Dao
interface DocDao {
    @Query("SELECT * FROM docs WHERE type IN (:types)") suspend fun all(types: List<String>): List<DocEntity>
    @Query("SELECT * FROM docs WHERE type = :type AND id = :id") suspend fun one(type: String, id: String): DocEntity?
    @Upsert suspend fun put(docs: List<DocEntity>)
    @Query("DELETE FROM docs WHERE type = :type AND id = :id") suspend fun delete(type: String, id: String)
    @Upsert suspend fun edited(edits: List<EditEntity>)
    @Query("SELECT * FROM edits") suspend fun edits(): List<EditEntity>
    /** Only when nothing newer was edited meanwhile. */
    @Query("DELETE FROM edits WHERE type = :type AND id = :id AND at <= :at") suspend fun settle(type: String, id: String, at: Long)
    @Query("DELETE FROM edits") suspend fun clearEdits()
    @Query("SELECT * FROM edits WHERE type = :type AND id = :id") suspend fun edit(type: String, id: String): EditEntity?
    /**
     * Forgets what was deleted here while the device was in no family. Deleting on a device of one's own is no wish to delete
     * it for a family joined later.
     */
    @Query("DELETE FROM edits WHERE NOT EXISTS (SELECT 1 FROM docs WHERE docs.type = edits.type AND docs.id = edits.id)") suspend fun forgetDeletions()
    /** Which records there are, without their content. */
    @Query("SELECT type, id, parent FROM docs WHERE type IN (:types)") suspend fun heads(types: List<String>): List<DocHead>
    @Query("SELECT * FROM docs WHERE type = :type AND parent = :parent") suspend fun under(type: String, parent: String): List<DocEntity>

    /** A record and the time of its edit are written together or not at all. */
    @Transaction
    suspend fun write(puts: List<DocEntity>, deletes: List<Pair<String, String>>, edits: List<EditEntity>) {
        put(puts)
        for ((type, id) in deletes) delete(type, id)
        edited(edits)
    }
}

@Dao
interface PrayerDao {
    @Query("SELECT * FROM prayer_log WHERE person = :person") fun days(person: String): Flow<List<PrayerDayEntity>>
    @Query("SELECT * FROM prayer_log WHERE person = :person AND day = :day") suspend fun day(person: String, day: String): PrayerDayEntity?
    @Upsert suspend fun put(day: PrayerDayEntity)
    @Query("DELETE FROM prayer_log WHERE person = :person AND day = :day") suspend fun delete(person: String, day: String)
    @Query("DELETE FROM prayer_log WHERE person = :person") suspend fun deleteAll(person: String)
}

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_known") suspend fun known(): List<SyncKnownEntity>
    @Upsert suspend fun know(records: List<SyncKnownEntity>)
    @Query("DELETE FROM sync_known WHERE type = :type AND id = :id") suspend fun forget(type: String, id: String)
    /** What went with a child or a lesson. */
    @Query("DELETE FROM sync_known WHERE child = :child") suspend fun forgetChild(child: String)
    @Query("DELETE FROM sync_known WHERE lesson = :lesson") suspend fun forgetLesson(lesson: String)
    @Query("SELECT * FROM sync_known WHERE type = :type") suspend fun known(type: String): List<SyncKnownEntity>
    @Query("SELECT * FROM sync_known WHERE type = :type AND id = :id") suspend fun known(type: String, id: String): SyncKnownEntity?
    @Query("DELETE FROM sync_known") suspend fun forgetAll()
    @Query("SELECT value FROM state WHERE `key` = :key") suspend fun state(key: String): String?
    @Upsert suspend fun setState(state: StateEntity)
    @Query("DELETE FROM state WHERE `key` = :key") suspend fun clearState(key: String)
}

@Database(
    entities = [DocEntity::class, EditEntity::class, PrayerDayEntity::class, SyncKnownEntity::class, StateEntity::class],
    version = 1,
)
abstract class DauraDatabase : RoomDatabase() {
    abstract fun docs(): DocDao
    abstract fun prayers(): PrayerDao
    abstract fun sync(): SyncDao
}
