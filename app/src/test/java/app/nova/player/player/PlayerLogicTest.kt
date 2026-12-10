package app.nova.player.player

import app.nova.player.playback.TrackInfo
import app.nova.player.playback.TrackType
import app.nova.player.settings.OrientationMode
import app.nova.player.ui.TrackLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {
    private val all = GestureAllowed(seek = true, brightness = true, volume = true)
    private fun tracker(startX: Float = 100f, allowed: GestureAllowed = all) = DragTracker(1000f, 500f, startX, allowed)

    @Test fun smallMovementDecidesNothing() {
        val t = tracker()
        assertFalse(t.onDrag(5f, 5f))
        assertEquals(GestureKind.NONE, t.kind)
    }

    @Test fun sidewaysMovementSeeksAndScalesWithTheWidth() {
        val t = tracker()
        assertTrue(t.onDrag(100f, 10f))
        assertEquals(GestureKind.SEEK, t.kind)
        assertEquals(12, t.seekDeltaSec())
        t.onDrag(-300f, 0f)
        assertEquals(-24, t.seekDeltaSec())
    }

    @Test fun verticalMovementOnTheLeftIsBrightnessAndOnTheRightVolume() {
        val left = tracker(startX = 100f); left.onDrag(0f, -200f)
        assertEquals(GestureKind.BRIGHTNESS, left.kind)
        assertEquals(0.5f, left.levelDelta(), 0.001f) // 200 up of 400 (0.8 * 500)
        val right = tracker(startX = 900f); right.onDrag(3f, 100f)
        assertEquals(GestureKind.VOLUME, right.kind)
        assertEquals(-0.25f, right.levelDelta(), 0.001f)
    }

    @Test fun theDirectionIsLockedOnceDecided() {
        val t = tracker(); t.onDrag(100f, 0f)
        t.onDrag(0f, 400f)
        assertEquals(GestureKind.SEEK, t.kind)
        assertEquals(0f, t.levelDelta(), 0f)
    }

    @Test fun disabledGesturesAreIgnored() {
        val none = GestureAllowed(seek = false, brightness = false, volume = false)
        val a = tracker(allowed = none); assertFalse(a.onDrag(100f, 0f)); assertEquals(GestureKind.IGNORED, a.kind); assertEquals(0, a.seekDeltaSec())
        val b = tracker(startX = 100f, allowed = none); assertFalse(b.onDrag(0f, 100f)); assertEquals(GestureKind.IGNORED, b.kind)
        val onlyVolume = GestureAllowed(seek = false, brightness = false, volume = true)
        assertFalse(tracker(startX = 100f, allowed = onlyVolume).also { it.onDrag(0f, 100f) }.kind == GestureKind.VOLUME)
        assertTrue(tracker(startX = 900f, allowed = onlyVolume).also { it.onDrag(0f, 100f) }.kind == GestureKind.VOLUME)
    }

    @Test fun seekTargetStaysInsideTheVideo() {
        assertEquals(70_000L, GestureLogic.seekTarget(60_000, 10, 600_000))
        assertEquals(0L, GestureLogic.seekTarget(5_000, -30, 600_000))
        assertEquals(600_000L, GestureLogic.seekTarget(590_000, 60, 600_000))
        assertEquals(0L, GestureLogic.seekTarget(5_000, -30, 0))
        assertEquals(95_000L, GestureLogic.seekTarget(5_000, 90, 0))
    }

    @Test fun signedTimeFormatting() {
        assertEquals("+0:23", GestureLogic.signedTime(23))
        assertEquals("-1:05", GestureLogic.signedTime(-65))
        assertEquals("+0:00", GestureLogic.signedTime(0))
    }

    @Test fun doubleTapZones() {
        assertEquals(-1, GestureLogic.doubleTapZone(100f, 1000f))
        assertEquals(0, GestureLogic.doubleTapZone(500f, 1000f))
        assertEquals(1, GestureLogic.doubleTapZone(900f, 1000f))
        assertEquals(0, GestureLogic.doubleTapZone(10f, 0f))
    }

    @Test fun clampLevel() {
        assertEquals(1f, GestureLogic.clampLevel(1.4f), 0f)
        assertEquals(0.05f, GestureLogic.clampLevel(-1f, min = 0.05f), 0f)
    }

    @Test fun orientationFollowsTheModeAndTheVideo() {
        assertEquals(ScreenOrientation.LANDSCAPE, OrientationPolicy.choose(OrientationMode.VIDEO, 1920, 1080))
        assertEquals(ScreenOrientation.PORTRAIT, OrientationPolicy.choose(OrientationMode.VIDEO, 1080, 1920))
        assertEquals(ScreenOrientation.SENSOR, OrientationPolicy.choose(OrientationMode.VIDEO, 0, 0))
        assertEquals(ScreenOrientation.SENSOR, OrientationPolicy.choose(OrientationMode.SENSOR, 1080, 1920))
        assertEquals(ScreenOrientation.LANDSCAPE, OrientationPolicy.choose(OrientationMode.LANDSCAPE, 1080, 1920))
    }

    @Test fun pipRatioStaysInsideWhatAndroidAccepts() {
        assertEquals(16 to 9, PipPolicy.ratio(0, 0))
        assertEquals(1920 to 1080, PipPolicy.ratio(1920, 1080))
        assertEquals(42 to 100, PipPolicy.ratio(100, 1000))
        assertEquals(239 to 100, PipPolicy.ratio(3000, 1000))
        assertTrue(PipPolicy.shouldEnterOnLeave(true, true, true))
        assertFalse(PipPolicy.shouldEnterOnLeave(true, false, true))
        assertFalse(PipPolicy.shouldEnterOnLeave(false, true, true))
        assertFalse(PipPolicy.shouldEnterOnLeave(true, true, false))
    }

    @Test fun trackLabels() {
        val audio = TrackInfo(1, TrackType.AUDIO, language = "eng", codec = "ac3", channels = 6)
        assertEquals("English · AC3 · 5.1", TrackLabels.audio(audio, 0))
        assertEquals("Track 2", TrackLabels.audio(TrackInfo(2, TrackType.AUDIO), 1))
        assertEquals("Japanese · FLAC · Stereo · Commentary", TrackLabels.audio(TrackInfo(3, TrackType.AUDIO, "Commentary", "jpn", "flac", channels = 2), 2))
        val sub = TrackInfo(4, TrackType.SUBTITLE, language = "ind", codec = "subrip", isForced = true, isExternal = true)
        assertEquals("Indonesian · SUBRIP · Forced · External", TrackLabels.subtitle(sub, 0))
        assertEquals("Subtitle 1", TrackLabels.subtitle(TrackInfo(5, TrackType.SUBTITLE), 0))
        assertEquals("XYZ", TrackLabels.language("xyz"))
        assertEquals(null, TrackLabels.language(" "))
        assertEquals("English", TrackLabels.audio(TrackInfo(6, TrackType.AUDIO, title = "english", language = "eng"), 0)) // title repeats the language
    }
}
