package com.mujassir.daura.feature.family

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.people.ParentCheck
import com.mujassir.daura.core.data.people.People
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The parent's check: the phone's own prompt for a fingerprint, a face or the screen lock. The app only learns yes or no and
 * keeps no PIN of its own.
 */
@Singleton
class ScreenLockCheck @Inject constructor(@ApplicationContext private val context: Context, private val people: People, private val messages: AppMessages) :
    ParentCheck, Application.ActivityLifecycleCallbacks {
    private val front = MutableStateFlow<FragmentActivity?>(null)
    private var asked: CompletableDeferred<Boolean>? = null
    /** The activity the prompt belongs to. */
    private var shownOn: FragmentActivity? = null

    init { (context as Application).registerActivityLifecycleCallbacks(this) }

    override val available: Boolean get() = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    override suspend fun ask(): Boolean {
        if (!people.now.locked) return true
        if (available) return verify()
        // Myself stays closed until there is a screen lock again.
        messages.show("For parents", NO_LOCK)
        return false
    }

    /** Asks also when the lock is off, as when it is turned on. A new question takes the place of one still open. */
    suspend fun verify(): Boolean = withContext(Dispatchers.Main.immediate) {
        if (!available) return@withContext false
        // A link may still be opening the app.
        val activity = withTimeoutOrNull(5_000) { front.filterNotNull().first() } ?: return@withContext false
        asked?.complete(false)
        val answer = CompletableDeferred<Boolean>()
        asked = answer
        val prompt = prompt(activity)
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("For parents").setSubtitle("Open the parent’s part of Daura.").setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build())
        try { answer.await() } finally {
            if (asked === answer) { asked = null; shownOn = null }
            // Left without an answer: the prompt goes with the screen that asked.
            if (!answer.isCompleted) prompt.cancelAuthentication()
        }
    }

    private fun prompt(activity: FragmentActivity): BiometricPrompt {
        shownOn = activity
        return BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { asked?.complete(true) }
            override fun onAuthenticationError(code: Int, text: CharSequence) { asked?.complete(false) }
        })
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        // Turned while the prompt was open: its answer comes to the new activity.
        if (activity is FragmentActivity && asked != null) prompt(activity)
    }
    override fun onActivityResumed(activity: Activity) { if (activity is FragmentActivity) front.value = activity }
    override fun onActivityPaused(activity: Activity) { if (front.value === activity) front.value = null }
    override fun onActivityDestroyed(activity: Activity) { if (activity === shownOn && !activity.isChangingConfigurations) asked?.complete(false) }
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}

    companion object { const val NO_LOCK = "Set a screen lock in this phone’s Settings first, then come back." }
}
