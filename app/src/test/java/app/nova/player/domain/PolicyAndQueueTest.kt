package app.nova.player.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumePolicyTest {
    @Test fun startsFromTheBeginningWhenBarelyStarted() {
        assertEquals(0L, ResumePolicy.decide(9_999, 600_000).startPositionMs)
        assertEquals(0L, ResumePolicy.decide(0, 600_000).startPositionMs)
    }

    @Test fun resumesAFewSecondsBeforeTheStoppingPoint() {
        val d = ResumePolicy.decide(120_000, 600_000)
        assertEquals(117_000L, d.startPositionMs)
        assertFalse(d.completed)
        assertEquals(0.2f, d.progress, 0.0001f)
    }

    @Test fun exactlyTheMinimumResumes() {
        assertEquals(7_000L, ResumePolicy.decide(10_000, 600_000).startPositionMs)
    }

    @Test fun aWatchedVideoRestartsAndIsMarkedCompleted() {
        val d = ResumePolicy.decide(580_000, 600_000) // 96.7 %
        assertTrue(d.completed)
        assertEquals(0L, d.startPositionMs)
        assertTrue(ResumePolicy.decide(570_000, 600_000).completed) // exactly 95 %
        assertFalse(ResumePolicy.decide(569_999, 600_000).completed)
    }

    @Test fun unknownDurationStillResumesButNeverCompletes() {
        val d = ResumePolicy.decide(60_000, 0)
        assertEquals(57_000L, d.startPositionMs)
        assertFalse(d.completed)
        assertEquals(0f, d.progress, 0f)
    }

    @Test fun negativePositionIsTreatedAsZeroAndProgressIsClamped() {
        assertEquals(0L, ResumePolicy.decide(-5, 1000).startPositionMs)
        assertEquals(1f, ResumePolicy.decide(5_000, 1000).progress, 0f)
    }
}

class PlayQueueTest {
    private val a = video("a")
    private val b = video("b")
    private val c = video("c")

    @Test fun rejectsEmptyAndOutOfRange() {
        try { PlayQueue(emptyList()); throw AssertionError("expected failure") } catch (_: IllegalArgumentException) {}
        try { PlayQueue(listOf(a), index = 1); throw AssertionError("expected failure") } catch (_: IllegalArgumentException) {}
    }

    @Test fun ofClampsTheStartIndex() {
        assertEquals(2, PlayQueue.of(listOf(a, b, c), 99).index)
        assertEquals(0, PlayQueue.of(listOf(a, b, c), -4).index)
    }

    @Test fun nextAndPreviousStopAtTheEdgesWithoutRepeat() {
        val q = PlayQueue.of(listOf(a, b, c), 1)
        assertEquals(c, q.nextManual()!!.current)
        assertEquals(a, q.previousManual()!!.current)
        assertNull(PlayQueue.of(listOf(a, b, c), 2).nextManual())
        assertNull(PlayQueue.of(listOf(a, b, c), 0).previousManual())
        assertFalse(PlayQueue.of(listOf(a, b, c), 2).hasNext)
        assertFalse(PlayQueue.of(listOf(a, b, c), 0).hasPrevious)
    }

    @Test fun repeatAllWrapsAround() {
        val last = PlayQueue.of(listOf(a, b, c), 2, RepeatMode.ALL)
        assertEquals(a, last.nextManual()!!.current)
        assertTrue(last.hasNext)
        val first = PlayQueue.of(listOf(a, b, c), 0, RepeatMode.ALL)
        assertEquals(c, first.previousManual()!!.current)
        assertTrue(first.hasPrevious)
    }

    @Test fun repeatOneReplaysOnEndButManualNextStillAdvances() {
        val q = PlayQueue.of(listOf(a, b), 0, RepeatMode.ONE)
        assertSame(q, q.nextOnEnd())
        assertEquals(b, q.nextManual()!!.current)
    }

    @Test fun nextOnEndFinishesTheQueueWithoutRepeat() {
        assertEquals(b, PlayQueue.of(listOf(a, b), 0).nextOnEnd()!!.current)
        assertNull(PlayQueue.of(listOf(a, b), 1).nextOnEnd())
    }

    @Test fun singleItemRepeatAllLoopsOnItself() {
        val q = PlayQueue.single(a).withRepeat(RepeatMode.ALL)
        assertEquals(a, q.nextOnEnd()!!.current)
    }

    @Test fun shuffledKeepsEveryItemAndStartsWithTheChosenOne() {
        val items = (1..20).map { video("v$it") }
        val q = PlayQueue.shuffled(items, first = items[7], random = Random(42))
        assertEquals(items[7], q.current)
        assertEquals(0, q.index)
        assertEquals(items.toSet(), q.items.toSet())
        assertEquals(items.size, q.items.size)
        assertNotNull(PlayQueue.shuffled(items, null, Random(1)).current)
    }
}

class MediaPermissionsTest {
    @Test fun requestedPermissionsFollowTheAndroidVersion() {
        assertEquals(listOf(MediaPermissions.READ_EXTERNAL_STORAGE), MediaPermissions.required(32))
        assertEquals(listOf(MediaPermissions.READ_MEDIA_VIDEO), MediaPermissions.required(33))
        assertEquals(
            listOf(MediaPermissions.READ_MEDIA_VIDEO, MediaPermissions.READ_MEDIA_VISUAL_USER_SELECTED),
            MediaPermissions.required(34),
        )
        assertEquals(MediaPermissions.required(34), MediaPermissions.required(36))
    }

    @Test fun accessLevelsOnAndroid14() {
        assertEquals(MediaAccess.FULL, MediaPermissions.access(34, setOf(MediaPermissions.READ_MEDIA_VIDEO, MediaPermissions.READ_MEDIA_VISUAL_USER_SELECTED)))
        assertEquals(MediaAccess.PARTIAL, MediaPermissions.access(34, setOf(MediaPermissions.READ_MEDIA_VISUAL_USER_SELECTED)))
        assertEquals(MediaAccess.DENIED, MediaPermissions.access(34, emptySet()))
    }

    @Test fun accessLevelsOnOlderVersions() {
        assertEquals(MediaAccess.FULL, MediaPermissions.access(33, setOf(MediaPermissions.READ_MEDIA_VIDEO)))
        assertEquals(MediaAccess.DENIED, MediaPermissions.access(33, setOf(MediaPermissions.READ_EXTERNAL_STORAGE)))
        assertEquals(MediaAccess.FULL, MediaPermissions.access(30, setOf(MediaPermissions.READ_EXTERNAL_STORAGE)))
        assertEquals(MediaAccess.DENIED, MediaPermissions.access(30, setOf(MediaPermissions.READ_MEDIA_VIDEO)))
    }
}

class FormattersTest {
    @Test fun bytesUseBinaryUnits() {
        assertEquals("0 B", Formatters.bytes(0))
        assertEquals("1023 B", Formatters.bytes(1023))
        assertEquals("1.0 KB", Formatters.bytes(1024))
        assertEquals("1.5 KB", Formatters.bytes(1536))
        assertEquals("1.4 GB", Formatters.bytes((1.4 * 1024 * 1024 * 1024).toLong()))
        assertEquals("1.0 TB", Formatters.bytes(1L shl 40))
        assertEquals("2048.0 TB", Formatters.bytes(1L shl 51))
        assertEquals("--", Formatters.bytes(-1))
    }

    @Test fun durationShowsPlaceholderForUnknown() {
        assertEquals("--:--", Formatters.duration(0))
        assertEquals("0:05", Formatters.duration(5_000))
        assertEquals("1:32:10", Formatters.duration((1 * 3600 + 32 * 60 + 10) * 1000L))
    }

    @Test fun subtitleSkipsUnknownParts() {
        val full = video("x", durationMs = 125_000, size = 2048, width = 1920, height = 1080)
        assertEquals("1080p  ·  2:05  ·  2.0 KB", Formatters.videoSubtitle(full))
        assertEquals("", Formatters.videoSubtitle(video("y")))
        assertEquals("2:05", Formatters.videoSubtitle(video("z", durationMs = 125_000)))
    }
}
