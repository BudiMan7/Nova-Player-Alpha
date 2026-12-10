package app.nova.player.playback

import app.nova.player.domain.PlayQueue
import app.nova.player.domain.RepeatMode
import app.nova.player.domain.VideoItem
import app.nova.player.domain.video
import app.nova.player.eventually
import app.nova.player.fakeSurface
import app.nova.player.settings.AppSettings
import app.nova.player.settings.DecoderMode
import app.nova.player.settings.MpvPaths
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Drives the controller with a fake engine on a single "main" thread, like the app does.
 * Operations return their [Job]; tests wait on it with [joined] instead of polling, so an
 * assertion never races with the tail of the operation. Polling ([eventually]) is only used
 * for effects that arrive through the engine-state collector.
 */
class PlayerControllerTest {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "fake-main") }
    private val dispatcher = thread.asCoroutineDispatcher()
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> uncaught += e })

    private val settings = MutableStateFlow(AppSettings())
    private val resume = FakeResumeStore()
    private val focus = FakeAudioFocus()
    private val host = FakeHost()
    private val clock = AtomicLong(1_000_000)
    private val engines = CopyOnWriteArrayList<FakeEngine>()
    private val paths = MpvPaths("/files", "/cache")

    private val controller = PlayerController(
        scope = scope,
        engineFactory = { config -> FakeEngine(config).also { engines += it } },
        settings = settings,
        paths = paths,
        resume = resume,
        audioFocus = focus,
        host = host,
        clock = { clock.get() },
        random = Random(7),
    )

    private val a = video("a", durationMs = 600_000)
    private val b = video("b", durationMs = 600_000)
    private val c = video("c", durationMs = 600_000)

    private val engine get() = engines.last()

    @After fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        thread.shutdownNow()
        // In the app an uncaught exception in the controller's scope would crash the process.
        assertTrue("uncaught exceptions: $uncaught", uncaught.isEmpty())
    }

    private fun Job.joined(): Job {
        runBlocking { join() }
        return this
    }

    /** Waits until everything already queued on the fake main thread, and what that work queues, has run. */
    private fun flush() = repeat(3) { thread.submit {}.get(5, TimeUnit.SECONDS) }

    /**
     * [flush] plus a barrier through the controller's own operation queue (operations run in the
     * order they were launched). Used instead of sleeping before asserting that something did NOT
     * happen. Must not be used while an operation is blocked.
     */
    private fun settle() {
        repeat(3) {
            flush()
            controller.seekBy(0.0).joined()
        }
    }

    private fun open(vararg items: VideoItem, index: Int = 0) {
        controller.open(PlayQueue.of(items.toList(), index)).joined()
    }

    private fun calls(prefix: String) = engine.calls.count { it.startsWith(prefix) }

    // ------------------------------------------------------------------ opening

    @Test fun openingAVideoStartsTheEngineAndLoadsIt() {
        open(a)
        assertEquals(1, engines.size)
        assertEquals("gpu", engine.config.vo)
        assertEquals("mediacodec,mediacodec-copy", engine.config.hwdec)
        assertEquals("/files", engine.config.configDir)
        assertEquals("start", engine.calls.first())
        assertTrue("load:${a.uri}:0.0" in engine.calls)
        assertTrue("aspect:FIT" in engine.calls)
        assertTrue("loop:false" in engine.calls)
        assertEquals(a, controller.ui.value.item)
        assertEquals(1, host.started.get())
        assertEquals(1, focus.requests.get())
        assertEquals(PlaybackPhase.LOADING, controller.ui.value.phase)
        assertNull(controller.ui.value.error)
    }

    @Test fun liveSettingsAreSentAfterStartButBeforeLoad() {
        open(a)
        val firstProps = engine.calls.indexOfFirst { it.startsWith("props:") }
        val load = engine.calls.indexOfFirst { it.startsWith("load:") }
        assertTrue("props at $firstProps, load at $load in ${engine.calls}", firstProps in 0 until load)
        assertTrue(engine.appliedProperties.first().any { it.first == "deband" })
    }

    @Test fun aChangedSettingIsAppliedAloneAndNothingIsRepeated() {
        open(a)
        engine.appliedProperties.clear()
        settings.value = settings.value.copy(deband = true)
        eventually { assertEquals(listOf(listOf("deband" to "yes")), engine.appliedProperties.toList()) }
        settings.value = settings.value.copy(deband = true) // no change
        settings.value = settings.value.copy(subtitleBold = true)
        eventually { assertEquals(2, engine.appliedProperties.size) }
        assertEquals(listOf("sub-bold" to "yes"), engine.appliedProperties.last())
    }

    @Test fun aStartupSettingRestartsTheEngineOnlyWhenTheNextVideoOpens() {
        controller.attachSurface(fakeSurface(), 1080, 2400).joined()
        open(a)
        val first = engine
        assertTrue("attach" in first.calls)
        settings.value = settings.value.copy(decoder = DecoderMode.SOFTWARE)
        settle()
        assertEquals("nothing restarts mid-video", 1, engines.size)
        assertFalse(first.released)

        controller.open(b).joined()
        assertEquals(2, engines.size)
        assertTrue(first.released)
        val second = engine
        assertEquals("no", second.config.hwdec)
        assertTrue("attach" in second.calls)
        assertTrue("size:1080x2400" in second.calls)
        assertTrue(second.calls.any { it.startsWith("load:${b.uri}") })
        assertTrue("the new player gets every live property again", second.appliedProperties.first().size >= 15)
    }

    @Test fun anIdenticalConfigKeepsTheSameEngine() {
        open(a)
        controller.open(b).joined()
        assertEquals(2, calls("load:"))
        assertEquals(1, engines.size)
    }

    // ------------------------------------------------------------------ resume

    @Test fun aSavedPositionIsResumedAFewSecondsEarlier() {
        resume.entries[a.id] = ResumeEntry(120_000, 600_000)
        open(a)
        assertTrue("load:${a.uri}:117.0" in engine.calls)
        assertEquals("Resumed at 1:57", controller.ui.value.message)
        controller.clearMessage()
        assertNull(controller.ui.value.message)
    }

    @Test fun resumeCanBeSwitchedOff() {
        settings.value = settings.value.copy(resumePlayback = false)
        resume.entries[a.id] = ResumeEntry(120_000, 600_000)
        open(a)
        assertTrue("load:${a.uri}:0.0" in engine.calls)
        assertNull(controller.ui.value.message)
    }

    @Test fun aWatchedVideoStartsOverAndTinyPositionsAreIgnored() {
        resume.entries[a.id] = ResumeEntry(590_000, 600_000)
        resume.entries[b.id] = ResumeEntry(4_000, 600_000)
        open(a)
        assertTrue("load:${a.uri}:0.0" in engine.calls)
        controller.open(b).joined()
        assertTrue("load:${b.uri}:0.0" in engine.calls)
    }

    @Test fun theDurationFromTheStoreIsUsedWhenTheLibraryDidNotKnowIt() {
        val unknown = video("u") // durationMs = 0
        resume.entries[unknown.id] = ResumeEntry(590_000, 600_000)
        open(unknown)
        assertTrue("completed video restarts", "load:${unknown.uri}:0.0" in engine.calls)
    }

    @Test fun thePositionIsPublishedInSmallSteps() {
        open(a)
        engine.playing(10.0)
        eventually { assertEquals(10.0, controller.position.value.positionSec, 0.0) }
        engine.playing(10.1) // below the 0.25 s step
        settle()
        assertEquals(10.0, controller.position.value.positionSec, 0.0)
        engine.playing(10.3)
        eventually { assertEquals(10.3, controller.position.value.positionSec, 0.0) }
        assertEquals(600_000L, controller.position.value.durationMs)
    }

    @Test fun thePositionIsSavedEveryFiveSecondsWhilePlaying() {
        open(a)
        engine.playing(10.0)
        settle()
        assertTrue("too early", resume.records.isEmpty())
        clock.addAndGet(5_001)
        engine.playing(15.0)
        eventually { assertEquals(listOf(Triple(a.id, 15_000L, 600_000L)), resume.records.toList()) }
        clock.addAndGet(1_000)
        engine.playing(16.0)
        settle()
        assertEquals(1, resume.records.size)
    }

    @Test fun pausingSavesImmediately() {
        open(a)
        engine.playing(42.0)
        eventually { assertEquals(42.0, controller.position.value.positionSec, 0.0) }
        engine.playing(42.0, paused = true)
        eventually { assertEquals(Triple(a.id, 42_000L, 600_000L), resume.records.lastOrNull()) }
    }

    @Test fun aZeroPositionNeverOverwritesTheSavedOne() {
        resume.entries[a.id] = ResumeEntry(300_000, 600_000)
        open(a)
        engine.playing(0.0, paused = true) // paused before the first time-pos arrived
        settle()
        assertTrue(resume.records.isEmpty())
        assertEquals(300_000L, resume.entries[a.id]!!.positionMs)
    }

    @Test fun aFailingResumeStoreNeverBlocksPlayback() {
        resume.failure = IllegalStateException("disk full")
        open(a, b)
        assertTrue("load:${a.uri}:0.0" in engine.calls)
        engine.playing(10.0)
        clock.addAndGet(6_000)
        engine.playing(16.0) // a periodic save is due and fails
        engine.playing(16.0, paused = true) // and so does the save on pause
        controller.next().joined()
        assertEquals(b, controller.ui.value.item)
        assertTrue("load:${b.uri}:0.0" in engine.calls)
        engine.ended()
        settle()
        assertNull("history failures are not playback errors", controller.ui.value.error)
        // tearDown also asserts that nothing escaped into the scope's uncaught-exception handler
    }

    @Test fun theOldVideosStateIsNeverSavedUnderTheNewVideo() {
        open(a, b)
        engine.playing(100.0)
        eventually { assertEquals(100.0, controller.position.value.positionSec, 0.0) }
        val gate = CompletableDeferred<Unit>()
        resume.findGate = gate // the new video's history lookup is slow
        controller.next()
        eventually { assertEquals(b, controller.ui.value.item) } // started, now suspended in find()
        clock.addAndGet(6_000)
        engine.playing(106.0) // the engine still reports the OLD video
        flush()
        assertTrue("saved under the new id: ${resume.records}", resume.records.none { it.first == b.id })
        gate.complete(Unit)
        eventually { assertTrue("load:${b.uri}:0.0" in engine.calls) }
        settle()
        assertTrue("saved under the new id: ${resume.records}", resume.records.none { it.first == b.id })
        assertEquals(0.0, controller.position.value.positionSec, 0.0)
        assertEquals(PlaybackPhase.LOADING, controller.ui.value.phase)
    }

    // ------------------------------------------------------------------ end of video, queue

    @Test fun theEndMarksTheVideoWatchedAndPlaysTheNextOne() {
        open(a, b)
        engine.playing(599.0)
        engine.ended()
        eventually { assertTrue(resume.records.contains(Triple(a.id, 600_000L, 600_000L))) }
        eventually { assertTrue("load:${b.uri}:0.0" in engine.calls) }
        settle()
        assertEquals(b, controller.ui.value.item)
        assertEquals(1, controller.ui.value.queueIndex)
    }

    @Test fun theLastVideoEndsWithoutLoadingAnything() {
        open(a)
        engine.playing(599.0)
        engine.ended()
        eventually { assertEquals(PlaybackPhase.ENDED, controller.ui.value.phase) }
        settle()
        assertEquals(1, calls("load:"))
    }

    @Test fun autoPlayNextCanBeSwitchedOff() {
        settings.value = settings.value.copy(autoPlayNext = false)
        open(a, b)
        engine.playing(599.0)
        engine.ended()
        eventually { assertEquals(PlaybackPhase.ENDED, controller.ui.value.phase) }
        settle()
        assertEquals(1, calls("load:"))
    }

    @Test fun repeatOneReplaysTheVideoEvenWithoutAutoPlay() {
        settings.value = settings.value.copy(autoPlayNext = false)
        open(a, b)
        controller.setRepeat(RepeatMode.ONE).joined()
        assertTrue("loop:true" in engine.calls)
        engine.playing(599.0)
        engine.ended()
        eventually { assertEquals(2, engine.calls.count { it == "load:${a.uri}:0.0" }) }
    }

    @Test fun repeatAllWrapsToTheFirstVideo() {
        open(a, b, index = 1)
        controller.setRepeat(RepeatMode.ALL).joined()
        engine.playing(599.0)
        engine.ended()
        eventually { assertEquals(a, controller.ui.value.item) }
    }

    @Test fun cycleRepeatGoesOffAllOneOff() {
        open(a, b)
        listOf(RepeatMode.ALL, RepeatMode.ONE, RepeatMode.OFF, RepeatMode.ALL).forEach { expected ->
            controller.cycleRepeat().joined()
            assertEquals(expected, controller.ui.value.repeat)
        }
    }

    @Test fun twoQuickRepeatTapsMoveTwoSteps() {
        open(a, b)
        controller.cycleRepeat()
        controller.cycleRepeat().joined()
        assertEquals(RepeatMode.ONE, controller.ui.value.repeat)
    }

    @Test fun nextSavesTheOldPositionAndLoadsTheNextVideo() {
        open(a, b)
        engine.playing(100.0)
        eventually { assertEquals(100.0, controller.position.value.positionSec, 0.0) }
        controller.next().joined()
        assertTrue("load:${b.uri}:0.0" in engine.calls)
        assertTrue(resume.records.contains(Triple(a.id, 100_000L, 600_000L)))
        assertEquals(1, controller.ui.value.queueIndex)
        assertFalse(controller.ui.value.hasNext)
        assertTrue(controller.ui.value.hasPrevious)
    }

    @Test fun nextAtTheEndOfTheQueueDoesNothing() {
        open(a)
        controller.next().joined()
        assertEquals(1, calls("load:"))
    }

    @Test fun previousRestartsALongPlayedVideoAndGoesBackOtherwise() {
        open(a, b, index = 1)
        engine.playing(50.0)
        eventually { assertEquals(50.0, controller.position.value.positionSec, 0.0) }
        controller.previous().joined()
        assertTrue("seekTo:0.0" in engine.calls)
        assertEquals(b, controller.ui.value.item)

        engine.playing(1.0)
        eventually { assertEquals(1.0, controller.position.value.positionSec, 0.0) }
        controller.previous().joined()
        assertEquals(a, controller.ui.value.item)
        assertTrue("load:${a.uri}:0.0" in engine.calls)
    }

    @Test fun previousOnTheFirstVideoJustRestartsIt() {
        open(a, b)
        controller.previous().joined()
        assertEquals(a, controller.ui.value.item)
        assertEquals(1, calls("load:"))
        assertTrue("seekTo:0.0" in engine.calls)
    }

    @Test fun playIndexJumpsInsideTheQueue() {
        open(a, b, c)
        controller.playIndex(2).joined()
        assertEquals(c, controller.ui.value.item)
        controller.playIndex(9).joined() // out of range: ignored
        assertEquals(c, controller.ui.value.item)
        assertEquals(2, calls("load:"))
    }

    @Test fun shuffleKeepsTheCurrentVideoFirstAndSwitchingOffRestoresTheOrder() {
        val many = (1..8).map { video("v$it", durationMs = 1000) }
        controller.open(PlayQueue.of(many, 3)).joined()
        assertEquals(many[3], controller.ui.value.item)
        controller.setShuffle(true).joined()
        assertTrue(controller.ui.value.shuffle)
        assertEquals(0, controller.ui.value.queueIndex)
        assertEquals(many[3], controller.ui.value.item)
        controller.setShuffle(false).joined()
        assertFalse(controller.ui.value.shuffle)
        assertEquals(3, controller.ui.value.queueIndex)
        assertEquals(8, controller.ui.value.queueSize)
    }

    // ------------------------------------------------------------------ transport and per-video state

    @Test fun phaseAndPausedFollowTheEngine() {
        open(a)
        engine.playing(5.0)
        eventually { assertEquals(PlaybackPhase.READY, controller.ui.value.phase) }
        assertFalse(controller.ui.value.paused)
        engine.playing(5.0, paused = true)
        eventually { assertTrue(controller.ui.value.paused) }
    }

    @Test fun togglePauseFlipsAndRequestsFocusWhenResuming() {
        open(a)
        engine.playing(5.0)
        eventually { assertFalse(controller.ui.value.paused) }
        controller.togglePause().joined()
        eventually { assertTrue(controller.ui.value.paused) }
        val requestsBefore = focus.requests.get()
        controller.togglePause().joined()
        eventually { assertFalse(controller.ui.value.paused) }
        assertEquals(requestsBefore + 1, focus.requests.get())
    }

    @Test fun playingAnEndedVideoStartsFromTheBeginning() {
        open(a)
        engine.playing(599.0)
        engine.ended()
        eventually { assertEquals(PlaybackPhase.ENDED, controller.ui.value.phase) }
        controller.play().joined()
        assertTrue("seekTo:0.0" in engine.calls)
        assertTrue("paused:false" in engine.calls)
    }

    @Test fun speedVolumeAspectAndDelaysAreRememberedOnlyWhenTheEngineAcceptsThem() {
        open(a)
        controller.setSpeed(1.5).joined(); controller.setVolumePercent(150).joined(); controller.setAspect(AspectMode.FILL).joined()
        controller.setSubtitleDelay(-0.5).joined(); controller.setAudioDelay(0.25).joined()
        val ui = controller.ui.value
        assertEquals(1.5, ui.speed, 0.0)
        assertEquals(150, ui.volumePercent)
        assertEquals(AspectMode.FILL, ui.aspect)
        assertEquals(-0.5, ui.subtitleDelaySec, 0.0)
        assertEquals(0.25, ui.audioDelaySec, 0.0)

        engine.failNext = setOf("speed", "aspect", "volume", "subdelay", "audiodelay")
        controller.setSpeed(3.0).joined(); controller.setAspect(AspectMode.STRETCH).joined()
        controller.setVolumePercent(10).joined(); controller.setSubtitleDelay(9.0).joined(); controller.setAudioDelay(9.0).joined()
        assertEquals(ui, controller.ui.value)
    }

    @Test fun speedAndVolumeAreClampedInTheUiStateToo() {
        open(a)
        controller.setSpeed(9.0).joined()
        assertEquals(4.0, controller.ui.value.speed, 0.0)
        controller.setVolumePercent(500).joined()
        assertEquals(200, controller.ui.value.volumePercent)
        assertTrue("volume:200" in engine.calls)
    }

    @Test fun perVideoStateResetsWhenTheNextVideoStarts() {
        open(a, b)
        controller.setSpeed(2.0).joined(); controller.setAudioDelay(1.0).joined()
        assertEquals(2.0, controller.ui.value.speed, 0.0)
        controller.next().joined()
        assertEquals(b, controller.ui.value.item)
        assertEquals(1.0, controller.ui.value.speed, 0.0)
        assertEquals(0.0, controller.ui.value.audioDelaySec, 0.0)
        assertEquals(settings.value.defaultAspect, controller.ui.value.aspect)
    }

    @Test fun trackListFromTheEngineReachesTheUiAndResetsOnTheNextVideo() {
        open(a, b)
        val tracks = TrackList(listOf(TrackInfo(1, TrackType.AUDIO, language = "eng", isSelected = true)))
        engine.tracksFlow.value = tracks
        eventually { assertEquals(tracks, controller.ui.value.tracks) }
        controller.next().joined()
        assertEquals(b, controller.ui.value.item)
        eventually { assertEquals(TrackList.EMPTY, controller.ui.value.tracks) }
    }

    @Test fun trackSelectionAndSubtitleFilesAreForwarded() {
        open(a)
        controller.selectAudioTrack(2).joined(); controller.selectSubtitleTrack(null).joined()
        assertTrue("aid:2" in engine.calls)
        assertTrue("sid:null" in engine.calls)
        controller.addSubtitleFile("content://subs/1").joined()
        assertTrue("subfile:content://subs/1" in engine.calls)
        assertNull(controller.ui.value.message)
        engine.failNext = setOf("subfile")
        controller.addSubtitleFile("content://subs/bad").joined()
        assertEquals("Could not load that subtitle file", controller.ui.value.message)
    }

    @Test fun seekingGoesThroughInMillisecondsAndSeconds() {
        open(a)
        controller.seekTo(90_500).joined(); controller.seekBy(-10.0).joined()
        assertTrue("seekTo:90.5" in engine.calls)
        assertTrue("seekBy:-10.0" in engine.calls)
    }

    @Test fun controlsDoNothingWithoutAnEngine() {
        controller.play().joined(); controller.pause().joined(); controller.togglePause().joined()
        controller.seekBy(5.0).joined(); controller.setSpeed(2.0).joined(); controller.next().joined()
        controller.previous().joined(); controller.setShuffle(true).joined(); controller.cycleRepeat().joined()
        assertTrue(engines.isEmpty())
        assertNull(controller.ui.value.item)
        assertNull(controller.ui.value.error)
    }

    // ------------------------------------------------------------------ audio focus

    @Test fun aLongFocusLossPausesAndStaysPaused() {
        open(a)
        engine.playing(5.0)
        eventually { assertFalse(controller.ui.value.paused) }
        focus.fire(FocusChange.LOSS)
        settle()
        assertEquals(1, engine.calls.count { it == "paused:true" })
        focus.fire(FocusChange.GAIN)
        settle()
        assertEquals(1, engine.calls.count { it == "paused:true" })
        assertEquals("a permanent loss is never undone by a later gain", 0, engine.calls.count { it == "paused:false" })
    }

    @Test fun aShortFocusLossPausesAndResumesWhenFocusReturns() {
        open(a)
        engine.playing(5.0)
        eventually { assertFalse(controller.ui.value.paused) }
        focus.fire(FocusChange.LOSS_TRANSIENT)
        settle()
        assertTrue(controller.ui.value.paused)
        focus.fire(FocusChange.GAIN)
        settle()
        assertFalse(controller.ui.value.paused)
    }

    @Test fun aShortLossWhileAlreadyPausedDoesNotResumeLater() {
        open(a)
        engine.playing(5.0, paused = true)
        eventually { assertTrue(controller.ui.value.paused) }
        focus.fire(FocusChange.LOSS_TRANSIENT)
        focus.fire(FocusChange.GAIN)
        settle()
        assertTrue(controller.ui.value.paused)
        assertEquals(0, engine.calls.count { it == "paused:false" })
    }

    @Test fun aManualPauseDuringAShortLossIsNotUndoneByTheGain() {
        open(a)
        engine.playing(5.0)
        eventually { assertFalse(controller.ui.value.paused) }
        focus.fire(FocusChange.LOSS_TRANSIENT)
        settle()
        controller.pause().joined() // the user decides to stay paused
        focus.fire(FocusChange.GAIN)
        settle()
        assertTrue(controller.ui.value.paused)
        assertEquals(0, engine.calls.count { it == "paused:false" })
    }

    @Test fun duckingLowersTheVolumeAndGainRestoresIt() {
        open(a)
        controller.setVolumePercent(120).joined()
        focus.fire(FocusChange.DUCK)
        settle()
        assertTrue("volume:30" in engine.calls)
        assertEquals("the stored volume is not touched by ducking", 120, controller.ui.value.volumePercent)
        focus.fire(FocusChange.GAIN)
        settle()
        assertEquals(2, engine.calls.count { it == "volume:120" })
    }

    @Test fun whenFocusIsDeniedTheVideoStartsPaused() {
        focus.grant = false
        open(a)
        assertTrue("paused:true" in engine.calls)
    }

    // ------------------------------------------------------------------ stop, release, errors

    @Test fun stopSavesClosesTheSessionAndClearsTheState() {
        open(a)
        engine.playing(77.0)
        eventually { assertEquals(77.0, controller.position.value.positionSec, 0.0) }
        controller.stop().joined()
        assertNull(controller.ui.value.item)
        assertTrue("stop" in engine.calls)
        assertTrue(resume.records.contains(Triple(a.id, 77_000L, 600_000L)))
        assertEquals(1, focus.abandons.get())
        assertEquals(1, host.ended.get())
        assertEquals(0.0, controller.position.value.positionSec, 0.0)
        assertFalse("the native player stays alive", engine.released)
    }

    @Test fun afterStopTheEnginesLateReportsDoNotBringTheVideoBack() {
        open(a)
        engine.playing(77.0)
        eventually { assertEquals(77.0, controller.position.value.positionSec, 0.0) }
        controller.stop().joined()
        val saved = resume.records.size
        clock.addAndGet(10_000)
        engine.playing(80.0)
        settle()
        assertNull(controller.ui.value.item)
        assertEquals(saved, resume.records.size)
    }

    @Test fun releaseDestroysTheEngine() {
        open(a)
        engine.playing(3.0)
        controller.release().joined()
        assertTrue(engine.released)
        assertNull(controller.ui.value.item)
        assertEquals(PlaybackPhase.NOT_STARTED, controller.ui.value.phase)
        assertEquals(1, host.ended.get())
    }

    @Test fun aLoadFailureShowsAnErrorAndTheNextOpenWorks() {
        val bad = PlaybackError(-13, "Unsupported format")
        open(a)
        engine.loadResult = EngineResult.Failure(bad)
        controller.open(b).joined()
        assertEquals(bad, controller.ui.value.error)
        assertEquals(PlaybackPhase.ERROR, controller.ui.value.phase)
        assertEquals(b, controller.ui.value.item)
        engine.loadResult = EngineResult.Ok
        controller.open(c).joined()
        assertNull(controller.ui.value.error)
        assertEquals(c, controller.ui.value.item)
    }

    @Test fun anEngineThatCannotStartShowsAnErrorAndIsRetriedLater() {
        val failing = PlaybackError(-3, "mpv_create failed")
        var attempts = 0
        val c2 = PlayerController(
            scope, { config -> FakeEngine(config).also { engines += it; if (attempts++ == 0) it.startResult = EngineResult.Failure(failing) } },
            settings, paths, resume, focus,
        )
        c2.open(a).joined()
        assertEquals(failing, c2.ui.value.error)
        assertEquals(PlaybackPhase.ERROR, c2.ui.value.phase)
        assertTrue("the failed engine is released", engines.first().released)
        c2.open(a).joined()
        assertNull(c2.ui.value.error)
        assertEquals(2, engines.size)
        assertTrue(engines.last().calls.any { it.startsWith("load:") })
    }

    @Test fun anUnexpectedExceptionBecomesAnErrorAndDoesNotJamTheController() {
        open(a)
        engine.throwOnLoad = IllegalStateException("boom")
        controller.open(b).joined()
        assertEquals(PlayerController.UNEXPECTED, controller.ui.value.error?.code)
        assertTrue(controller.ui.value.error!!.message.contains("boom"))
        assertEquals(PlaybackPhase.ERROR, controller.ui.value.phase)
        engine.throwOnLoad = null
        controller.open(c).joined()
        assertEquals(c, controller.ui.value.item)
        assertNull(controller.ui.value.error)
    }

    @Test fun anUnexpectedErrorStaysVisibleWhileTheEngineKeepsReporting() {
        open(a)
        engine.throwOnLoad = IllegalStateException("boom")
        controller.open(b).joined()
        engine.playing(5.0) // the old video's playback goes on
        settle()
        assertEquals(PlayerController.UNEXPECTED, controller.ui.value.error?.code)
        assertEquals(PlaybackPhase.ERROR, controller.ui.value.phase)
    }

    @Test fun aSettingThatThrowsIsRetriedWithTheNextChangeAndDoesNotStopTheCollector() {
        open(a)
        engine.appliedProperties.clear()
        engine.throwOnApply = IllegalStateException("closed")
        settings.value = settings.value.copy(deband = true)
        eventually { assertTrue(controller.ui.value.message?.startsWith("Could not apply a setting") == true) }
        engine.throwOnApply = null
        settings.value = settings.value.copy(subtitleBold = true)
        eventually { assertTrue(engine.appliedProperties.isNotEmpty()) }
        val sent = engine.appliedProperties.flatten().toSet()
        assertTrue("deband is sent again", ("deband" to "yes") in sent)
        assertTrue(("sub-bold" to "yes") in sent)
    }

    // ------------------------------------------------------------------ surface

    @Test fun aSurfaceThatArrivesBeforeTheFirstVideoIsAttachedWhenTheEngineStarts() {
        controller.attachSurface(fakeSurface(), 720, 1280).joined()
        assertTrue("no engine yet", engines.isEmpty())
        open(a)
        assertTrue("attach" in engine.calls && "size:720x1280" in engine.calls)
        assertTrue(engine.calls.indexOf("attach") < engine.calls.indexOfFirst { it.startsWith("load:") })
    }

    @Test fun aSurfaceThatWasDestroyedBeforeItsAttachRanIsIgnored() {
        open(a)
        val gate = CountDownLatch(1)
        val entered = CountDownLatch(1)
        scope.launch { entered.countDown(); gate.await() } // keeps the fake main thread busy
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        controller.attachSurface(fakeSurface(), 100, 100)
        controller.detachSurfaceBlocking()
        gate.countDown()
        settle()
        assertFalse("attach" in engine.calls)
        assertTrue("detach" in engine.calls)
    }

    @Test fun aDestroyedSurfaceIsNotGivenToTheNextEngine() {
        controller.attachSurface(fakeSurface(), 720, 1280).joined()
        controller.detachSurfaceBlocking()
        open(a)
        assertFalse("attach" in engine.calls)
        assertFalse(engine.calls.any { it.startsWith("size:") })
    }

    @Test fun surfaceResizeIsForwarded() {
        open(a)
        controller.attachSurface(fakeSurface(), 100, 100).joined()
        assertTrue("size:100x100" in engine.calls)
        controller.surfaceSizeChanged(200, 300).joined()
        assertTrue("size:200x300" in engine.calls)
        controller.surfaceSizeChanged(0, 0).joined() // a collapsed surface is not forwarded
        assertEquals(3 - 1, calls("size:"))
    }

    @Test fun diagnosticsComeFromTheEngine() {
        open(a)
        val entries = runBlocking { controller.diagnostics() }
        assertEquals(listOf(DiagnosticEntry("fake", "yes")), entries)
        assertNotNull(controller.logs)
    }
}
