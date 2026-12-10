package app.nova.player.playback

import app.nova.player.domain.video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSnapshotTest {
    private val item = video("a", durationMs = 600_000)
    private fun ui(
        phase: PlaybackPhase = PlaybackPhase.READY, paused: Boolean = false, buffering: Boolean = false,
        error: PlaybackError? = null, hasPrevious: Boolean = false, hasNext: Boolean = false,
    ) = PlayerUiState(item = item, phase = phase, paused = paused, buffering = buffering, error = error, hasPrevious = hasPrevious, hasNext = hasNext)

    private fun snap(ui: PlayerUiState, pos: Double = 10.0, dur: Double? = 600.0) = sessionSnapshot(ui, PlaybackPosition(pos, dur))!!

    @Test fun nothingOpenMeansNoSnapshot() {
        assertNull(sessionSnapshot(PlayerUiState(), PlaybackPosition()))
    }

    @Test fun stateFollowsThePhase() {
        assertEquals(SessionState.PLAYING, snap(ui()).state)
        assertEquals(SessionState.PAUSED, snap(ui(paused = true)).state)
        assertEquals(SessionState.BUFFERING, snap(ui(buffering = true)).state)
        assertEquals(SessionState.BUFFERING, snap(ui(phase = PlaybackPhase.LOADING)).state)
        assertEquals(SessionState.BUFFERING, snap(ui(phase = PlaybackPhase.IDLE)).state)
        assertEquals(SessionState.PAUSED, snap(ui(phase = PlaybackPhase.ENDED, paused = true)).state)
        assertEquals(SessionState.ERROR, snap(ui(phase = PlaybackPhase.ERROR)).state)
        assertEquals(SessionState.ERROR, snap(ui(error = PlaybackError(1, "x"))).state)
        assertTrue(snap(ui()).isPlaying)
        assertFalse(snap(ui(paused = true)).isPlaying)
    }

    @Test fun titleDurationAndPositionComeFromTheItemAndTheEngine() {
        val s = snap(ui(), pos = 12.5, dur = 300.0)
        assertEquals("a", s.title)
        assertEquals("Movies", s.subtitle)
        assertEquals(300_000L, s.durationMs)
        assertEquals(12_500L, s.positionMs)
        assertEquals(600_000L, snap(ui(), pos = 1.0, dur = null).durationMs) // library value when mpv does not know yet
    }

    @Test fun positionNeverExceedsTheDuration() {
        assertEquals(300_000L, snap(ui(), pos = 999.0, dur = 300.0).positionMs)
    }

    @Test fun previousIsOfferedWhenThereIsOneOrTheVideoCanBeRestarted() {
        assertFalse(snap(ui(), pos = 1.0).canPrevious)
        assertTrue(snap(ui(), pos = 30.0).canPrevious)
        assertTrue(snap(ui(hasPrevious = true), pos = 1.0).canPrevious)
        assertTrue(snap(ui(hasNext = true)).canNext)
        assertFalse(snap(ui()).canNext)
    }

    @Test fun aMovingPositionAloneDoesNotChangeTheDisplay() {
        assertTrue(snap(ui(), pos = 10.0).sameDisplayAs(snap(ui(), pos = 11.0)))
        assertFalse(snap(ui(), pos = 10.0).sameDisplayAs(snap(ui(paused = true), pos = 10.0)))
    }
}
