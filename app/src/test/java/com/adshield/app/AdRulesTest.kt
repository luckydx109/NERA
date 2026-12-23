package com.adshield.app

import com.adshield.app.skipper.AdRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdRulesTest {

    @Test
    fun skipButtonLabelsNeedAnAdUnlessTheyNameOne() {
        assertTrue(AdRules.isSkipLabel(null, "Skip ad", adOnScreen = false))
        assertTrue(AdRules.isSkipLabel(" Skip ", null, adOnScreen = true))
        // A bare "Skip" on a sign-in or tutorial screen must be left alone.
        assertFalse(AdRules.isSkipLabel("Skip", null, adOnScreen = false))
        assertFalse(AdRules.isSkipLabel("Skip intro", null, adOnScreen = true))
        assertFalse(AdRules.isSkipLabel(null, null, adOnScreen = true))
    }

    @Test
    fun spotifyAdvertsAreRecognised() {
        assertTrue(AdRules.isAudioAd("Advertisement", "", null, 0L, 30_000L))
        assertTrue(AdRules.isAudioAd("Some brand", "Some brand", "spotify:ad:123", 0L, 30_000L))
        assertTrue(AdRules.isAudioAd("Offer", "Offer", null, 1L, 200_000L))
        assertTrue(AdRules.isAudioAd("Spotify", "", null, 0L, 20_000L))
    }

    @Test
    fun ordinarySongsAreNotMuted() {
        assertFalse(AdRules.isAudioAd("Kesariya", "Arijit Singh", "spotify:track:1", 0L, 268_000L))
        // A very short track is still a track.
        assertFalse(AdRules.isAudioAd("Intro", "Some Band", "spotify:track:2", 0L, 30_000L))
        // A long podcast published by Spotify is not an advert.
        assertFalse(AdRules.isAudioAd("Episode 1", "Spotify", null, 0L, 1_800_000L))
        assertFalse(AdRules.isAudioAd(null, null, null, 0L, 0L))
    }
}
