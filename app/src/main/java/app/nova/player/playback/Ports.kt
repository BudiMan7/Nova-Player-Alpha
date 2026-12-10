package app.nova.player.playback

import app.nova.player.domain.VideoItem

/** Where a video stopped last time. */
data class ResumeEntry(val positionMs: Long, val durationMs: Long)

/** Saves and finds playback positions (backed by the history table). */
interface ResumeStore {
    suspend fun find(videoId: String): ResumeEntry?

    /** Stores the position and marks the video as most recently played. */
    suspend fun record(item: VideoItem, positionMs: Long, durationMs: Long)
}

enum class FocusChange {
    /** Focus is back (or was never lost): resume if we paused for a short interruption, undo ducking. */
    GAIN,

    /** Another app took focus for good (music app, call): pause and stay paused. */
    LOSS,

    /** Short interruption (notification sound, navigation voice): pause and resume afterwards. */
    LOSS_TRANSIENT,

    /** Another app wants to speak over us: lower the volume instead of pausing. */
    DUCK,
}

/** Android audio focus, behind an interface so the controller can be tested without Android. */
interface AudioFocusPort {
    /** Returns true if focus was granted. [onChange] is called on the main thread. */
    fun request(onChange: (FocusChange) -> Unit): Boolean
    fun abandon()
}

/** Told when a playback session starts and ends, so that the app can run its media service. */
interface PlaybackHost {
    fun onSessionStarted() {}
    fun onSessionEnded() {}
}
