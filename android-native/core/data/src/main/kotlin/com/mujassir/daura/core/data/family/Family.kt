package com.mujassir.daura.core.data.family

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.family.FamilyRecords.text
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The phone's own name and kind, for the list of connected devices. */
interface DeviceName { val name: String }

@Singleton
class PhoneName @Inject constructor(@ApplicationContext private val context: Context) : DeviceName {
    override val name: String get() =
        (runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL).trim().take(80)
}

/** A phone's address for notifications was given up, or has to be told again. The family feature's Firebase part does it. */
interface FamilyPush {
    /** The device is in a family: its address goes to the service. Does nothing where push is not set up. */
    fun register()
    /** The device left: nothing more comes for the family. */
    fun forget()
}

/**
 * Everything a person does with the family: signing in, consent, connecting devices, a second parent, the switches, and
 * leaving. Each call reaches the service and throws a [FamilyError], whose message is for people. Nothing here ever deletes
 * a lesson or a result on the device.
 */
@Singleton
class Family @Inject constructor(
    private val api: FamilyApi, private val session: FamilySession, private val sync: FamilySync, private val recordings: FamilyRecordings, private val merge: FamilyMerge,
    private val messages: AppMessages, private val settings: AppSettings, private val device: DeviceName, private val push: FamilyPush, @AppScope private val scope: CoroutineScope,
) {
    val state: StateFlow<FamilyState> = session.state
    val now get() = session.now
    val status: StateFlow<SyncStatus> = sync.status

    private val _options = MutableStateFlow(FamilySignInOptions())
    val options: StateFlow<FamilySignInOptions> = _options

    // Syncing

    /** Sends and fetches. true when it reached the service. Never throws: the status says what went wrong. */
    suspend fun sync(): Boolean = try {
        sync.run().also { if (it) recordings.start() }
    } catch (error: FamilyError) {
        if (error.isSignedOut) keyRefused() else if (error.reason == "consent_required") refresh()
        false
    }

    suspend fun finishRecordings() { recordings.start()?.join() }

    /** Fetches the family, and says the time zone so that the weekly summary comes on Sunday evening here, also after the clocks change. */
    private suspend fun load() {
        session.awaitStarted()
        val key = session.key ?: return
        val zone = ZoneId.systemDefault()
        val mark = "${zone.id}|${zone.rules.getOffset(Instant.now())}"
        val tellZone = now.isParent && (now.info?.family?.timeZone != zone.id || settings[ZONE] != mark)
        val info: FamilyInfo = if (tellZone) api.send("PATCH", "v1/family", key, Update(timeZone = zone.id)) else api.get("v1/family", key)
        if (tellZone) settings[ZONE] = mark
        kept(key, info)
    }

    /** Not when the device left or changed families while the answer was on its way. */
    private suspend fun kept(key: String, info: FamilyInfo) {
        if (session.key != key) return
        // The family is another one, or its data was deleted: what was known of the service means nothing now.
        val before = now.info?.family
        if (now.isParent && before != null && (before.id != null && before.id != info.family.id || before.consentAt != null && info.family.consentAt == null)) sync.reset()
        session.keep(info)
    }

    /** The same, quietly, for when the app opens. */
    suspend fun refresh() {
        try { load() } catch (error: FamilyError) { if (error.isSignedOut) keyRefused() }
    }

    // A parent signs in

    suspend fun loadOptions() { if (now.isSetUp) runCatching { _options.value = api.get("v1/auth/options", null) } }

    suspend fun signInWithGoogle(token: String) = signedIn(api.send("POST", "v1/auth/google", null, Google(token, device.name)))
    suspend fun sendCode(email: String) = api.tell("POST", "v1/auth/email/start", null, mapOf("email" to email.trim()))
    suspend fun signInWithEmail(email: String, code: String) = signedIn(api.send("POST", "v1/auth/email/verify", null, Email(email.trim(), code.trim(), device.name)))

    private suspend fun signedIn(answer: FamilySignedIn) = finish {
        sync.reset()
        session.enter(answer.token, FamilyRole.Parent, null)
        // The key is good; what the family looks like can also come later.
        refresh()
        push.register()
        scope.launch { sync() }
    }

    /** The parent agrees to the children's results being kept on the service. Then what is on this device is sent. */
    suspend fun agree() = finish {
        update(Update(consent = true, timeZone = ZoneId.systemDefault().id))
        push.register()
        scope.launch { sync() }
    }

    suspend fun setRecordings(on: Boolean) = finish { update(Update(recordings = on)); scope.launch { sync() } }
    /** The service turns the voice on with it, and video off with the voice. */
    suspend fun setVideos(on: Boolean) = finish { update(Update(videos = on)); scope.launch { sync() } }

    private suspend fun update(update: Update) {
        val key = session.key ?: return
        kept(key, withKey { api.send("PATCH", "v1/family", key, update) })
    }

    suspend fun setAlerts(lessons: Boolean? = null, weekly: Boolean? = null) = finish {
        val answer: AccountAnswer = withKey { api.send("PATCH", "v1/account", session.key, Alerts(lessons, weekly)) }
        now.info?.let { session.keep(it.copy(account = answer.account)) }
    }

    // Children's devices

    /** A code for one child's own device, good once and for a few minutes. */
    suspend fun connectCode(child: UUID): FamilyPairing {
        // The child has to be on the service before a device can be theirs.
        sync()
        return withKey { api.send("POST", "v1/children/${child.key}/pairing", session.key, Nothing()) }
    }

    /** One that had already left counts as disconnected. */
    suspend fun disconnect(device: FamilyInfo.ConnectedDevice) = finish {
        try { withKey { api.delete("v1/devices/${device.id}", session.key) } } catch (error: FamilyError.Server) { if (error.status != 404) throw error }
        refresh()
        // What the child did there since the last sync.
        scope.launch { sync() }
    }

    /** Makes this the child's phone with the code from a parent's. No email and no password. */
    suspend fun connect(code: String) = finish {
        val paired: FamilyPaired = api.send("POST", "v1/pair", null, Pair(code, device.name))
        val id = uuidOrNull(paired.child.text("id")) ?: throw FamilyError.Server(500, "server_error", "Something went wrong. Try again.")
        sync.reset()
        // The child is on the device from the first moment, before the first sync.
        merge.apply(listOf(FamilyChange("child", id.key, data = paired.child)))
        session.enter(paired.key, FamilyRole.OwnDevice(id), FamilyInfo("child", family = paired.family, child = paired.child))
        push.register()
        // Their lessons follow, without anyone waiting on the code.
        scope.launch { sync() }
    }

    // A second parent

    suspend fun invite(): FamilyInvite = withKey { api.send("POST", "v1/family/invites", session.key, Nothing()) }

    suspend fun join(code: String) = finish {
        withKey { api.tell("POST", "v1/family/join", session.key, mapOf("code" to code.trim())) }
        sync.reset()
        load()
        push.register()
        scope.launch { sync() }
    }

    suspend fun remove(member: FamilyInfo.Member) = finish {
        withKey { api.delete("v1/family/members/${member.id}", session.key) }
        if (member.me) sync.reset()
        load()
    }

    // Leaving

    /** Works offline too: the session then ends on the service by its age. */
    suspend fun signOut() = finish {
        try { api.tell("POST", "v1/auth/signout", session.key, Nothing()) } catch (_: FamilyError) {}
        leave()
    }

    /** Everything kept on the service for the family. What is on this device stays. */
    suspend fun deleteFamilyData() = finish {
        withKey { api.tell("POST", "v1/family/erase", session.key, mapOf("confirm" to true)) }
        sync.reset()
        load()
    }

    suspend fun deleteAccount() = finish {
        withKey { api.delete("v1/account", session.key) }
        leave()
    }

    /** The service refused the key: the parent's session ended, or a parent disconnected this phone. */
    private suspend fun keyRefused() {
        val role = now.role
        if (role == FamilyRole.None) return
        leave()
        messages.show("Family", if (role is FamilyRole.OwnDevice) "A parent disconnected this phone. What was practised here stays on it."
            else "You were signed out of your family. Sign in again to go on sharing lessons.")
    }

    private suspend fun leave() {
        push.forget()
        session.leave()
        recordings.stop()
        sync.reset()
    }

    /** A key that is refused also ends the session here. */
    private suspend inline fun <T> withKey(call: () -> T): T = try { call() } catch (error: FamilyError) {
        if (error.isSignedOut) keyRefused()
        throw error
    }

    /** What was begun on the service is finished here, also when its screen closes. */
    private suspend fun finish(work: suspend () -> Unit) {
        val job = scope.launchCatching(work)
        job.await().getOrThrow()
    }

    private fun CoroutineScope.launchCatching(work: suspend () -> Unit) = kotlinx.coroutines.CompletableDeferred<Result<Unit>>().also { done ->
        launch { done.complete(runCatching { work() }) }
    }

    @Serializable private class Nothing
    @Serializable private class Google(val idToken: String, val deviceName: String)
    @Serializable private class Email(val email: String, val code: String, val deviceName: String)
    @Serializable private class Pair(val code: String, val name: String, val platform: String = "Android")
    @Serializable private class Update(val consent: Boolean? = null, val recordings: Boolean? = null, val videos: Boolean? = null, val timeZone: String? = null)
    @Serializable private class Alerts(val notifyLessons: Boolean?, val notifyWeekly: Boolean?)
    @Serializable private class AccountAnswer(val account: FamilyAccount)

    private companion object { val ZONE = setting("family.zone", "") }
}
