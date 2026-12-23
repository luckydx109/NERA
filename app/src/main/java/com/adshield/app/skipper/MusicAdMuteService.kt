package com.adshield.app.skipper

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService

/**
 * Opt-in helper for Spotify: mutes the phone's media volume while an advert is playing.
 *
 * Android only reveals "now playing" details to apps with notification access, which is why this
 * is a notification listener. It never reads notifications; it looks only at the media session
 * of the music apps in [AdRules.MUSIC_PACKAGES].
 */
class MusicAdMuteService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var sessions: MediaSessionManager? = null
    private val watched = ArrayList<Pair<MediaController, MediaController.Callback>>()
    private val sessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list.orEmpty()) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        AdMuter.recover(this)
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        val me = ComponentName(this, MusicAdMuteService::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, me, handler)
            sessions = manager
            watch(manager.getActiveSessions(me))
        } catch (_: SecurityException) {
            // Access was withdrawn between connecting and asking.
        }
    }

    override fun onListenerDisconnected() {
        stopWatching()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        stopWatching()
        super.onDestroy()
    }

    private fun stopWatching() {
        sessions?.removeOnActiveSessionsChangedListener(sessionsChanged)
        sessions = null
        watch(emptyList())
    }

    private fun watch(controllers: List<MediaController>) {
        watched.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
        watched.clear()
        for (controller in controllers) {
            if (controller.packageName !in AdRules.MUSIC_PACKAGES) continue
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = evaluate()
                override fun onPlaybackStateChanged(state: PlaybackState?) = evaluate()
                override fun onSessionDestroyed() = evaluate()
            }
            controller.registerCallback(callback, handler)
            watched.add(controller to callback)
        }
        evaluate()
    }

    private fun evaluate() {
        val adPlaying = watched.any { (controller, _) ->
            val data = controller.metadata ?: return@any false
            controller.playbackState?.state == PlaybackState.STATE_PLAYING &&
                AdRules.isAudioAd(
                    title = data.getString(MediaMetadata.METADATA_KEY_TITLE),
                    artist = data.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    mediaId = data.getString(MediaMetadata.METADATA_KEY_MEDIA_ID),
                    advertisementFlag = data.getLong("android.media.metadata.ADVERTISEMENT"),
                    durationMs = data.getLong(MediaMetadata.METADATA_KEY_DURATION)
                )
        }
        if (adPlaying) AdMuter.mute(this, OWNER) else AdMuter.release(this, OWNER)
    }

    private companion object {
        const val OWNER = "music"
    }
}
