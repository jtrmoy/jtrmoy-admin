package org.jplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test
    fun acceptsUserEnteredStreamLinks() {
        assertEquals("https://example.com/a.m3u8", StreamLinks.normalize(" https://example.com/a.m3u8 "))
        assertTrue(StreamLinks.looksLikeUrl("rtsp://camera/live"))
        assertTrue(StreamLinks.looksLikeUrl("rtmp://host/app/stream"))
        assertNull(StreamLinks.normalize("not a link"))
        assertNull(StreamLinks.clipboardUrl("hello"))
        assertEquals("https://b", StreamLinks.clipboardUrl("https://b"))
    }

    @Test
    fun recentLinksKeepNewestFirstAndUnique() {
        val history = StreamLinks.remember(listOf("https://a", "https://b"), "https://b")
        assertEquals(listOf("https://b", "https://a"), history)
    }

    @Test
    fun settingsRoundTripAndResetShape() {
        val original = AppSettings(
            resumePlayback = false,
            seekStepMs = 15_000L,
            recentLinks = listOf("https://example.com/v.mp4"),
            excludedFolders = "Private, tmp",
            theme = "AMOLED",
            userAgent = "JPlayer custom",
        )
        val decoded = SettingsCodec.decode(SettingsCodec.encode(original))
        assertEquals(original, decoded)
        assertEquals(setOf("private", "tmp"), decoded.excludedFolderNames())
        assertFalse(decoded.resumePlayback)
    }

    @Test
    fun aboutCreditNamesTheDeveloper() {
        assertEquals("Developed by Jyotirmoy Mondal", AppInfo.CREDIT)
        assertEquals("© 2027 Jyotirmoy Mondal", AppInfo.COPYRIGHT)
        assertTrue(AppInfo.licenses.any { it.contains("Jyotirmoy Mondal") })
    }
}
