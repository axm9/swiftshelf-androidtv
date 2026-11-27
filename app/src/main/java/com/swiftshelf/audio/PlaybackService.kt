package com.swiftshelf.audio

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Shared holder linking [GlobalAudioManager]'s active Media3 [MediaSession] to [PlaybackService]
 * so audio continues cleanly in the background on Android TV (Shield Home / Now Playing row).
 */
object PlaybackSessionBridge {
    @Volatile
    var activeSession: MediaSession? = null
}

class PlaybackService : MediaSessionService() {

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return PlaybackSessionBridge.activeSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = PlaybackSessionBridge.activeSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }
}
