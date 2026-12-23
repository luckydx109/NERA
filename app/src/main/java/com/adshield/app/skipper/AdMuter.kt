package com.adshield.app.skipper

import android.content.Context
import android.media.AudioManager

/**
 * Silences media volume while an advert plays and restores it afterwards. It never un-mutes a
 * phone the user muted themselves, and remembers its own mute so it can be undone even if
 * Android restarts the app in the middle of an advert.
 */
object AdMuter {
    private const val PREFS = "nera_skipper"
    private const val KEY_MUTED_BY_US = "muted_by_nera"

    private val owners = HashSet<String>()

    @Synchronized
    fun mute(context: Context, owner: String) {
        owners.add(owner)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (mutedByUs(context) || audio.isStreamMute(AudioManager.STREAM_MUSIC)) return
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        setMutedByUs(context, true)
    }

    @Synchronized
    fun release(context: Context, owner: String) {
        owners.remove(owner)
        if (owners.isEmpty()) restore(context)
    }

    /** Undo a mute left over from a previous run. Call when a service connects. */
    @Synchronized
    fun recover(context: Context) {
        if (owners.isEmpty()) restore(context)
    }

    private fun restore(context: Context) {
        if (!mutedByUs(context)) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        setMutedByUs(context, false)
    }

    private fun mutedByUs(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_MUTED_BY_US, false)

    private fun setMutedByUs(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_MUTED_BY_US, value).apply()
    }
}
