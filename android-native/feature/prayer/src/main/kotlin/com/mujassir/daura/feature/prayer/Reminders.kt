package com.mujassir.daura.feature.prayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mujassir.daura.core.data.AppStart
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.core.design.Links
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A notification at each of the five prayers, for the whole phone. Only the next one is ever planned; when it goes off,
 * the one after it is. So they never run out, and nothing old is left after a change of place, time or zone.
 */
@Singleton
class Reminders @Inject constructor(
    @ApplicationContext private val context: Context, private val settings: AppSettings, private val places: PlaceStore, @AppScope private val scope: CoroutineScope,
) : AppStart {
    data class State(
        /** Turned on, and Android lets them show. */
        val on: Boolean = false,
        /** Turned on here, and off in the phone's settings. */
        val blocked: Boolean = false,
        /** They arrive in the right minute. Otherwise Android may keep them a few minutes. */
        val exact: Boolean = true,
    )

    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val lock = Mutex()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** Android may show them: the permission (from Android 13), the app's switch and the channel's own. */
    val allowed: Boolean get() = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
        notifications.areNotificationsEnabled() && notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    val exact: Boolean get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    override fun onAppStart() {
        scope.launch {
            refresh()
            if (settings[Settings.azan]) watch()
            // Also plans as the app starts.
            places.place.filterNotNull().collect { renew() }
        }
    }

    /** The phone's settings may have changed meanwhile. */
    override fun onForeground() {
        places.zoneChanged()
        scope.launch { refresh(); renew() }
    }

    fun refresh() {
        val wanted = settings[Settings.azan]
        _state.value = State(on = wanted && allowed, blocked = wanted && !allowed, exact = exact)
    }

    /** Ask for the permission first. */
    fun turn(on: Boolean) {
        settings[Settings.azan] = on
        scope.launch {
            if (on) { makeChannel(); watch() } else WorkManager.getInstance(context).cancelUniqueWork(WORK)
            refresh()
            renew()
        }
    }

    /**
     * Shows the reminder that is due, if there is one, and plans the next. Called when the alarm goes off, and whenever
     * the plan may be out of date.
     */
    suspend fun renew(now: Instant = Instant.now()) = lock.withLock {
        val due = settings[DUE]
        val late = Duration.between(Instant.ofEpochMilli(due), now)
        val kind = PrayerKind.of(settings[DUE_KIND])
        if (!settings[Settings.azan]) {
            alarms.cancel(intent())
            settings.remove(DUE)
            return@withLock
        }
        // After a long time switched off it is no longer "time for Fajr".
        if (due != 0L && kind != null && !late.isNegative && late <= (if (exact) GRACE else INEXACT_GRACE)) show(kind, Instant.ofEpochMilli(due))
        val next = PrayerTimes.nextReminder(now, places.current())
        settings[DUE_KIND] = next.kind.key
        settings[DUE] = next.at.toEpochMilli()
        plan(next.at)
    }

    @SuppressLint("MissingPermission") // The right to exact alarms can go between the question and the call.
    private fun plan(at: Instant) {
        val time = at.toEpochMilli()
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent())
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent())
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent())
        }
    }

    private fun intent() = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.DUE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun makeChannel() = notifications.createNotificationChannel(
        NotificationChannel(CHANNEL, "Prayer reminders", NotificationManager.IMPORTANCE_HIGH).apply { description = "A notification at each prayer time" },
    )

    private fun show(kind: PrayerKind, at: Instant) {
        if (!allowed) return
        makeChannel()
        val open = PendingIntent.getActivity(
            context, 0, Intent(Intent.ACTION_VIEW, Uri.parse(Links.to("prayer"))).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            NOTIFICATION,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_prayer_reminder).setColor(0xFF1F6438.toInt())
                .setContentTitle(kind.title).setContentText("It is time for ${kind.title}.").setCategory(Notification.CATEGORY_REMINDER)
                .setWhen(at.toEpochMilli()).setShowWhen(true).setAutoCancel(true).setContentIntent(open).build(),
        )
    }

    /** Once a day, in case an alarm was lost: Android removes them when it takes back the right to exact ones. */
    private fun watch() {
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS).build(),
            )
        }.onFailure { Log.w("Daura", "The daily check of the reminders could not be planned", it) }
    }

    companion object {
        const val CHANNEL = "prayer"
        private const val NOTIFICATION = 5
        private const val WORK = "prayer-reminders"
        private val GRACE = Duration.ofMinutes(10)
        private val INEXACT_GRACE = Duration.ofMinutes(30)
        /** The reminder planned now, so that one the phone delayed is neither lost nor shown twice. */
        private val DUE = setting("azan.due", 0L)
        private val DUE_KIND = setting("azan.dueKind", "")
    }
}

/** The alarm, and everything that makes the plan out of date: a restart, an update, a new time, zone or alarm right. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var reminders: Reminders
    @Inject lateinit var places: PlaceStore
    @Inject @AppScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try {
                places.zoneChanged()
                reminders.refresh()
                reminders.renew()
            } finally {
                pending.finish()
            }
        }
    }

    companion object { const val DUE = "com.mujassir.daura.PRAYER_DUE" }
}

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access { fun reminders(): Reminders }

    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, Access::class.java).reminders().renew()
        return Result.success()
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PrayerModule {
    @Binds @IntoSet fun reminders(it: Reminders): AppStart
}
