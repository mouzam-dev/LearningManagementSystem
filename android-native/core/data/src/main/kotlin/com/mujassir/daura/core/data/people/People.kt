package com.mujassir.daura.core.data.people

import android.os.SystemClock
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.DocDao
import com.mujassir.daura.core.data.db.DocEntity
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.db.PrayerDao
import com.mujassir.daura.core.data.json.KeepsUnknown
import com.mujassir.daura.core.data.json.UuidSerializer
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.json.encodeKeeping
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import java.text.Collator
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

/** A child learning with the app. */
@Serializable
data class Child(
    @Serializable(UuidSerializer::class) val id: UUID = UUID.randomUUID(),
    val name: String,
    val age: Int? = null,
    val relation: Relation? = null,
    /** The first place the child learns in. Missing is the Noorani Qaida. */
    val stage: Stage? = null,
    /** Every place the child learns in. */
    val stages: List<Stage>? = null,
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<Child> {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)

    /** In the order of learning. Never empty. */
    val places: List<Stage> get() {
        val kept = stages ?: listOf(stage ?: Stage.Qaida)
        return Stage.entries.filter { it in kept }.ifEmpty { listOf(Stage.Qaida) }
    }

    fun withPlaces(chosen: Set<Stage>): Child {
        val sorted = Stage.entries.filter { it in chosen }.ifEmpty { listOf(Stage.Qaida) }
        return copy(stage = sorted.first(), stages = sorted)
    }

    /** Short, for buttons and titles. */
    val firstName: String get() = name.trim().substringBefore(' ')
}

@Serializable
enum class Relation(val title: String) {
    @SerialName("son") Son("Son"),
    @SerialName("daughter") Daughter("Daughter"),
}

@Serializable
enum class Stage(val key: String, val title: String, val short: String) {
    @SerialName("qaida") Qaida("qaida", "Noorani Qaida", "Qaida"),
    @SerialName("nazra") Nazra("nazra", "Nazra Quran", "Nazra"),
    @SerialName("hifz") Hifz("hifz", "Practice Hifz", "Hifz");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key }
    }
}

/** What this device is in a family. */
sealed interface FamilyRole {
    data object None : FamilyRole
    data object Parent : FamilyRole
    /** Connected with a parent's code as this child's own device. */
    data class OwnDevice(val child: UUID) : FamilyRole
}

/** Which profile is open on a shared device. */
sealed interface Profile {
    /** The profile screen shows. */
    data object Choosing : Profile
    data object Myself : Profile
    data class OfChild(val id: UUID) : Profile
}

/**
 * Who is using the app now, and what they may see and do. One unchanging picture: screens read [People.who], stores ask
 * [People.now] before they change anything.
 */
data class Who(
    /** Every child kept on this device, by name. Only the sync and the profile screen need it: **a child the sync does not see counts as deleted for the whole family.** */
    val all: List<Child> = emptyList(),
    val role: FamilyRole = FamilyRole.None,
    /** Children with a connected device of their own. */
    val away: Set<UUID> = emptySet(),
    /** The full name on the parent's account. */
    val parentName: String? = null,
    val sharing: Boolean = false,
    /** The parent's check guards Myself and the parent's settings. */
    val locked: Boolean = false,
    val profile: Profile = Profile.Myself,
    /** A parent opened a locked setting from a child's profile. */
    val visiting: Boolean = false,
    /** Chosen by a parent in a practice area. */
    val selected: UUID? = null,
    /** Goes up each time somebody is chosen on the profile screen, so no screen of the last person stays open. */
    val turn: Int = 0,
    /** Why the profile screen came back by itself. */
    val notice: String? = null,
) {
    /** Those who practise on this device, for the profile screen. */
    val here: List<Child> get() = all.filter { it.id !in away }
    val isPaired: Boolean get() = role is FamilyRole.OwnDevice
    /** Sharing is on and there is somebody to share with. */
    val isOn: Boolean get() = sharing && !isPaired && here.isNotEmpty()
    val isChoosing: Boolean get() = isOn && profile == Profile.Choosing
    val isMyself: Boolean get() = !isOn || profile == Profile.Myself
    /** A child's profile is open, or nobody's yet. */
    val isLimited: Boolean get() = isOn && profile != Profile.Myself && !visiting
    /** The child's view: their own device, or their profile. */
    val isChildView: Boolean get() = isPaired || isLimited
    /** Lessons may be planned, changed and deleted. */
    val canPlan: Boolean get() = !isChildView
    /** The one child this view belongs to, whether or not a parent is visiting. */
    val only: UUID? get() = when {
        role is FamilyRole.OwnDevice -> role.child
        isOn && profile is Profile.OfChild -> profile.id
        else -> null
    }
    /** The children shown. */
    val children: List<Child> get() = when {
        isChoosing -> emptyList()
        only != null && !visiting -> all.filter { it.id == only }
        else -> all
    }
    /** The child practising, or null for Myself. */
    val child: Child? get() = (only ?: selected)?.let { id -> all.firstOrNull { it.id == id } }
    /** The places to learn in that are shown. */
    val places: List<Stage> get() = when {
        isChoosing -> emptyList()
        only != null && !visiting -> child?.places ?: Stage.entries
        else -> Stage.entries
    }
    /** Whose prayers, bookmarks, reading place and Today these are (agreed rule A1). */
    val person: String get() = only?.key ?: MYSELF

    fun childrenIn(stage: Stage) = children.filter { stage in it.places }

    companion object { const val MYSELF = "myself" }
}

/** Told when children are renamed or removed, before the change is announced. The lesson stores listen. */
interface PeopleListener {
    fun renamed(child: Child) {}
    /** [local]: removed on this device, so what goes with them is removed here too. */
    fun removed(child: Child, local: Boolean) {}
}

/**
 * The children on this device, the profile that is open, and the device's part in a family. The family feature sets the
 * role; nothing here talks to a server.
 */
@Singleton
class People @Inject constructor(
    private val docs: DocDao,
    private val writer: DocWriter,
    private val settings: AppSettings,
    private val prayers: PrayerDao,
    @AppScope private val scope: CoroutineScope,
) {
    private val state = MutableStateFlow(Who())
    val who: StateFlow<Who> = state
    val now: Who get() = state.value

    private val loaded = CompletableDeferred<Boolean>()
    private val _ready = MutableStateFlow(false)
    /** The children were read. Until then nothing personal shows, and nothing is synced. */
    val ready: StateFlow<Boolean> = _ready
    private val listeners = mutableListOf<PeopleListener>()
    private var leftAt: Long? = null
    private var started = false

    fun listen(listener: PeopleListener) { synchronized(this) { listeners += listener } }

    /** Waits for the children. false: they could not be read, and must not be taken for deleted. */
    suspend fun awaitLoaded(): Boolean = loaded.await()

    /**
     * Once, as the app starts, after the family's part of the device is known: [role] first, because a connected
     * device never has profiles.
     */
    fun start(role: FamilyRole, away: Set<UUID>, parentName: String?) {
        synchronized(this) { if (started) return; started = true }
        scope.launch {
            val rows = runCatching { docs.all(listOf(Docs.CHILD)) }
            val children = rows.getOrDefault(emptyList()).mapNotNull(::read)
            synchronized(this@People) {
                val sharing = settings[SHARING] && role !is FamilyRole.OwnDevice
                val locked = settings[LOCKED]
                state.value = Who(
                    all = children.sorted(), role = role, away = away, parentName = parentName, sharing = sharing, locked = locked,
                    // The app starts in Myself, whoever used it last. With the lock on it may be a child, so it asks.
                    profile = if (sharing && locked) Profile.Choosing else Profile.Myself,
                )
            }
            loaded.complete(rows.isSuccess)
            _ready.value = true
        }
    }

    private fun read(row: DocEntity): Child? =
        runCatching { decodeKeeping(Child.serializer(), DauraJson.parseToJsonElement(row.json) as JsonObject) }.getOrNull()

    private fun row(child: Child) = DocEntity(Docs.CHILD, child.id.key, null, encodeKeeping(Child.serializer(), child).toString())

    private inline fun change(edit: (Who) -> Who): Who = synchronized(this) { edit(state.value).also { state.value = it } }

    // Children

    /** Adds a child, or changes one. A new child is chosen at once. */
    fun save(child: Child) {
        if (!now.canPlan) return
        val new = now.all.none { it.id == child.id }
        change { who ->
            who.copy(all = (who.all.filter { it.id != child.id } + child).sorted(), selected = if (new && who.only == null) child.id else who.selected)
        }
        writer.write(puts = listOf(row(child)), local = true)
        listeners.forEach { it.renamed(child) }
    }

    /** Takes a child off the list, with their tracks. Their lessons stay and show under Myself. */
    fun remove(child: Child) {
        if (!now.canPlan) return
        change { who -> who.copy(all = who.all.filter { it.id != child.id }, selected = who.selected.takeIf { it != child.id }) }
        writer.write(deletes = listOf(Docs.CHILD to child.id.key), local = true)
        forget(child, local = true)
        childrenChanged()
    }

    private fun forget(child: Child, local: Boolean) {
        listeners.forEach { it.removed(child, local) }
        settings.removePerson(child.id.key)
        scope.launch { prayers.deleteAll(child.id.key) }
    }

    /** Takes in children added, changed or removed on another device of the family. */
    fun merge(changed: List<Child>, removed: Set<UUID>) {
        if (changed.isEmpty() && removed.isEmpty()) return
        val gone = now.all.filter { it.id in removed }
        val ids = changed.map { it.id }.toSet() + removed
        change { who ->
            who.copy(all = (who.all.filter { it.id !in ids } + changed).sorted(), selected = who.selected.takeIf { it !in removed })
        }
        writer.write(puts = changed.map(::row), deletes = gone.map { Docs.CHILD to it.id.key }, local = false)
        changed.forEach { child -> listeners.forEach { it.renamed(child) } }
        gone.forEach { forget(it, local = false) }
        childrenChanged()
    }

    /** Whose lessons a practice area shows. null is Myself. */
    fun select(id: UUID?) { change { if (it.only != null) it else it.copy(selected = id) } }

    // The family

    /** The device's part in a family changed, or which children have devices of their own. */
    fun setFamily(role: FamilyRole, away: Set<UUID>, parentName: String?) {
        if (role is FamilyRole.OwnDevice && now.sharing) settings.remove(SHARING)
        change { who ->
            val paired = role is FamilyRole.OwnDevice
            who.copy(role = role, away = away, parentName = parentName, sharing = who.sharing && !paired,
                profile = if (paired) Profile.Myself else who.profile, visiting = who.visiting && !paired, selected = if (paired) null else who.selected)
        }
        childrenChanged()
    }

    // Profiles

    /** The parent is using the app now and stays in Myself. The lock is a choice of its own, made after this. */
    fun share() {
        if (now.isPaired) return
        settings[SHARING] = true
        settings[LOCKED] = false
        change { it.copy(sharing = true, locked = false, profile = Profile.Myself) }
    }

    /** Only after the parent's check. */
    fun stopSharing() {
        settings.remove(SHARING)
        change { it.copy(sharing = false, profile = Profile.Myself, visiting = false, notice = null) }
    }

    /** Only after the parent's check, both ways. */
    fun setLocked(locked: Boolean) {
        settings[LOCKED] = locked
        change { it.copy(locked = locked) }
    }

    /** Back to the profile screen. */
    fun choose(notice: String? = null) {
        change { if (!it.isOn) it else it.copy(profile = Profile.Choosing, visiting = false, selected = null, notice = notice) }
    }

    /** Only after the parent's check. */
    fun openMyself() {
        change { if (!it.isOn) it else it.copy(profile = Profile.Myself, visiting = false, selected = null, notice = null, turn = it.turn + 1) }
    }

    fun open(child: Child) {
        change { who ->
            if (!who.isOn || who.here.none { it.id == child.id }) who
            else who.copy(profile = Profile.OfChild(child.id), visiting = false, selected = null, notice = null, turn = who.turn + 1)
        }
    }

    /**
     * Android stopped the app and brings the same task back: a child's profile opens again. Never a locked Myself.
     */
    fun restore(child: UUID?) {
        if (child != null) change { who ->
            if (who.isOn && who.turn == 0 && who.here.any { it.id == child }) who.copy(profile = Profile.OfChild(child)) else who
        }
    }

    /** Only after the parent's check. */
    fun beginVisit() { change { if (it.isOn && it.profile is Profile.OfChild) it.copy(visiting = true) else it } }
    fun endVisit() { change { if (it.visiting) it.copy(visiting = false) else it } }

    private fun childrenChanged() {
        change { who ->
            if (!who.sharing || who.isPaired) return@change who
            val profile = who.profile
            when {
                who.here.isEmpty() -> who.copy(profile = Profile.Myself, visiting = false)
                profile is Profile.OfChild && who.here.none { it.id == profile.id } -> who.copy(
                    profile = Profile.Choosing, visiting = false, selected = null,
                    notice = who.all.firstOrNull { it.id == profile.id }
                        ?.let { "${it.firstName} has their own device now. What was practised here is kept." }
                        ?: "That child was removed by a parent. The lessons made for them are kept.",
                )
                else -> who
            }
        }
    }

    fun wentToBackground(at: Long = SystemClock.elapsedRealtime()) { if (leftAt == null) leftAt = at }

    /** The parent's view closes after a minute away, if it is locked. A child's stays, however long. */
    fun cameBack(at: Long = SystemClock.elapsedRealtime()) {
        val left = leftAt ?: return
        leftAt = null
        val who = now
        if (!who.isOn || !who.locked || at - left <= GRACE) return
        if (who.visiting) endVisit()
        if (who.profile == Profile.Myself) choose()
    }

    private fun List<Child>.sorted(): List<Child> = sortedWith(compareBy(Collator.getInstance()) { it.name })

    companion object {
        val SHARING = setting("profiles.on", false)
        val LOCKED = setting("profiles.locked", false)
        private const val GRACE = 60_000L
    }
}
