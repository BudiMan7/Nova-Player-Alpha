package app.nova.player.mpv

import app.nova.player.playback.PlaybackEngine
import java.io.Closeable

/**
 * An engine together with the single native thread it runs on. Releasing the engine also ends
 * that thread, so that restarting the engine (a start-up setting changed) does not leak one
 * thread per restart.
 */
class ClosingEngine(
    private val inner: PlaybackEngine,
    private val thread: Closeable,
) : PlaybackEngine by inner {
    override suspend fun release() {
        try {
            inner.release()
        } finally {
            thread.close()
        }
    }
}
