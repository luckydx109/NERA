package com.adshield.app.skipper

/**
 * The decisions behind the Ad Skipper, kept free of Android classes so they can be unit tested.
 * Both apps change their screens and metadata from time to time, so these are best-effort.
 */
object AdRules {

    val YOUTUBE_PACKAGES = setOf("com.google.android.youtube", "com.google.android.apps.youtube.music")
    val MUSIC_PACKAGES = setOf("com.spotify.music", "com.spotify.lite")

    /** View ids of YouTube's "Skip" button. */
    val SKIP_BUTTON_IDS = listOf("skip_ad_button", "modern_skip_ad_button", "modern_skip_ad_text")

    /** View ids that are only on screen while a video ad plays. */
    val AD_MARKER_IDS = listOf("ad_progress_text", "ad_countdown", "player_learn_more_button")

    private val SKIP_LABELS = setOf("skip ad", "skip ads", "skip", "विज्ञापन छोड़ें")
    private val SKIP_DESCRIPTIONS = setOf("skip ad", "skip ads", "विज्ञापन छोड़ें")

    /**
     * Whether a label marks a skip button. A bare "Skip" appears all over normal apps, so it only
     * counts while another part of the screen says an ad is playing.
     */
    fun isSkipLabel(text: CharSequence?, description: CharSequence?, adOnScreen: Boolean): Boolean {
        val d = description?.toString()?.trim()?.lowercase()
        if (d != null && d in SKIP_DESCRIPTIONS) return true
        val t = text?.toString()?.trim()?.lowercase() ?: return false
        return adOnScreen && t in SKIP_LABELS
    }

    /** Whether a music player's "now playing" details describe an advert rather than a song. */
    fun isAudioAd(
        title: String?,
        artist: String?,
        mediaId: String?,
        advertisementFlag: Long,
        durationMs: Long
    ): Boolean {
        if (advertisementFlag != 0L) return true
        if (mediaId?.startsWith("spotify:ad:") == true) return true
        val name = title?.trim().orEmpty()
        val by = artist?.trim().orEmpty()
        if (name.equals("Advertisement", ignoreCase = true)) return true
        val shortClip = durationMs in 1L..45_000L
        if (!shortClip) return false
        return by.equals("Spotify", ignoreCase = true) ||
            (by.isEmpty() && name.equals("Spotify", ignoreCase = true))
    }
}
