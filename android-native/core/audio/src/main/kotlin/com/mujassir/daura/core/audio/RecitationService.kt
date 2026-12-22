package com.mujassir.daura.core.audio

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Keeps the recitation going with the app closed or the phone locked. [RecitationPlayer] owns the player and the session. */
class RecitationService : MediaSessionService() {
    override fun onCreate() {
        super.onCreate()
        current = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** The app was swiped away: what is playing goes on, what is paused ends. */
    override fun onTaskRemoved(rootIntent: Intent?) { if (!isPlaybackOngoing) pauseAllPlayersAndStopSelf() }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    internal companion object {
        /** Both only on the main thread. */
        var session: MediaSession? = null
        private var current: RecitationService? = null

        fun close() {
            session?.let { closing -> current?.run { if (isSessionAdded(closing)) removeSession(closing); stopSelf() } }
            session = null
        }
    }
}
