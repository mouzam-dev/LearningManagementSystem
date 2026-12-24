package com.mujassir.daura.feature.family

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.family.FamilyApi
import com.mujassir.daura.core.data.family.FamilyError
import com.mujassir.daura.core.data.family.FamilyPush
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.design.Links
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** This phone's address for notifications, where the build has a Firebase project. Without one everything here does nothing. */
@Singleton
class Push @Inject constructor(
    @ApplicationContext private val context: Context, private val session: FamilySession, private val api: FamilyApi, @AppScope private val scope: CoroutineScope,
) : FamilyPush {
    val isSetUp = listOf(BuildConfig.FIREBASE_PROJECT, BuildConfig.FIREBASE_APP, BuildConfig.FIREBASE_KEY, BuildConfig.FIREBASE_SENDER).all { it.isNotBlank() }

    /** Safe to call again. false: no push in this build. */
    @Synchronized
    fun start(): Boolean {
        if (!isSetUp) return false
        if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context, FirebaseOptions.Builder().setProjectId(BuildConfig.FIREBASE_PROJECT)
            .setApplicationId(BuildConfig.FIREBASE_APP).setApiKey(BuildConfig.FIREBASE_KEY).setGcmSenderId(BuildConfig.FIREBASE_SENDER).build())
        return true
    }

    /** The address can change, so it is told at every start. */
    override fun register() { scope.launch { quietly { if (start()) tell(FirebaseMessaging.getInstance().token.await()) } } }

    override fun forget() { scope.launch { quietly { if (start()) FirebaseMessaging.getInstance().deleteToken().await() } } }

    suspend fun tell(token: String) {
        session.awaitStarted()
        val key = session.key ?: return
        try { api.tell("POST", "v1/push", key, Address(token)) } catch (_: FamilyError) { /* At the next start. */ }
    }

    private suspend fun quietly(work: suspend () -> Unit) {
        // A phone without Google Play services, or no connection.
        try { work() } catch (error: Exception) { Log.i("Daura", "No address for notifications: ${error.message}") }
    }

    @Serializable private class Address(val token: String, val provider: String = "fcm", val environment: String = "production")
}

/** What the family service tells this phone. The app makes the notification itself, so that it suits who is using the app. */
@AndroidEntryPoint
class MessagingService : FirebaseMessagingService() {
    @Inject lateinit var push: Push
    @Inject lateinit var alerts: FamilyAlerts
    @Inject lateinit var background: BackgroundSync

    override fun onCreate() {
        super.onCreate()
        push.start()
    }

    override fun onNewToken(token: String) { runBlocking { withTimeoutOrNull(9_000) { push.tell(token) } } }

    override fun onMessageReceived(message: RemoteMessage) {
        runBlocking { withTimeoutOrNull(9_000) { alerts.show(message.data) } }
        background.soon()
    }
}

/** The notifications about a family's lessons. */
@Singleton
class FamilyAlerts @Inject constructor(@ApplicationContext private val context: Context, private val session: FamilySession, private val people: People) {
    /** Set by the app as it comes and goes: nothing pops up over the app itself. */
    @Volatile var inFront = false

    val allowed: Boolean get() = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private enum class Channel(val id: String, val title: String) {
        Lesson("family-lesson", "Lesson finished"), Weekly("family-weekly", "Weekly summary"), Note("family-note", "Notes from a parent")
    }

    suspend fun show(data: Map<String, String>) {
        val title = data["title"]?.takeIf { it.isNotBlank() } ?: return // only something to fetch
        session.awaitStarted()
        people.awaitLoaded()
        val role = session.now.role
        val channel = when (data["kind"]) {
            "attempt" -> Channel.Lesson.takeIf { role == FamilyRole.Parent }
            "weekly" -> Channel.Weekly.takeIf { role == FamilyRole.Parent }
            "comment" -> Channel.Note.takeIf { role is FamilyRole.OwnDevice }
            else -> null
        } ?: return
        if (inFront || !allowed) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(channel.id, channel.title, NotificationManager.IMPORTANCE_DEFAULT))

        // On a shared phone a child may be holding it: whose result it is and how it went are for the parent.
        val who = people.now
        val hidden = role == FamilyRole.Parent && (who.isLimited || who.visiting)
        val general = if (channel == Channel.Weekly) "This week in Daura" else if (channel == Channel.Note) "A note on your lesson" else "A lesson was finished"
        val body = if (hidden) "Open Myself in Daura to see it." else data["body"].orEmpty()
        val tag = data["attemptId"] ?: channel.id
        manager.notify(tag, channel.ordinal + ID, build(channel, if (hidden) general else title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open(data, tag))
            // Over the lock screen only what it is about.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(build(channel, general).build()).build())
    }

    private fun build(channel: Channel, title: String) = NotificationCompat.Builder(context, channel.id)
        .setSmallIcon(R.drawable.ic_family_alert).setContentTitle(title).setAutoCancel(true).setCategory(Notification.CATEGORY_SOCIAL)

    /** Only a finished lesson opens something; the others open the app. */
    private fun open(data: Map<String, String>, tag: String): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        link(data)?.let { intent.setAction(Intent.ACTION_VIEW).setData(Uri.parse(it)) }
        return PendingIntent.getActivity(context, tag.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val ID = 6100

        fun link(data: Map<String, String>): String? {
            if (data["kind"] != "attempt") return null
            val lesson = data["lessonId"] ?: return null
            val parts = listOfNotNull("kind" to (data["practice"] ?: "qaida"), "lesson" to lesson, data["attemptId"]?.let { "attempt" to it })
            return Links.to("result") + "?" + parts.joinToString("&") { (name, value) -> "$name=${java.net.URLEncoder.encode(value, "UTF-8")}" }
        }
    }
}
