package com.adshield.app

import com.adshield.app.browser.BrowserRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserRulesTest {

    @Test
    fun youTubeAdRequestsAreMatchedByPathButVideosAreNot() {
        assertTrue(BrowserRules.isVideoAdRequest("www.youtube.com", "/pagead/adview"))
        assertTrue(BrowserRules.isVideoAdRequest("m.youtube.com", "/api/stats/ads"))
        assertTrue(BrowserRules.isVideoAdRequest("www.youtube.com", "/youtubei/v1/player/ad_break"))
        assertFalse(BrowserRules.isVideoAdRequest("www.youtube.com", "/youtubei/v1/player"))
        assertFalse(BrowserRules.isVideoAdRequest("www.youtube.com", "/watch"))
        assertFalse(BrowserRules.isVideoAdRequest("notyoutube.com", "/pagead/adview"))
    }

    @Test
    fun addressBarAlwaysEndsUpSecure() {
        assertEquals("https://example.com/a", BrowserRules.toAddress("example.com/a"))
        assertEquals("https://example.com", BrowserRules.toAddress("http://example.com"))
        assertEquals("https://example.com", BrowserRules.toAddress(" https://example.com "))
        assertNull(BrowserRules.toAddress("   "))
    }

    @Test
    fun otherTextBecomesASearch() {
        val search = "https://www.google.com/search?q="
        assertEquals(search + "lofi+songs", BrowserRules.toAddress("lofi songs"))
        assertEquals(search + "javascript%3Aalert%281%29", BrowserRules.toAddress("javascript:alert(1)"))
        assertEquals(search + "file%3A%2F%2F%2Fetc", BrowserRules.toAddress("file:///etc"))
        assertEquals(search + "3.14", BrowserRules.toAddress("3.14"))
    }
}
