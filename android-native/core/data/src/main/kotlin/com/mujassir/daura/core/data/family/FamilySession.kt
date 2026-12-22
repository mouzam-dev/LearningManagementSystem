package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.db.StateEntity
import com.mujassir.daura.core.data.db.SyncDao
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.setting
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What this device is in the family, and what the service last said about it. */
data class FamilyState(
    /** The app was built with a service to talk to. */
    val isSetUp: Boolean = false,
    val role: FamilyRole = FamilyRole.None,
    val info: FamilyInfo? = null,
) {
    val isParent get() = role == FamilyRole.Parent
    /** A parent agrees before anything about a child is kept on the service. */
    val needsConsent get() = isParent && info?.family?.consentAt == null
    /** A parent's device with the family ready. */
    val managesChildren get() = isSetUp && isParent && !needsConsent
    /** Voices leave the device only when a parent has turned this on; camera clips go with them. */
    val recordingsOn get() = info?.family?.recordings ?: false
    val videosOn get() = recordingsOn && info?.family?.videos ?: false
    fun devicesOf(child: UUID) = info?.devicesOf(child).orEmpty()
}

/** The key, the role and the last answer about the family, kept across restarts. [Family] and [FamilySync] change them. */
@Singleton
class FamilySession @Inject constructor(
    private val vault: KeyVault, private val settings: AppSettings, private val people: People, private val store: SyncDao, private val address: FamilyAddress,
) {
    private val _state = MutableStateFlow(FamilyState(isSetUp = address.isSetUp))
    val state: StateFlow<FamilyState> = _state
    val now get() = _state.value

    @Volatile var key: String? = null
        private set
    private val started = CompletableDeferred<Unit>()

    /** Once, as the app starts, off the main thread. Then [people] can start. */
    suspend fun start() {
        val saved = if (address.isSetUp) vault.read() else null
        val child = uuidOrNull(settings[CHILD])
        val role = when {
            saved == null -> FamilyRole.None
            child != null -> FamilyRole.OwnDevice(child)
            settings[ROLE] == "parent" -> FamilyRole.Parent
            else -> FamilyRole.None
        }
        if (role == FamilyRole.None) {
            // Without its key (after a backup was put back, say) the device is on its own again.
            if (saved != null) vault.delete()
            settings.remove(ROLE)
            settings.remove(CHILD)
        } else {
            key = saved
        }
        val info = if (role == FamilyRole.None) null else runCatching { store.state(INFO)?.let { DauraJson.decodeFromString(FamilyInfo.serializer(), it) } }.getOrNull()
        _state.update { it.copy(role = role, info = info) }
        tellConsent()
        people.start(role, away(info), parentName(info))
        started.complete(Unit)
    }

    suspend fun awaitStarted() = started.await()

    /** The device joined a family. */
    suspend fun enter(key: String, role: FamilyRole, info: FamilyInfo?) {
        vault.write(key)
        if (role is FamilyRole.OwnDevice) { settings[CHILD] = role.child.key; settings.remove(ROLE) } else { settings[ROLE] = "parent"; settings.remove(CHILD) }
        this.key = key
        keep(info, role)
    }

    /** Nothing on the device is deleted. */
    suspend fun leave() {
        key = null
        vault.delete()
        settings.remove(ROLE)
        settings.remove(CHILD)
        keep(null, FamilyRole.None)
    }

    suspend fun keep(info: FamilyInfo?, role: FamilyRole = now.role) {
        _state.update { it.copy(role = role, info = info) }
        tellConsent()
        people.setFamily(role, away(info), parentName(info))
        if (info == null) store.clearState(INFO) else store.setState(StateEntity(INFO, info.toJson()))
    }

    private fun tellConsent() { settings[Settings.familyConsentMissing] = now.needsConsent }

    private fun away(info: FamilyInfo?) = info?.devices.orEmpty().mapNotNull { uuidOrNull(it.childId) }.toSet()
    private fun parentName(info: FamilyInfo?) = info?.account?.name?.takeIf { it.isNotBlank() }

    private companion object {
        val ROLE = setting("family.role", "")
        val CHILD = setting("family.child", "")
        const val INFO = "family.info"
    }
}
