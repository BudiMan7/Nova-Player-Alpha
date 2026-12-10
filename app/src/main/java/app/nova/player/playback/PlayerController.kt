package app.nova.player.playback

import android.view.Surface
import app.nova.player.domain.PlayQueue
import app.nova.player.domain.RepeatMode
import app.nova.player.domain.ResumePolicy
import app.nova.player.domain.VideoItem
import app.nova.player.mpv.MpvEngineConfig
import app.nova.player.settings.AppSettings
import app.nova.player.settings.MpvPaths
import app.nova.player.settings.MpvSettingsMapper
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the video engine for the whole app process: the queue, the resume position, audio focus
 * and the settings that reach mpv. Screens, the notification and the media session all talk to
 * this one object, never to the engine.
 *
 * Threading: every public function is meant to be called from the main thread. The ones that
 * change playback return immediately and run in order on [scope] (see [op]).
 */
class PlayerController(
    private val scope: CoroutineScope,
    /** Creates an engine that has not been started yet. */
    private val engineFactory: (MpvEngineConfig) -> PlaybackEngine,
    private val settings: StateFlow<AppSettings>,
    private val paths: MpvPaths?,
    private val resume: ResumeStore,
    private val audioFocus: AudioFocusPort,
    private val host: PlaybackHost = object : PlaybackHost {},
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val random: Random = Random.Default,
) {
    private val mutex = Mutex()

    // ---- touched only inside [op] (or before the first op) ----
    private var engine: PlaybackEngine? = null
    private var engineConfig: MpvEngineConfig? = null
    private var engineJobs: List<Job> = emptyList()
    private var appliedLive: Map<String, String>? = null
    private var queue: PlayQueue? = null
    private var unshuffledItems: List<VideoItem>? = null
    @Volatile private var surface: Surface? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0

    /** Bumped on every attach and detach so that a queued attach for a dead Surface is ignored. */
    @Volatile private var surfaceGeneration = 0
    private var resumeOnFocusGain = false
    private var ducked = false

    // ---- touched by the engine-state collector (main thread) ----
    private var lastPhase = PlaybackPhase.NOT_STARTED
    private var lastPaused = true
    private var lastSavedAtMs = 0L

    /**
     * True while [startCurrent] prepares a new video. The engine keeps reporting the old video
     * until its own load reset runs, and the database read in between lets those reports through;
     * they must not be saved under the new video's id. [startCurrent] re-reads the state at the end.
     */
    private var loadInFlight = false

    /** An error raised by the controller itself rather than reported by the engine. */
    private var controllerError: PlaybackError? = null

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    private val _position = MutableStateFlow(PlaybackPosition())
    val position: StateFlow<PlaybackPosition> = _position.asStateFlow()

    /** Engine log lines of the current player, for the diagnostics screen. */
    val logs: List<LogLine> get() = engine?.logs?.value.orEmpty()

    init {
        scope.launch {
            settings.collect { s ->
                try {
                    mutex.withLock { applyLive(s) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One failing setting must not stop the collector: later changes still have to arrive.
                    _ui.update { it.copy(message = "Could not apply a setting: ${e.message ?: e.javaClass.simpleName}") }
                }
            }
        }
    }

    private fun op(block: suspend () -> Unit): Job = scope.launch {
        try {
            mutex.withLock { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = PlaybackError(UNEXPECTED, "Unexpected error: ${e.message ?: e.javaClass.simpleName}")
            controllerError = error // sticky: the engine's next state update must not hide it
            _ui.update { it.copy(phase = PlaybackPhase.ERROR, error = error) }
        }
    }

    // The history database is a convenience. When it fails (disk full, corrupt file) the video must
    // still play, so these swallow ordinary exceptions; the position is then simply not remembered.

    private suspend fun findResume(videoId: String): ResumeEntry? = try {
        resume.find(videoId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun recordResume(item: VideoItem, positionMs: Long, durationMs: Long) {
        try {
            resume.record(item, positionMs, durationMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // see above
        }
    }

    // ------------------------------------------------------------------ opening videos

    /** Replaces the queue and starts playing its current video. */
    fun open(newQueue: PlayQueue): Job = op {
        saveResumeNow()
        queue = newQueue
        unshuffledItems = null
        startCurrent()
    }

    fun open(item: VideoItem): Job = open(PlayQueue.single(item))

    fun next(): Job = op {
        val q = queue ?: return@op
        val target = q.nextManual() ?: return@op
        saveResumeNow()
        queue = target
        startCurrent()
    }

    /** Restarts the video when it has been playing for a few seconds, otherwise goes back one. */
    fun previous(): Job = op {
        val q = queue ?: return@op
        val eng = engine
        if (eng != null && _position.value.positionSec > RESTART_THRESHOLD_SEC) {
            eng.seekTo(0.0)
            return@op
        }
        val target = q.previousManual() ?: run { eng?.seekTo(0.0); return@op }
        saveResumeNow()
        queue = target
        startCurrent()
    }

    fun playIndex(index: Int): Job = op {
        val q = queue ?: return@op
        if (index !in q.items.indices) return@op
        saveResumeNow()
        queue = q.withIndex(index)
        startCurrent()
    }

    private suspend fun startCurrent() {
        loadInFlight = true
        controllerError = null
        try {
            loadCurrent()
        } finally {
            loadInFlight = false
            engine?.let { onEngineState(it.state.value) }
        }
    }

    private suspend fun loadCurrent() {
        val q = queue ?: return
        val item = q.current
        val s = settings.value
        val durationSec = item.durationMs.takeIf { it > 0 }?.let { it / 1000.0 }
        _position.value = PlaybackPosition(0.0, durationSec)
        _ui.update {
            it.copy(
                item = item, phase = PlaybackPhase.LOADING, error = null, message = null, tracks = TrackList.EMPTY,
                speed = 1.0, volumePercent = 100, aspect = s.defaultAspect,
                subtitleDelaySec = 0.0, audioDelaySec = 0.0,
            ).withQueue(q)
        }
        val eng = ensureEngine(s) ?: return

        var startMs = 0L
        if (s.resumePlayback) {
            val entry = findResume(item.id)
            if (entry != null) {
                val knownDuration = entry.durationMs.takeIf { it > 0 } ?: item.durationMs
                startMs = ResumePolicy.decide(entry.positionMs, knownDuration).startPositionMs
            }
        }
        val gotFocus = audioFocus.request(::onFocusChange)
        resumeOnFocusGain = false
        ducked = false
        lastSavedAtMs = clock()

        val result = eng.load(item.uri, startMs / 1000.0)
        if (result is EngineResult.Failure) {
            _ui.update { it.copy(phase = PlaybackPhase.ERROR, error = result.error) }
            return
        }
        eng.setAspect(s.defaultAspect)
        eng.setLoopFile(q.repeat == RepeatMode.ONE)
        if (!gotFocus) eng.setPaused(true)
        if (startMs > 0) _ui.update { it.copy(message = "Resumed at ${formatTime(startMs / 1000.0)}") }
        host.onSessionStarted()
    }

    // ------------------------------------------------------------------ engine lifecycle

    private suspend fun ensureEngine(s: AppSettings): PlaybackEngine? {
        val wanted = MpvSettingsMapper.engineConfig(s, paths)
        val current = engine
        if (current != null && engineConfig == wanted) return current
        if (current != null) retireEngine(current)

        val fresh = engineFactory(wanted)
        val started = fresh.start()
        if (started is EngineResult.Failure) {
            fresh.release()
            _ui.update { it.copy(phase = PlaybackPhase.ERROR, error = started.error) }
            return null
        }
        engine = fresh
        engineConfig = wanted
        appliedLive = null
        lastPhase = PlaybackPhase.IDLE
        lastPaused = true
        engineJobs = listOf(
            scope.launch { fresh.state.collect { onEngineState(it) } },
            scope.launch { fresh.tracks.collect { t -> _ui.update { it.copy(tracks = t) } } },
        )
        surface?.let { sf ->
            fresh.attachSurface(sf)
            if (surfaceWidth > 0 && surfaceHeight > 0) fresh.surfaceSizeChanged(surfaceWidth, surfaceHeight)
        }
        applyLive(s)
        return fresh
    }

    private suspend fun retireEngine(old: PlaybackEngine) {
        engineJobs.forEach { it.cancel() }
        engineJobs = emptyList()
        engine = null
        engineConfig = null
        appliedLive = null
        old.release()
    }

    private suspend fun applyLive(s: AppSettings) {
        val eng = engine ?: return
        val next = MpvSettingsMapper.liveProperties(s)
        val diff = MpvSettingsMapper.changed(appliedLive, next)
        // An exception leaves appliedLive alone, so the next change sends the failed ones again.
        // A rejected value (a normal failure result) is not retried: mpv would reject it again.
        if (diff.isNotEmpty()) eng.applyProperties(diff)
        appliedLive = next
    }

    // ------------------------------------------------------------------ engine state -> UI state

    private fun onEngineState(st: PlaybackState) {
        if (loadInFlight) return // startCurrent reads the state again when it is done
        val phase = st.phase
        val phaseChanged = phase != lastPhase
        val pausedChanged = st.paused != lastPaused
        val previousPhase = lastPhase
        lastPhase = phase
        lastPaused = st.paused

        val ownError = st.error == null && controllerError != null
        _ui.update {
            it.copy(
                phase = if (ownError) PlaybackPhase.ERROR else phase,
                paused = st.paused, buffering = st.buffering, surfaceAttached = st.surfaceAttached,
                error = st.error ?: controllerError,
            )
        }

        val item = _ui.value.item
        val duration = st.durationSec ?: item?.durationMs?.takeIf { it > 0 }?.let { it / 1000.0 }
        val published = _position.value
        if (phaseChanged || pausedChanged || duration != published.durationSec || abs(st.positionSec - published.positionSec) >= POSITION_STEP_SEC) {
            // A loading player reports position 0; do not wipe the shown position of the old video.
            _position.value = PlaybackPosition(st.positionSec, duration)
        }

        if (item == null) return
        when {
            phase == PlaybackPhase.ENDED && previousPhase != PlaybackPhase.ENDED -> onEnded(item)
            phase == PlaybackPhase.READY && (pausedChanged && st.paused) -> saveAsync(item, st.positionSec, duration)
            phase == PlaybackPhase.READY && !st.paused && clock() - lastSavedAtMs >= SAVE_INTERVAL_MS ->
                saveAsync(item, st.positionSec, duration)
        }
    }

    private fun saveAsync(item: VideoItem, positionSec: Double, durationSec: Double?) {
        // Right after a load the engine still reports 0; saving that would erase the resume point.
        if (positionSec <= 0.0) return
        lastSavedAtMs = clock()
        val positionMs = (positionSec * 1000).toLong().coerceAtLeast(0)
        val durationMs = ((durationSec ?: 0.0) * 1000).toLong().coerceAtLeast(0).takeIf { it > 0 } ?: item.durationMs
        scope.launch { recordResume(item, positionMs, durationMs) }
    }

    /** Writes the current position before the queue moves on; runs inside [op]. */
    private suspend fun saveResumeNow() {
        val item = _ui.value.item ?: return
        val pos = _position.value
        if (_ui.value.phase != PlaybackPhase.READY && _ui.value.phase != PlaybackPhase.ENDED) return
        if (pos.positionSec <= 0.0 && _ui.value.phase != PlaybackPhase.ENDED) return
        val durationMs = pos.durationMs.takeIf { it > 0 } ?: item.durationMs
        recordResume(item, pos.positionMs, durationMs)
    }

    private fun onEnded(item: VideoItem) {
        val duration = _position.value.durationMs.takeIf { it > 0 } ?: item.durationMs
        // Position = duration, so ResumePolicy treats the video as watched and restarts it next time.
        if (duration > 0) scope.launch { recordResume(item, duration, duration) }
        op {
            val q = queue ?: return@op
            val next = q.nextOnEnd() ?: return@op
            if (next.repeat == RepeatMode.ONE || settings.value.autoPlayNext) {
                queue = next
                startCurrent()
            }
        }
    }

    // ------------------------------------------------------------------ transport

    fun play(): Job = op {
        val eng = engine ?: return@op
        if (_ui.value.phase == PlaybackPhase.ENDED) {
            eng.seekTo(0.0)
        }
        audioFocus.request(::onFocusChange)
        resumeOnFocusGain = false
        eng.setPaused(false)
    }

    fun pause(): Job = op {
        resumeOnFocusGain = false
        engine?.setPaused(true)
    }

    fun togglePause(): Job = op {
        val eng = engine ?: return@op
        if (_ui.value.paused) {
            if (_ui.value.phase == PlaybackPhase.ENDED) eng.seekTo(0.0)
            audioFocus.request(::onFocusChange)
            resumeOnFocusGain = false
            eng.setPaused(false)
        } else {
            resumeOnFocusGain = false
            eng.setPaused(true)
        }
    }

    fun seekTo(positionMs: Long): Job = op { engine?.seekTo(positionMs / 1000.0) }

    fun seekBy(deltaSec: Double): Job = op { engine?.seekBy(deltaSec) }

    fun setSpeed(speed: Double): Job = op {
        val eng = engine ?: return@op
        if (eng.setSpeed(speed).isOk) _ui.update { it.copy(speed = speed.coerceIn(MIN_SPEED, MAX_SPEED)) }
    }

    fun setVolumePercent(percent: Int): Job = op {
        val eng = engine ?: return@op
        val clamped = percent.coerceIn(0, MAX_VOLUME_PERCENT)
        if (eng.setVolumePercent(clamped).isOk) _ui.update { it.copy(volumePercent = clamped) }
    }

    fun setAspect(mode: AspectMode): Job = op {
        val eng = engine ?: return@op
        if (eng.setAspect(mode).isOk) _ui.update { it.copy(aspect = mode) }
    }

    fun selectAudioTrack(id: Int?): Job = op { engine?.selectAudioTrack(id) }

    fun selectSubtitleTrack(id: Int?): Job = op { engine?.selectSubtitleTrack(id) }

    fun addSubtitleFile(uri: String): Job = op {
        val eng = engine ?: return@op
        val result = eng.addSubtitleFile(uri)
        if (result is EngineResult.Failure) _ui.update { it.copy(message = "Could not load that subtitle file") }
    }

    fun setSubtitleDelay(seconds: Double): Job = op {
        val eng = engine ?: return@op
        if (eng.setSubtitleDelay(seconds).isOk) _ui.update { it.copy(subtitleDelaySec = seconds) }
    }

    fun setAudioDelay(seconds: Double): Job = op {
        val eng = engine ?: return@op
        if (eng.setAudioDelay(seconds).isOk) _ui.update { it.copy(audioDelaySec = seconds) }
    }

    // ------------------------------------------------------------------ queue modes

    fun setRepeat(mode: RepeatMode): Job = op { applyRepeat(mode) }

    /** Off, then all, then one, then off again; decided inside [op] so two quick taps move two steps. */
    fun cycleRepeat(): Job = op {
        val q = queue ?: return@op
        applyRepeat(REPEAT_ORDER[(REPEAT_ORDER.indexOf(q.repeat) + 1) % REPEAT_ORDER.size])
    }

    private suspend fun applyRepeat(mode: RepeatMode) {
        val q = queue ?: return
        val updated = q.withRepeat(mode)
        queue = updated
        engine?.setLoopFile(mode == RepeatMode.ONE)
        _ui.update { it.withQueue(updated) }
    }

    /** Shuffling keeps the current video first; switching it off restores the original order. */
    fun setShuffle(on: Boolean): Job = op {
        val q = queue ?: return@op
        if (on == (unshuffledItems != null)) return@op
        if (on) {
            unshuffledItems = q.items
            queue = PlayQueue.shuffled(q.items, q.current, random).withRepeat(q.repeat)
        } else {
            val original = unshuffledItems ?: return@op
            unshuffledItems = null
            queue = PlayQueue.of(original, original.indexOf(q.current), q.repeat)
        }
        _ui.update { it.withQueue(queue!!) }
    }

    fun clearMessage() {
        _ui.update { if (it.message == null) it else it.copy(message = null) }
    }

    // ------------------------------------------------------------------ surface

    fun attachSurface(newSurface: Surface, width: Int, height: Int): Job {
        val generation = ++surfaceGeneration
        return op {
            if (generation != surfaceGeneration) return@op // destroyed again before this ran
            surface = newSurface
            surfaceWidth = width
            surfaceHeight = height
            val eng = engine ?: return@op
            eng.attachSurface(newSurface)
            if (width > 0 && height > 0) eng.surfaceSizeChanged(width, height)
        }
    }

    fun surfaceSizeChanged(width: Int, height: Int): Job = op {
        surfaceWidth = width
        surfaceHeight = height
        if (width > 0 && height > 0) engine?.surfaceSizeChanged(width, height)
    }

    /**
     * Called from `surfaceDestroyed`, which must not return before the video output has let go of
     * the Surface. It therefore blocks the calling thread; the engine does the work on its own
     * thread, so this cannot deadlock with [op] (which never waits for the main thread).
     */
    fun detachSurfaceBlocking() {
        surfaceGeneration++
        surface = null
        val eng = engine ?: return
        runBlocking { eng.detachSurface() }
    }

    // ------------------------------------------------------------------ audio focus

    private fun onFocusChange(change: FocusChange) {
        op {
            val eng = engine ?: return@op
            when (change) {
                FocusChange.LOSS -> {
                    resumeOnFocusGain = false
                    eng.setPaused(true)
                }
                FocusChange.LOSS_TRANSIENT -> if (!_ui.value.paused) {
                    resumeOnFocusGain = true
                    eng.setPaused(true)
                }
                FocusChange.DUCK -> {
                    ducked = true
                    eng.setVolumePercent(DUCK_VOLUME_PERCENT)
                }
                FocusChange.GAIN -> {
                    if (ducked) {
                        ducked = false
                        eng.setVolumePercent(_ui.value.volumePercent)
                    }
                    if (resumeOnFocusGain) {
                        resumeOnFocusGain = false
                        eng.setPaused(false)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ ending

    /** Closes the video, keeps the native player alive for the next one. */
    fun stop(): Job = op {
        saveResumeNow()
        engine?.stop()
        audioFocus.abandon()
        resumeOnFocusGain = false
        ducked = false
        queue = null
        unshuffledItems = null
        controllerError = null
        _position.value = PlaybackPosition()
        _ui.value = PlayerUiState(phase = engine?.state?.value?.phase ?: PlaybackPhase.NOT_STARTED)
        host.onSessionEnded()
    }

    /** Destroys the native player (end of the process, or tests). */
    fun release(): Job = op {
        saveResumeNow()
        engine?.let { retireEngine(it) }
        audioFocus.abandon()
        queue = null
        unshuffledItems = null
        controllerError = null
        _position.value = PlaybackPosition()
        _ui.value = PlayerUiState()
        host.onSessionEnded()
    }

    /** Facts about the running player for the diagnostics screen. */
    suspend fun diagnostics(): List<DiagnosticEntry> = engine?.diagnostics().orEmpty()

    private fun PlayerUiState.withQueue(q: PlayQueue) = copy(
        queueSize = q.items.size, queueIndex = q.index, hasNext = q.hasNext, hasPrevious = q.hasPrevious,
        repeat = q.repeat, shuffle = unshuffledItems != null,
    )

    companion object {
        const val UNEXPECTED = -1000
        const val MIN_SPEED = 0.25
        const val MAX_SPEED = 4.0
        const val MAX_VOLUME_PERCENT = 200
        const val DUCK_VOLUME_PERCENT = 30

        /** Seconds after which "previous" restarts the current video instead of going back. */
        const val RESTART_THRESHOLD_SEC = 3.0

        /** The shown position moves in steps of this many seconds (the engine reports every frame). */
        const val POSITION_STEP_SEC = 0.25
        const val SAVE_INTERVAL_MS = 5_000L

        private val REPEAT_ORDER = listOf(RepeatMode.OFF, RepeatMode.ALL, RepeatMode.ONE)
    }
}
