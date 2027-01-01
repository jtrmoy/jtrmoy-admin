package org.jplayer.app

import org.jplayer.app.data.OrientationMode
import org.jplayer.app.data.ResumePolicy
import org.jplayer.app.player.GestureKind
import org.jplayer.app.player.GestureMath
import org.jplayer.app.player.SubtitleSupport
import org.jplayer.app.player.VolumeMath
import org.jplayer.app.util.Permissions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureAndResumeTest {
    @Test
    fun classifiesSeekBrightnessAndVolume() {
        assertEquals(GestureKind.SEEK, GestureMath.classifyDrag(40f, 5f, 100f, 400f))
        assertEquals(GestureKind.BRIGHTNESS, GestureMath.classifyDrag(2f, -40f, 40f, 400f))
        assertEquals(GestureKind.VOLUME, GestureMath.classifyDrag(2f, 40f, 300f, 400f))
        assertEquals(GestureKind.NONE, GestureMath.classifyDrag(2f, 2f, 10f, 400f))
    }

    @Test
    fun axisLockUsesTouchSlopAndHalfScreenSplit() {
        assertEquals(GestureKind.NONE, GestureMath.lockAxis(8f, 8f, 40f, 400f, 18f))
        assertEquals(GestureKind.SEEK, GestureMath.lockAxis(30f, 10f, 40f, 400f, 18f))
        assertEquals(GestureKind.BRIGHTNESS, GestureMath.lockAxis(4f, -30f, 40f, 400f, 18f))
        assertEquals(GestureKind.VOLUME, GestureMath.lockAxis(4f, 30f, 200f, 400f, 18f))
    }

    @Test
    fun fullHeightSwipeChangesLevelByOneHundredPoints() {
        assertEquals(0.8f, GestureMath.applyLevel(0.3f, -500f, 1000f, 1f), 0.001f)
        assertEquals(1.5f, GestureMath.applyLevel(0.5f, -1000f, 1000f, 2f), 0.001f)
        assertEquals(2f, GestureMath.applyLevel(1.8f, -1000f, 1000f, 2f), 0.001f)
        assertEquals(0f, GestureMath.applyLevel(0.2f, 1000f, 1000f, 1f), 0.001f)
    }

    @Test
    fun ignoresSwipesFromSystemGestureEdges() {
        assertTrue(GestureMath.isSystemGestureStart(4f, 200f, 400f, 800f, 24f, 48f, 24f, 24f))
        assertTrue(GestureMath.isSystemGestureStart(200f, 10f, 400f, 800f, 24f, 48f, 24f, 24f))
        assertFalse(GestureMath.isSystemGestureStart(200f, 400f, 400f, 800f, 24f, 48f, 24f, 24f))
    }

    @Test
    fun volumeInterpolationAndBoost() {
        val mid = VolumeMath.interpolate(0.5f, 10)
        assertEquals(5, mid.streamIndex)
        assertEquals(1f, mid.playerVolume, 0.001f)
        assertEquals(1f, mid.boost, 0.001f)

        val fine = VolumeMath.interpolate(0.46f, 10)
        assertEquals(5, fine.streamIndex)
        assertTrue(fine.playerVolume in 0.90f..0.93f)

        val boosted = VolumeMath.interpolate(1.5f, 10)
        assertEquals(10, boosted.streamIndex)
        assertEquals(1f, boosted.playerVolume, 0.001f)
        assertEquals(1.5f, boosted.boost, 0.001f)
        assertTrue(VolumeMath.boostMillibels(2f) in 590..610)
    }

    @Test
    fun orientationTapTogglesLandscapeAndPortrait() {
        assertEquals(OrientationMode.PORTRAIT, OrientationMode.tapToggle(true))
        assertEquals(OrientationMode.LANDSCAPE, OrientationMode.tapToggle(false))
        assertEquals(OrientationMode.REVERSE_LANDSCAPE, OrientationMode.fromStored("REVERSE_LANDSCAPE"))
        assertEquals(OrientationMode.AUTO, OrientationMode.fromStored("missing"))
    }

    @Test
    fun doubleTapSidesSeekTenSeconds() {
        assertEquals(-10_000L, GestureMath.doubleTapSeekMs(10f, 300f))
        assertEquals(10_000L, GestureMath.doubleTapSeekMs(280f, 300f))
        assertEquals(0L, GestureMath.doubleTapSeekMs(150f, 300f))
    }

    @Test
    fun resumePolicySkipsTinyAndFinishedPositions() {
        assertEquals(0L, ResumePolicy.resumeOrZero(1_000L, 60_000L))
        assertEquals(12_000L, ResumePolicy.resumeOrZero(12_000L, 60_000L))
        assertEquals(0L, ResumePolicy.resumeOrZero(58_000L, 60_000L))
        assertTrue(ResumePolicy.progressFraction(30_000L, 60_000L) in 0.49f..0.51f)
    }

    @Test
    fun subtitleMimeAndPermissionMapping() {
        assertEquals("application/x-subrip", SubtitleSupport.mimeTypeFor("movie.srt"))
        assertEquals("text/vtt", SubtitleSupport.mimeTypeFor("movie.vtt"))
        assertEquals("text/x-ssa", SubtitleSupport.mimeTypeFor("movie.ass"))
        assertEquals("android.permission.READ_MEDIA_VIDEO", Permissions.videoReadPermission(33))
        assertEquals("android.permission.READ_EXTERNAL_STORAGE", Permissions.videoReadPermission(32))
    }
}
