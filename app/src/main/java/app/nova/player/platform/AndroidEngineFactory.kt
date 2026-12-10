package app.nova.player.platform

import android.content.Context
import app.nova.player.mpv.ClosingEngine
import app.nova.player.mpv.FontsConf
import app.nova.player.mpv.MpvEngineConfig
import app.nova.player.mpv.MpvExecutor
import app.nova.player.mpv.MpvPlaybackEngine
import app.nova.player.mpv.NativeMpvBackend
import app.nova.player.playback.PlaybackEngine
import java.io.File

/** Creates a real libmpv engine on its own native thread. */
class AndroidEngineFactory(private val context: Context) : (MpvEngineConfig) -> PlaybackEngine {
    override fun invoke(config: MpvEngineConfig): PlaybackEngine {
        // Without fonts.conf subtitles in most scripts have no font. A failure here must not stop
        // playback, so it is only skipped.
        config.configDir?.let { dir ->
            try {
                FontsConf.install(File(dir), context.cacheDir)
            } catch (_: Exception) {
            }
        }
        val executor = MpvExecutor()
        return ClosingEngine(MpvPlaybackEngine(NativeMpvBackend(context), executor.dispatcher, config), executor)
    }
}
