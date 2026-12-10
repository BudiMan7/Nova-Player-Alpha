package app.nova.player.playback

import android.view.Surface
import app.nova.player.domain.VideoItem
import app.nova.player.mpv.MpvEngineConfig
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

class FakeEngine(val config: MpvEngineConfig) : PlaybackEngine {
    val calls = CopyOnWriteArrayList<String>()
    val stateFlow = MutableStateFlow(PlaybackState())
    val tracksFlow = MutableStateFlow(TrackList.EMPTY)

    @Volatile var startResult: EngineResult = EngineResult.Ok
    @Volatile var loadResult: EngineResult = EngineResult.Ok
    @Volatile var failNext: Set<String> = emptySet()
    @Volatile var throwOnLoad: RuntimeException? = null
    @Volatile var throwOnApply: RuntimeException? = null
    @Volatile var released = false

    override val state: StateFlow<PlaybackState> = stateFlow
    override val tracks: StateFlow<TrackList> = tracksFlow
    override val events: SharedFlow<PlaybackEvent> = MutableSharedFlow(extraBufferCapacity = 8)
    override val logs: StateFlow<List<LogLine>> = MutableStateFlow(emptyList())

    private fun result(name: String): EngineResult =
        if (name in failNext) EngineResult.Failure(PlaybackError(-1, "$name failed")) else EngineResult.Ok

    override suspend fun start(): EngineResult {
        calls += "start"
        if (startResult.isOk) stateFlow.value = PlaybackState(phase = PlaybackPhase.IDLE)
        return startResult
    }

    override suspend fun attachSurface(surface: Surface): EngineResult {
        calls += "attach"
        stateFlow.update { it.copy(surfaceAttached = true) }
        return EngineResult.Ok
    }

    override suspend fun surfaceSizeChanged(width: Int, height: Int): EngineResult {
        calls += "size:${width}x$height"
        return EngineResult.Ok
    }

    override suspend fun detachSurface(): EngineResult {
        calls += "detach"
        stateFlow.update { it.copy(surfaceAttached = false) }
        return EngineResult.Ok
    }

    override suspend fun load(source: String, startPositionSec: Double): EngineResult {
        calls += "load:$source:$startPositionSec"
        throwOnLoad?.let { throw it }
        if (!loadResult.isOk) {
            val failure = loadResult as EngineResult.Failure
            stateFlow.update { it.copy(phase = PlaybackPhase.ERROR, error = failure.error) }
            return loadResult
        }
        tracksFlow.value = TrackList.EMPTY // like the real engine, a new file starts without tracks
        stateFlow.update { it.copy(phase = PlaybackPhase.LOADING, paused = false, positionSec = 0.0, durationSec = null, error = null) }
        return EngineResult.Ok
    }

    override suspend fun setPaused(paused: Boolean): EngineResult {
        calls += "paused:$paused"
        stateFlow.update { it.copy(paused = paused) }
        return EngineResult.Ok
    }

    override suspend fun seekTo(positionSec: Double): EngineResult { calls += "seekTo:$positionSec"; return result("seekTo") }
    override suspend fun seekBy(deltaSec: Double): EngineResult { calls += "seekBy:$deltaSec"; return result("seekBy") }

    override suspend fun stop(): EngineResult {
        calls += "stop"
        stateFlow.update { it.copy(phase = PlaybackPhase.IDLE, positionSec = 0.0, durationSec = null) }
        return EngineResult.Ok
    }

    override suspend fun setSpeed(speed: Double): EngineResult { calls += "speed:$speed"; return result("speed") }
    override suspend fun setVolumePercent(percent: Int): EngineResult { calls += "volume:$percent"; return result("volume") }
    override suspend fun setLoopFile(enabled: Boolean): EngineResult { calls += "loop:$enabled"; return EngineResult.Ok }
    override suspend fun selectAudioTrack(id: Int?): EngineResult { calls += "aid:$id"; return EngineResult.Ok }
    override suspend fun selectSubtitleTrack(id: Int?): EngineResult { calls += "sid:$id"; return EngineResult.Ok }
    override suspend fun addSubtitleFile(uri: String): EngineResult { calls += "subfile:$uri"; return result("subfile") }
    override suspend fun setSubtitleDelay(seconds: Double): EngineResult { calls += "subdelay:$seconds"; return result("subdelay") }
    override suspend fun setAudioDelay(seconds: Double): EngineResult { calls += "audiodelay:$seconds"; return result("audiodelay") }
    override suspend fun setAspect(mode: AspectMode): EngineResult { calls += "aspect:$mode"; return result("aspect") }

    val appliedProperties = CopyOnWriteArrayList<List<Pair<String, String>>>()

    override suspend fun applyProperties(properties: List<Pair<String, String>>): EngineResult {
        calls += "props:${properties.size}"
        throwOnApply?.let { throw it }
        appliedProperties += properties
        return EngineResult.Ok
    }

    override suspend fun diagnostics(): List<DiagnosticEntry> = listOf(DiagnosticEntry("fake", "yes"))

    override suspend fun release() {
        calls += "release"
        released = true
        stateFlow.value = PlaybackState(phase = PlaybackPhase.RELEASED)
    }

    /** Test helper: pretend mpv opened the file and is playing it. */
    fun playing(positionSec: Double, durationSec: Double? = 600.0, paused: Boolean = false) {
        stateFlow.update {
            it.copy(phase = PlaybackPhase.READY, paused = paused, positionSec = positionSec, durationSec = durationSec)
        }
    }

    fun ended() {
        stateFlow.update { it.copy(phase = PlaybackPhase.ENDED, paused = true) }
    }
}

class FakeResumeStore : ResumeStore {
    val entries = ConcurrentHashMap<String, ResumeEntry>()
    val records = CopyOnWriteArrayList<Triple<String, Long, Long>>()

    /** When set, every call throws it (a full disk, a corrupt database). */
    @Volatile var failure: RuntimeException? = null

    /** When set, [find] suspends until it is completed (a slow database read). */
    @Volatile var findGate: CompletableDeferred<Unit>? = null

    override suspend fun find(videoId: String): ResumeEntry? {
        failure?.let { throw it }
        findGate?.await()
        return entries[videoId]
    }

    override suspend fun record(item: VideoItem, positionMs: Long, durationMs: Long) {
        failure?.let { throw it }
        records += Triple(item.id, positionMs, durationMs)
        entries[item.id] = ResumeEntry(positionMs, durationMs)
    }
}

class FakeAudioFocus : AudioFocusPort {
    @Volatile var grant = true
    val requests = AtomicInteger()
    val abandons = AtomicInteger()
    @Volatile var listener: ((FocusChange) -> Unit)? = null

    override fun request(onChange: (FocusChange) -> Unit): Boolean {
        requests.incrementAndGet()
        listener = onChange
        return grant
    }

    override fun abandon() { abandons.incrementAndGet() }

    fun fire(change: FocusChange) = listener!!.invoke(change)
}

class FakeHost : PlaybackHost {
    val started = AtomicInteger()
    val ended = AtomicInteger()
    override fun onSessionStarted() { started.incrementAndGet() }
    override fun onSessionEnded() { ended.incrementAndGet() }
}
