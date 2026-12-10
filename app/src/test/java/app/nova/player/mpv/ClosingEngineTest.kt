package app.nova.player.mpv

import app.nova.player.playback.FakeEngine
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClosingEngineTest {
    @Test fun releasingTheEngineEndsItsThreadAfterwards() = runBlocking {
        val order = mutableListOf<String>()
        val inner = FakeEngine(MpvEngineConfig())
        val closes = AtomicInteger()
        val engine = ClosingEngine(inner) { order += "thread:" + inner.calls.last(); closes.incrementAndGet() }
        engine.start()
        engine.release()
        assertTrue(inner.released)
        assertEquals(listOf("thread:release"), order)
        assertEquals(1, closes.get())
    }

    @Test fun theThreadIsClosedEvenWhenReleaseFails() = runBlocking {
        val closes = AtomicInteger()
        val failing = object : app.nova.player.playback.PlaybackEngine by FakeEngine(MpvEngineConfig()) {
            override suspend fun release() = throw IllegalStateException("native crash")
        }
        val engine = ClosingEngine(failing) { closes.incrementAndGet() }
        try { engine.release(); throw AssertionError("expected an exception") } catch (e: IllegalStateException) { /* expected */ }
        assertEquals(1, closes.get())
    }

    @Test fun everythingElseIsDelegated() = runBlocking {
        val inner = FakeEngine(MpvEngineConfig())
        val engine = ClosingEngine(inner) {}
        engine.start(); engine.setSpeed(1.5)
        assertEquals(listOf("start", "speed:1.5"), inner.calls.toList())
    }
}
