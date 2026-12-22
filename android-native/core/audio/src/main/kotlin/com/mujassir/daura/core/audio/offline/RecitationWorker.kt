package com.mujassir.daura.core.audio.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.mujassir.daura.core.audio.R
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Downloads what was asked for of one reciter, with a notification that shows how far it is and can stop it. */
@HiltWorker
class RecitationWorker @AssistedInject constructor(
    @Assisted private val context: Context, @Assisted parameters: WorkerParameters, private val offline: OfflineRecitations,
) : CoroutineWorker(context, parameters) {
    private val id = parameters.inputData.getInt(ID, 0)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result = coroutineScope {
        var title = "Recitations"
        // Without it the work still runs, for a few minutes at a time.
        runCatching { setForeground(info(title, 0)) }
        val shows = launch {
            offline.shelves.map { all -> all[id]?.progress?.values?.firstOrNull()?.let { (it * 100).toInt() / 2 * 2 } ?: 0 }.distinctUntilChanged().collect {
                if (notifications.areNotificationsEnabled()) notifications.notify(NOTIFICATION + id, notification(title, it))
            }
        }
        val end = offline.run(id, inputData.getBoolean(WIFI, false)) { title = offline.title(id, it) }
        shows.cancel()
        when (end) {
            OfflineRecitations.End.Done -> Result.success()
            OfflineRecitations.End.Later -> Result.retry()
            // Not a failure to WorkManager: what is asked for next would never run after it.
            OfflineRecitations.End.Failed -> Result.success()
        }
    }

    override suspend fun getForegroundInfo() = info("Recitations", 0)
    private fun info(title: String, percent: Int) = ForegroundInfo(NOTIFICATION + id, notification(title, percent), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    private fun notification(title: String, percent: Int): Notification {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getBroadcast(context, id, Intent(context, StopDownloadReceiver::class.java).putExtra(ID, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_recitation_download).setContentTitle("Downloading recitations").setContentText(title)
            .setProgress(100, percent, percent == 0).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    companion object {
        const val ID = "id"
        const val WIFI = "wifi"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION = 7000
    }
}

/** "Stop" in the notification. */
@AndroidEntryPoint
class StopDownloadReceiver : BroadcastReceiver() {
    @Inject lateinit var offline: OfflineRecitations
    override fun onReceive(context: Context, intent: Intent) { intent.getIntExtra(RecitationWorker.ID, 0).takeIf { it != 0 }?.let { offline.cancel(it) } }
}
