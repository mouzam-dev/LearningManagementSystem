package com.mujassir.daura.feature.family

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.data.family.Family
import com.mujassir.daura.core.data.family.FamilyComments
import com.mujassir.daura.core.data.family.FamilyError
import com.mujassir.daura.core.data.family.FamilyInfo
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.design.LearningPlace
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Whether to ask for notifications on the next screen that can. */
@Singleton
class AlertAsk @Inject constructor(private val push: Push, private val alerts: FamilyAlerts) {
    val waiting = MutableStateFlow(false)
    fun ask() { if (push.isSetUp && !alerts.allowed) waiting.value = true }
}

/** For the screens of people and the family. Each screen has its own: what it is busy with, and what went wrong. */
@HiltViewModel
class FamilyViewModel @Inject constructor(
    val people: People, val family: Family, val comments: FamilyComments, private val check: ScreenLockCheck, private val alertsToAsk: AlertAsk, private val push: Push, val places: Set<@JvmSuppressWildcards LearningPlace>,
    private val qaida: QaidaLessonStore, private val quran: QuranLessonStore, @ApplicationContext private val context: Context,
) : ViewModel() {
    val who = people.who
    val state = family.state
    val status = family.status
    val options = family.options

    /** What is being done, such as a device's id. null: nothing. */
    var busy by mutableStateOf<String?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
    /** What was finished, for the screen to go on. */
    var done by mutableStateOf<String?>(null)

    fun run(what: String, work: suspend () -> Unit) {
        if (busy != null) return
        busy = what
        problem = null
        done = null
        viewModelScope.launch {
            try {
                work()
                done = what
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (error: FamilyError) {
                problem = error.message
            } catch (error: Exception) {
                Log.e("Daura", "Family: $what", error)
                problem = "Something went wrong. Try again."
            } finally {
                busy = null
            }
        }
    }

    // Opening and pulling down

    fun load() = viewModelScope.launch { refresh() }
    var refreshing by mutableStateOf(false)
        private set
    fun pull() { refreshing = true; viewModelScope.launch { try { refresh() } finally { refreshing = false } } }

    private suspend fun refresh() {
        if (!state.value.isSetUp) return
        if (state.value.role == FamilyRole.None) family.loadOptions() else { family.refresh(); family.sync() }
    }

    // Sharing this phone

    val hasScreenLock get() = check.available
    fun share() = people.share()
    fun stopSharing() { viewModelScope.launch { if (check.ask()) people.stopSharing() } }
    /** Both ways need the parent, so that a child cannot do it. */
    fun setLocked(on: Boolean) { viewModelScope.launch { if (check.verify()) people.setLocked(on) } }
    fun openMyself() { viewModelScope.launch { if (check.ask()) people.openMyself() } }

    // Signing in and out

    val google get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()
    fun signOut() = run("signout") { family.signOut(); forgetGoogle() }
    fun deleteAccount() = run("account") { family.deleteAccount(); forgetGoogle() }
    private suspend fun forgetGoogle() {
        if (google) runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    fun agree() = run("agree") { family.agree(); alertsToAsk.ask() }

    // Alerts

    val pushIsSetUp get() = push.isSetUp
    val alertAsk: StateFlow<Boolean> = alertsToAsk.waiting
    fun askForAlerts() = alertsToAsk.ask()
    fun alertsAnswered() { alertsToAsk.waiting.value = false }

    // Devices

    fun disconnect(devices: List<FamilyInfo.ConnectedDevice>, what: String) = run(what) { devices.forEach { family.disconnect(it) } }
    fun connect(code: String) = run("connect") {
        try { family.connect(code) } catch (error: FamilyError) {
            if (error.reason == "wrong_code") throw FamilyError.Server(404, "wrong_code", WRONG_CODE)
            throw error
        }
        alertsToAsk.ask()
    }

    /** Looks for the child's device every few seconds while the code shows. */
    suspend fun awaitDevice(child: UUID, before: Set<String>) {
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            delay(3_000)
            family.refresh()
            if (state.value.devicesOf(child).any { it.id !in before }) return
        }
    }

    // Children

    fun remove(child: Child) = people.remove(child)

    fun week(child: UUID): Flow<ChildWeek> = combine(qaida.state, quran.state) { some, others ->
        ChildWeek.of(some.lessons.filter { it.childID == child }.flatMap { lesson -> lesson.attempts.map { Practised(it.date, it.seconds) { lesson.complete(it).score.let { score -> score to lesson.passes(score) } } } } +
            others.lessons.filter { it.childID == child }.flatMap { lesson -> lesson.attempts.map { Practised(it.date, it.seconds) { lesson.complete(it).score.let { score -> score to lesson.passes(score) } } } })
    }.flowOn(Dispatchers.Default)

    companion object {
        const val WRONG_CODE = "That code did not work. Codes work once and for a few minutes: ask the parent to make a new one."
    }
}
