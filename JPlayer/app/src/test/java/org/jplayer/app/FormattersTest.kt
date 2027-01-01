package org.jplayer.app

import org.jplayer.app.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    @Test
    fun durationFormatsMinutesAndHours() {
        assertEquals("0:00", Formatters.duration(0))
        assertEquals("1:05", Formatters.duration(65_000))
        assertEquals("1:01:01", Formatters.duration(3_661_000))
    }

    @Test
    fun signedDeltaKeepsSign() {
        assertEquals("+0:10", Formatters.signedDelta(10_000))
        assertEquals("-0:10", Formatters.signedDelta(-10_000))
    }

    @Test
    fun fileSizeUsesBinaryUnits() {
        assertEquals("512 B", Formatters.fileSize(512))
        assertEquals("1.0 KB", Formatters.fileSize(1024))
        assertEquals("1.0 MB", Formatters.fileSize(1024 * 1024))
    }

    @Test
    fun resolutionAndSpeedLabels() {
        assertEquals("1920×1080", Formatters.resolution(1920, 1080))
        assertEquals("—", Formatters.resolution(0, 0))
        assertEquals("1x", Formatters.speedLabel(1f))
        assertEquals("1.25x", Formatters.speedLabel(1.25f))
    }
}
