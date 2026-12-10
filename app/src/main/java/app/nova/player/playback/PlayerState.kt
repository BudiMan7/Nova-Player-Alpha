package app.nova.player.playback

import app.nova.player.domain.RepeatMode
import app.nova.player.domain.VideoItem

/**
 * Everything the player screen, the notification and the media session need to know, except the
 * playback position, which changes many times per second and has its own flow
 * ([PlaybackPosition]).
 */
data class PlayerUiState(
    val item: VideoItem? = null,
    val queueSize: Int = 0,
    val queueIndex: Int = 0,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,

    val phase: PlaybackPhase = PlaybackPhase.NOT_STARTED,
    val paused: Boolean = true,
    val buffering: Boolean = false,
    val surfaceAttached: Boolean = false,
    val error: PlaybackError? = null,

    val speed: Double = 1.0,
    /** mpv software volume in percent; 100 = unchanged, up to 200. */
    val volumePercent: Int = 100,
    val aspect: AspectMode = AspectMode.FIT,
    val subtitleDelaySec: Double = 0.0,
    val audioDelaySec: Double = 0.0,
    val tracks: TrackList = TrackList.EMPTY,

    /** A short notice for the screen ("Resumed at 12:30"); cleared by [PlayerController.clearMessage]. */
    val message: String? = null,
) {
    val isActive: Boolean get() = item != null
    val isPlaying: Boolean get() = phase == PlaybackPhase.READY && !paused
}

data class PlaybackPosition(
    val positionSec: Double = 0.0,
    /** Null while unknown. */
    val durationSec: Double? = null,
) {
    val positionMs: Long get() = (positionSec * 1000).toLong().coerceAtLeast(0)
    val durationMs: Long get() = ((durationSec ?: 0.0) * 1000).toLong().coerceAtLeast(0)
    val fraction: Float
        get() = if (durationSec == null || durationSec <= 0.0) 0f else (positionSec / durationSec).toFloat().coerceIn(0f, 1f)
}
