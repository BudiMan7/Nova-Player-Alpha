package app.nova.player.playback

enum class SessionState { BUFFERING, PLAYING, PAUSED, ERROR }

/** What the notification and the media session show, derived from the player state. */
data class SessionSnapshot(
    val title: String,
    val subtitle: String?,
    val state: SessionState,
    val canPrevious: Boolean,
    val canNext: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val speed: Float,
) {
    val isPlaying: Boolean get() = state == SessionState.PLAYING

    /** The part that is shown; a moving position alone must not rebuild the notification. */
    fun sameDisplayAs(other: SessionSnapshot): Boolean = copy(positionMs = 0) == other.copy(positionMs = 0)
}

/** Null when nothing is open. */
fun sessionSnapshot(ui: PlayerUiState, position: PlaybackPosition): SessionSnapshot? {
    val item = ui.item ?: return null
    val state = when {
        ui.error != null || ui.phase == PlaybackPhase.ERROR -> SessionState.ERROR
        ui.phase != PlaybackPhase.READY && ui.phase != PlaybackPhase.ENDED -> SessionState.BUFFERING
        ui.buffering -> SessionState.BUFFERING
        ui.paused || ui.phase == PlaybackPhase.ENDED -> SessionState.PAUSED
        else -> SessionState.PLAYING
    }
    val duration = position.durationMs.takeIf { it > 0 } ?: item.durationMs
    return SessionSnapshot(
        title = item.title,
        subtitle = item.folderName.takeIf { it.isNotBlank() },
        state = state,
        canPrevious = ui.hasPrevious || position.positionSec > PlayerController.RESTART_THRESHOLD_SEC,
        canNext = ui.hasNext,
        durationMs = duration,
        positionMs = position.positionMs.coerceIn(0, duration.takeIf { it > 0 } ?: Long.MAX_VALUE),
        speed = ui.speed.toFloat(),
    )
}
