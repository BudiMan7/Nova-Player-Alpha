package app.nova.player.domain

data class ResumeDecision(
    /** Where playback should start (0 = from the beginning). */
    val startPositionMs: Long,
    /** 0..1, for progress bars. 0 when the duration is unknown. */
    val progress: Float,
    val completed: Boolean,
)

object ResumePolicy {
    /** Positions before this are treated as "not started". */
    const val MIN_RESUME_MS = 10_000L

    /** At or beyond this fraction of the duration a video counts as watched. */
    const val COMPLETED_FRACTION = 0.95

    /** Resume a little before where the user stopped, so context is not lost. */
    const val REWIND_MS = 3_000L

    fun decide(positionMs: Long, durationMs: Long): ResumeDecision {
        val position = positionMs.coerceAtLeast(0)
        val known = durationMs > 0
        val completed = known && position >= durationMs * COMPLETED_FRACTION
        val progress = if (known) (position.toDouble() / durationMs).coerceIn(0.0, 1.0).toFloat() else 0f
        val start = when {
            completed -> 0L
            position < MIN_RESUME_MS -> 0L
            else -> (position - REWIND_MS).coerceAtLeast(0)
        }
        return ResumeDecision(start, progress, completed)
    }
}
