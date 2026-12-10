package app.nova.player.mpv

import android.view.Surface
import app.nova.player.playback.DiagnosticEntry
import app.nova.player.playback.EndReason
import app.nova.player.playback.EngineResult
import app.nova.player.playback.LogLine
import app.nova.player.playback.PlaybackEngine
import app.nova.player.playback.PlaybackError
import app.nova.player.playback.PlaybackEvent
import app.nova.player.playback.PlaybackPhase
import app.nova.player.playback.PlaybackState
import app.nova.player.playback.AspectMode
import app.nova.player.playback.TrackList
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * [PlaybackEngine] on top of an [MpvBackend].
 *
 * Threading: every backend call runs on [dispatcher] (one thread). Backend callbacks come from
 * libmpv's event thread and only touch the thread-safe flows below. Fields marked "engine thread"
 * are only read or written inside [onNative] blocks.
 */
class MpvPlaybackEngine(
    private val backend: MpvBackend,
    private val dispatcher: CoroutineDispatcher,
    private val config: MpvEngineConfig = MpvEngineConfig(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** Blocking sleep used while waiting for the video output to shut down. */
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    /** How long [detachSurface] waits for the video output to release the Surface. */
    private val voShutdownTimeoutMs: Long = 750,
) : PlaybackEngine, MpvEventListener {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<PlaybackEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()

    private val _logs = MutableStateFlow<List<LogLine>>(emptyList())
    override val logs: StateFlow<List<LogLine>> = _logs.asStateFlow()

    private val _tracks = MutableStateFlow(TrackList.EMPTY)
    override val tracks: StateFlow<TrackList> = _tracks.asStateFlow()

    /** Runs follow-up work on the engine thread (track refresh), started from mpv callbacks. */
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val trackRefreshQueued = AtomicBoolean(false)
    private val propertyReader = object : PropertyReader {
        override fun string(name: String): String? = backend.getPropertyString(name)
        override fun int(name: String): Int? = backend.getPropertyInt(name)
        override fun bool(name: String): Boolean? = backend.getPropertyBoolean(name)
    }

    // ---- engine thread only ----
    private var started = false
    private var released = false
    private var surfaceAttached = false
    private var voDisabledByDetach = false
    private var pendingLoad: PendingLoad? = null
    private val rejectedOptions = mutableListOf<String>()

    private suspend fun <T> onNative(block: () -> T): T = withContext(dispatcher) { block() }

    // ------------------------------------------------------------------ lifecycle

    override suspend fun start(): EngineResult = onNative {
        if (released) return@onNative fail(NovaErrorCode.NOT_CREATED, "Engine was released")
        if (started) return@onNative EngineResult.Ok

        var code = backend.create()
        if (code != MpvErrorCode.SUCCESS) {
            val detail = backend.nativeLoadError()
            return@onNative startFailed(code, "libmpv could not be created", detail)
        }
        backend.listener = this

        for ((name, value) in config.preInitOptions()) {
            val result = backend.setOption(name, value)
            if (result != MpvErrorCode.SUCCESS) {
                val msg = "option $name=$value rejected: ${errorText(result)}"
                rejectedOptions += msg
                appendLog(MpvLogLevel.ERROR, "nova", msg)
            }
        }

        code = backend.init()
        if (code != MpvErrorCode.SUCCESS) {
            backend.listener = null
            backend.destroy()
            return@onNative startFailed(code, "libmpv could not be initialized", null)
        }

        for ((name, format) in OBSERVED) {
            val result = backend.observe(name, format)
            if (result != MpvErrorCode.SUCCESS) {
                appendLog(MpvLogLevel.ERROR, "nova", "observe $name failed: ${errorText(result)}")
            }
        }
        started = true
        _state.update { it.copy(phase = PlaybackPhase.IDLE, error = null) }
        EngineResult.Ok
    }

    override suspend fun release() {
        onNative {
            if (released) return@onNative
            if (started && surfaceAttached) detachNow()
            // Clear the listener first so that teardown callbacks do not touch the state.
            backend.listener = null
            if (started) backend.destroy()
            started = false
            released = true
            pendingLoad = null
            scope.cancel()
            _tracks.value = TrackList.EMPTY
            _state.value = PlaybackState(phase = PlaybackPhase.RELEASED)
        }
    }

    // ------------------------------------------------------------------ surface

    override suspend fun attachSurface(surface: Surface): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (surfaceAttached) {
            return@onNative fail(NovaErrorCode.ALREADY_CREATED, "A surface is already attached")
        }
        val code = backend.attachSurface(surface)
        if (code != MpvErrorCode.SUCCESS) {
            return@onNative fail(code, "Could not attach the surface")
        }
        surfaceAttached = true
        // Make mpv draw into the surface even before a file is loaded.
        logIfFailed("force-window", backend.setOption(MpvOpt.FORCE_WINDOW, "yes"))
        if (voDisabledByDetach) {
            // detachSurface() switched the video output off; switch it back on.
            logIfFailed("vo", backend.setPropertyString(MpvOpt.VO, config.vo))
            voDisabledByDetach = false
        }
        _state.update { it.copy(surfaceAttached = true) }

        val pending = pendingLoad
        pendingLoad = null
        if (pending != null) return@onNative loadNow(pending)
        // A paused video does not redraw into a new Surface by itself (seen on the Note 30).
        // A zero-length exact seek makes mpv render the current frame again.
        val phase = _state.value.phase
        if (_state.value.paused && (phase == PlaybackPhase.READY || phase == PlaybackPhase.ENDED)) {
            logIfFailed("redraw seek", backend.command(listOf(MpvCmd.SEEK, "0", "relative+exact")))
        }
        EngineResult.Ok
    }

    override suspend fun surfaceSizeChanged(width: Int, height: Int): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (!surfaceAttached) return@onNative EngineResult.Ok
        val code = backend.setPropertyString(MpvProp.ANDROID_SURFACE_SIZE, "${width}x$height")
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not set the surface size") else EngineResult.Ok
    }

    override suspend fun detachSurface(): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (!surfaceAttached) return@onNative EngineResult.Ok
        detachNow()
    }

    /**
     * The order matters: the video output has to stop using the Surface before the native side
     * releases it. mpv has no event for "VO is gone", so this polls `vo-configured`; if the VO is
     * still up after the timeout we detach anyway and log it (documented risk R1).
     */
    private fun detachNow(): EngineResult {
        logIfFailed("vo=null", backend.setPropertyString(MpvOpt.VO, "null"))
        logIfFailed("force-window", backend.setPropertyString(MpvOpt.FORCE_WINDOW, "no"))
        voDisabledByDetach = true

        val deadline = clock() + voShutdownTimeoutMs
        while (backend.getPropertyBoolean(MpvProp.VO_CONFIGURED) == true) {
            if (clock() >= deadline) {
                appendLog(MpvLogLevel.WARN, "nova", "video output still configured after ${voShutdownTimeoutMs} ms; detaching anyway")
                break
            }
            sleeper(10)
        }

        val code = backend.detachSurface()
        surfaceAttached = false
        _state.update { it.copy(surfaceAttached = false) }
        return if (code != MpvErrorCode.SUCCESS) fail(code, "Could not detach the surface") else EngineResult.Ok
    }

    // ------------------------------------------------------------------ playback

    override suspend fun load(source: String, startPositionSec: Double): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (source.isBlank()) return@onNative fail(NovaErrorCode.BAD_ARGUMENT, "Empty source")
        if (startPositionSec.isNaN() || startPositionSec.isInfinite()) {
            return@onNative fail(NovaErrorCode.BAD_ARGUMENT, "Start position is not a number")
        }
        val request = PendingLoad(source, startPositionSec.coerceAtLeast(0.0))
        if (!surfaceAttached) {
            pendingLoad = request
            _tracks.value = TrackList.EMPTY
            _state.update { it.copy(phase = PlaybackPhase.LOADING, error = null, positionSec = 0.0, durationSec = null) }
            return@onNative EngineResult.Ok
        }
        loadNow(request)
    }

    private fun loadNow(request: PendingLoad): EngineResult {
        _tracks.value = TrackList.EMPTY
        _state.update {
            it.copy(phase = PlaybackPhase.LOADING, error = null, positionSec = 0.0, durationSec = null, title = null)
        }
        resetPerFileState()
        val command = buildList {
            add(MpvCmd.LOADFILE)
            add(request.source)
            add("replace")
            if (request.startSec > 0.0) {
                // index -1 = "append at the end / replace"; the per-file option applies to this file only.
                add("-1")
                add("start=" + String.format(Locale.ROOT, "%.3f", request.startSec))
            }
        }
        val code = backend.command(command)
        if (code != MpvErrorCode.SUCCESS) {
            val error = playbackError(code, "Could not start loading the file")
            _state.update { it.copy(phase = PlaybackPhase.ERROR, error = error) }
            return EngineResult.Failure(error)
        }
        return EngineResult.Ok
    }

    /**
     * mpv keeps settings between files, which is wrong for a player UI: a speed of 2x, an audio
     * delay or a track number chosen for the last video must not leak into the next one (a stale
     * `aid=2` on a file with one audio track would play silence). keep-open also leaves the player
     * paused after the last file ended.
     */
    private fun resetPerFileState() {
        logIfFailed("pause", backend.setPropertyBoolean(MpvProp.PAUSE, false))
        logIfFailed("speed", backend.setPropertyString(MpvProp.SPEED, "1.0"))
        logIfFailed("audio-delay", backend.setPropertyString(MpvProp.AUDIO_DELAY, "0"))
        logIfFailed("sub-delay", backend.setPropertyString(MpvProp.SUB_DELAY, "0"))
        logIfFailed("aid", backend.setPropertyString(MpvProp.AID, "auto"))
        logIfFailed("sid", backend.setPropertyString(MpvProp.SID, "auto"))
    }

    override suspend fun setPaused(paused: Boolean): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        val code = backend.setPropertyBoolean(MpvProp.PAUSE, paused)
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not change pause state") else EngineResult.Ok
    }

    override suspend fun seekTo(positionSec: Double): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (positionSec.isNaN() || positionSec.isInfinite()) {
            return@onNative fail(NovaErrorCode.BAD_ARGUMENT, "Seek position is not a number")
        }
        val target = String.format(Locale.ROOT, "%.3f", positionSec.coerceAtLeast(0.0))
        val code = backend.command(listOf(MpvCmd.SEEK, target, "absolute"))
        if (code != MpvErrorCode.SUCCESS) fail(code, "Seek failed") else EngineResult.Ok
    }

    override suspend fun seekBy(deltaSec: Double): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (deltaSec.isNaN() || deltaSec.isInfinite()) {
            return@onNative fail(NovaErrorCode.BAD_ARGUMENT, "Seek amount is not a number")
        }
        val code = backend.command(listOf(MpvCmd.SEEK, String.format(Locale.ROOT, "%.3f", deltaSec), "relative"))
        if (code != MpvErrorCode.SUCCESS) fail(code, "Seek failed") else EngineResult.Ok
    }

    override suspend fun stop(): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        pendingLoad = null
        val code = backend.command(listOf(MpvCmd.STOP))
        _tracks.value = TrackList.EMPTY
        _state.update {
            it.copy(phase = PlaybackPhase.IDLE, positionSec = 0.0, durationSec = null, title = null, buffering = false, error = null)
        }
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not stop playback") else EngineResult.Ok
    }

    override suspend fun setSpeed(speed: Double): EngineResult = setString(
        MpvProp.SPEED, speed, "playback speed",
    ) { String.format(Locale.ROOT, "%.2f", it.coerceIn(MIN_SPEED, MAX_SPEED)) }

    override suspend fun setVolumePercent(percent: Int): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        val code = backend.setPropertyString(MpvProp.VOLUME, percent.coerceIn(0, MAX_VOLUME_PERCENT).toString())
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not change the volume") else EngineResult.Ok
    }

    override suspend fun setLoopFile(enabled: Boolean): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        val code = backend.setPropertyString(MpvProp.LOOP_FILE, if (enabled) "inf" else "no")
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not change repeat mode") else EngineResult.Ok
    }

    override suspend fun selectAudioTrack(id: Int?): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        val code = backend.setPropertyString(MpvProp.AID, id?.toString() ?: "no")
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not select the audio track") else EngineResult.Ok
    }

    override suspend fun selectSubtitleTrack(id: Int?): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        val code = backend.setPropertyString(MpvProp.SID, id?.toString() ?: "no")
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not select the subtitle track") else EngineResult.Ok
    }

    override suspend fun addSubtitleFile(uri: String): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (uri.isBlank()) return@onNative fail(NovaErrorCode.BAD_ARGUMENT, "Empty subtitle source")
        val code = backend.command(listOf(MpvCmd.SUB_ADD, uri, "select"))
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not load the subtitle file") else EngineResult.Ok
    }

    override suspend fun setSubtitleDelay(seconds: Double): EngineResult = setString(
        MpvProp.SUB_DELAY, seconds, "subtitle delay",
    ) { String.format(Locale.ROOT, "%.3f", it) }

    override suspend fun setAudioDelay(seconds: Double): EngineResult = setString(
        MpvProp.AUDIO_DELAY, seconds, "audio delay",
    ) { String.format(Locale.ROOT, "%.3f", it) }

    override suspend fun setAspect(mode: AspectMode): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        val (aspect, panscan, keep) = when (mode) {
            AspectMode.FIT -> Triple("no", "0.0", "yes")
            AspectMode.FILL -> Triple("no", "1.0", "yes")
            AspectMode.STRETCH -> Triple("no", "0.0", "no")
            AspectMode.RATIO_16_9 -> Triple("16:9", "0.0", "yes")
            AspectMode.RATIO_4_3 -> Triple("4:3", "0.0", "yes")
            AspectMode.RATIO_21_9 -> Triple("21:9", "0.0", "yes")
        }
        var failure: EngineResult = EngineResult.Ok
        for ((name, value) in listOf(
            MpvOpt.VIDEO_ASPECT_OVERRIDE to aspect,
            MpvOpt.PANSCAN to panscan,
            MpvOpt.KEEPASPECT to keep,
        )) {
            val code = backend.setPropertyString(name, value)
            if (code != MpvErrorCode.SUCCESS && failure.isOk) failure = fail(code, "Could not change the picture size ($name)")
        }
        failure
    }

    override suspend fun applyProperties(properties: List<Pair<String, String>>): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        var first: EngineResult.Failure? = null
        for ((name, value) in properties) {
            val code = backend.setPropertyString(name, value)
            if (code != MpvErrorCode.SUCCESS) {
                val failure = fail(code, "Setting $name=$value was refused")
                appendLog(MpvLogLevel.ERROR, "nova", failure.error.message)
                if (first == null) first = failure
            }
        }
        first ?: EngineResult.Ok
    }

    private suspend fun setString(
        name: String,
        value: Double,
        what: String,
        format: (Double) -> String,
    ): EngineResult = onNative {
        if (!started) return@onNative notStarted()
        if (value.isNaN() || value.isInfinite()) {
            return@onNative fail(NovaErrorCode.BAD_ARGUMENT, "The $what is not a number")
        }
        val code = backend.setPropertyString(name, format(value))
        if (code != MpvErrorCode.SUCCESS) fail(code, "Could not change the $what") else EngineResult.Ok
    }

    // ------------------------------------------------------------------ diagnostics

    override suspend fun diagnostics(): List<DiagnosticEntry> = onNative {
        if (!started) return@onNative emptyList()
        fun prop(label: String, name: String) = DiagnosticEntry(label, backend.getPropertyString(name))
        val size = listOf(MpvProp.DWIDTH, MpvProp.DHEIGHT).map { backend.getPropertyString(it) }
        buildList {
            add(prop("mpv", MpvProp.MPV_VERSION))
            add(prop("FFmpeg", MpvProp.FFMPEG_VERSION))
            add(prop("container", MpvProp.FILE_FORMAT))
            add(prop("video codec", MpvProp.VIDEO_CODEC))
            add(prop("audio codec", MpvProp.AUDIO_CODEC))
            add(DiagnosticEntry("video size", if (size.all { it != null }) "${size[0]}x${size[1]}" else null))
            add(prop("container fps", MpvProp.CONTAINER_FPS))
            add(prop("display fps", MpvProp.ESTIMATED_VF_FPS))
            add(prop("hwdec in use", MpvProp.HWDEC_CURRENT))
            add(prop("video output", MpvProp.CURRENT_VO))
            add(prop("audio output", MpvProp.CURRENT_AO))
            add(prop("dropped (vo)", MpvProp.FRAME_DROP_COUNT))
            add(prop("dropped (decoder)", MpvProp.DECODER_FRAME_DROP_COUNT))
            rejectedOptions.forEach { add(DiagnosticEntry("rejected option", it)) }
        }
    }

    // ------------------------------------------------------------------ callbacks (mpv event thread)

    override fun onProperty(name: String) {
        when (name) {
            MpvProp.DURATION -> _state.update { it.copy(durationSec = null) }
            MpvProp.MEDIA_TITLE -> _state.update { it.copy(title = null) }
            MpvProp.TRACK_LIST -> requestTrackRefresh()
        }
    }

    override fun onProperty(name: String, value: Boolean) {
        when (name) {
            MpvProp.PAUSE -> _state.update { it.copy(paused = value) }
            MpvProp.PAUSED_FOR_CACHE -> _state.update { it.copy(buffering = value) }
            MpvProp.EOF_REACHED -> _state.update {
                when {
                    value && it.phase == PlaybackPhase.READY -> it.copy(phase = PlaybackPhase.ENDED)
                    !value && it.phase == PlaybackPhase.ENDED -> it.copy(phase = PlaybackPhase.READY)
                    else -> it
                }
            }
        }
    }

    override fun onProperty(name: String, value: Long) = Unit

    override fun onProperty(name: String, value: Double) {
        when (name) {
            MpvProp.TIME_POS -> _state.update { it.copy(positionSec = value) }
            MpvProp.DURATION -> _state.update { it.copy(durationSec = value) }
        }
    }

    override fun onProperty(name: String, value: String) {
        if (name == MpvProp.MEDIA_TITLE) _state.update { it.copy(title = value) }
    }

    override fun onEvent(eventId: Int) {
        when (eventId) {
            MpvEvent.START_FILE -> {
                _tracks.value = TrackList.EMPTY
                _state.update { it.copy(phase = PlaybackPhase.LOADING, error = null) }
            }
            MpvEvent.FILE_LOADED -> {
                _state.update { it.copy(phase = PlaybackPhase.READY, error = null) }
                requestTrackRefresh()
                _events.tryEmit(PlaybackEvent.FileLoaded)
            }
            MpvEvent.PLAYBACK_RESTART -> _events.tryEmit(PlaybackEvent.PlaybackRestarted)
            MpvEvent.SHUTDOWN -> _events.tryEmit(PlaybackEvent.Shutdown)
        }
    }

    override fun onEndFile(reason: Int, error: Int) {
        val mapped = when (reason) {
            MpvEndFileReason.EOF -> EndReason.EOF
            MpvEndFileReason.STOP -> EndReason.STOP
            MpvEndFileReason.QUIT -> EndReason.QUIT
            MpvEndFileReason.ERROR -> EndReason.ERROR
            MpvEndFileReason.REDIRECT -> EndReason.REDIRECT
            else -> EndReason.UNKNOWN
        }
        var failure: PlaybackError? = null
        if (mapped == EndReason.ERROR) {
            val built = playbackError(error, "The file could not be played")
            failure = built
            _state.update { it.copy(phase = PlaybackPhase.ERROR, error = built) }
        }
        // STOP also happens when a new file replaces the old one; START_FILE follows and wins.
        _events.tryEmit(PlaybackEvent.FileEnded(mapped, failure))
    }

    override fun onLog(prefix: String, level: Int, text: String) {
        appendLog(level, prefix, text.trimEnd('\n', '\r'))
    }

    // ------------------------------------------------------------------ helpers

    /** Called on mpv's event thread; the actual reading happens on the engine thread. */
    private fun requestTrackRefresh() {
        if (!trackRefreshQueued.compareAndSet(false, true)) return
        scope.launch {
            trackRefreshQueued.set(false)
            if (started && !released) _tracks.value = TrackParser.parse(propertyReader)
        }
    }

    private class PendingLoad(val source: String, val startSec: Double)

    private fun appendLog(level: Int, prefix: String, text: String) {
        val line = LogLine(clock(), level, prefix, text)
        _logs.update { (it + line).takeLast(MAX_LOG_LINES) }
    }

    private fun logIfFailed(what: String, code: Int) {
        if (code != MpvErrorCode.SUCCESS) appendLog(MpvLogLevel.ERROR, "nova", "$what failed: ${errorText(code)}")
    }

    private fun errorText(code: Int): String = when (code) {
        NovaErrorCode.NATIVE_UNAVAILABLE -> "native libraries are not available"
        NovaErrorCode.ALREADY_CREATED -> "already created"
        NovaErrorCode.NOT_CREATED -> "not created"
        NovaErrorCode.BAD_ARGUMENT -> "bad argument"
        NovaErrorCode.ENVIRONMENT -> "JNI environment problem"
        else -> if (code <= NovaErrorCode.NATIVE_UNAVAILABLE) {
            "NOVA error $code"
        } else {
            "${backend.errorString(code)} ($code)"
        }
    }

    private fun playbackError(code: Int, what: String, detail: String? = null) =
        PlaybackError(code, "$what: ${errorText(code)}", detail)

    private fun fail(code: Int, what: String): EngineResult.Failure =
        EngineResult.Failure(playbackError(code, what))

    private fun notStarted(): EngineResult.Failure =
        fail(NovaErrorCode.NOT_CREATED, "Engine is not started")

    private fun startFailed(code: Int, what: String, detail: String?): EngineResult.Failure {
        val error = playbackError(code, what, detail)
        _state.update { it.copy(phase = PlaybackPhase.ERROR, error = error) }
        return EngineResult.Failure(error)
    }

    private companion object {
        const val MAX_LOG_LINES = 1500
        const val MIN_SPEED = 0.25
        const val MAX_SPEED = 4.0
        const val MAX_VOLUME_PERCENT = 200

        val OBSERVED = listOf(
            MpvProp.TIME_POS to MpvFormat.DOUBLE,
            MpvProp.DURATION to MpvFormat.DOUBLE,
            MpvProp.PAUSE to MpvFormat.FLAG,
            MpvProp.PAUSED_FOR_CACHE to MpvFormat.FLAG,
            MpvProp.EOF_REACHED to MpvFormat.FLAG,
            MpvProp.MEDIA_TITLE to MpvFormat.STRING,
            // Only "something changed": the list is read property by property on the engine thread.
            MpvProp.TRACK_LIST to MpvFormat.NONE,
        )
    }
}
