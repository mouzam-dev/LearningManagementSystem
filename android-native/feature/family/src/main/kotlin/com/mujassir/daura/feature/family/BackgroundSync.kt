package com.mujassir.daura.feature.family

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mujassir.daura.core.data.AppStart
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.DocDao
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.family.Family
import com.mujassir.daura.core.data.family.FamilyRecordings
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.people.FamilyRole
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Syncs while the app is closed, once there is a connection. */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context, @Assisted parameters: WorkerParameters, private val family: Family, private val session: FamilySession, private val background: BackgroundSync,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        session.awaitStarted()
        if (session.now.role == FamilyRole.None || session.now.needsConsent) return Result.success()
        if (!family.sync()) {
            // A device that was disconnected, or a parent who has not agreed, has nothing to try again for.
            val over = session.now.role == FamilyRole.None || session.now.needsConsent || runAttemptCount >= 8
            return if (over) Result.success() else Result.retry()
        }
        family.finishRecordings()
        background.clipsIfWaiting()
        return Result.success()
    }
}

/** When the background sync runs. */
@Singleton
class BackgroundSync @Inject constructor(@ApplicationContext private val context: Context, private val recordings: FamilyRecordings) {
    private val work get() = WorkManager.getInstance(context)

    /** As soon as there is a connection, trying again with longer and longer waits. */
    fun soon() { work.enqueueUniqueWork("family-sync", ExistingWorkPolicy.KEEP, once(NetworkType.CONNECTED)) }

    /** Camera clips wait for a network that costs nothing. */
    fun clipsIfWaiting() { if (recordings.clipsWait) work.enqueueUniqueWork("family-clips", ExistingWorkPolicy.APPEND_OR_REPLACE, once(NetworkType.UNMETERED)) }

    /** Now and then as well: a notification can be late, or push not set up. */
    fun keepUp(on: Boolean) {
        if (on) work.enqueueUniquePeriodicWork("family-now-and-then", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(3, TimeUnit.HOURS).setInitialDelay(3, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        else for (name in listOf("family-now-and-then", "family-sync", "family-clips")) work.cancelUniqueWork(name)
    }

    private fun once(network: NetworkType) = OneTimeWorkRequestBuilder<SyncWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
}

/** Reads what this device is in a family, starts [com.mujassir.daura.core.data.people.People] with it, and syncs as things change. */
@Singleton
class FamilyStart @Inject constructor(
    private val session: FamilySession, private val family: Family, private val background: BackgroundSync, private val push: Push, private val alerts: FamilyAlerts,
    private val writer: DocWriter, private val docs: DocDao, @AppScope private val scope: CoroutineScope,
    // Made now, so that it knows the first activity.
    @Suppress("unused") private val check: ScreenLockCheck,
) : AppStart {
    override val order = 0
    private var front: Job? = null

    private val inFamily get() = session.now.role != FamilyRole.None

    @OptIn(FlowPreview::class)
    override fun onAppStart() {
        scope.launch(Dispatchers.IO) {
            session.start()
            if (inFamily) push.register()
            launch { session.state.map { it.role != FamilyRole.None }.distinctUntilChanged().collect { background.keepUp(it) } }
            // Changes made one after another go together.
            writer.edits.debounce(1_500).collect { if (inFamily) syncNow() }
        }
    }

    private suspend fun syncNow() {
        if (family.sync()) background.clipsIfWaiting()
        else if (inFamily && !session.now.needsConsent) background.soon()
    }

    override fun onForeground() {
        alerts.inFront = true
        front?.cancel()
        front = scope.launch {
            session.awaitStarted()
            if (inFamily) { family.refresh(); syncNow() }
            // A child is waiting for the lesson a parent is making just now.
            while (isActive) {
                delay(30_000)
                if (session.now.role is FamilyRole.OwnDevice) family.sync()
            }
        }
    }

    override fun onBackground() {
        alerts.inFront = false
        front?.cancel()
        // Android may stop the app any time now; what is not sent yet goes from the background.
        scope.launch { if (inFamily && !session.now.needsConsent) { writer.flush(); if (docs.edits().isNotEmpty() || family.status.value.transferring) background.soon() } }
    }
}
