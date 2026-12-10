package app.nova.player.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistLogicTest {
    private val a = video("a"); private val b = video("b"); private val c = video("c")

    @Test fun newVideosSkipsExistingAndRepeats() {
        assertEquals(listOf(b, c), PlaylistLogic.newVideos(setOf(a.id), listOf(a, b, b, c, a)))
        assertEquals(emptyList<VideoItem>(), PlaylistLogic.newVideos(setOf(a.id, b.id), listOf(a, b)))
    }

    @Test fun moveReordersAndIgnoresBadIndexes() {
        val l = listOf(1, 2, 3, 4)
        assertEquals(listOf(2, 3, 1, 4), PlaylistLogic.move(l, 0, 2))
        assertEquals(listOf(4, 1, 2, 3), PlaylistLogic.move(l, 3, 0))
        assertEquals(l, PlaylistLogic.move(l, 1, 1))
        assertEquals(l, PlaylistLogic.move(l, -1, 2))
        assertEquals(l, PlaylistLogic.move(l, 0, 9))
    }

    @Test fun uniqueNameTrimsDefaultsAndNumbers() {
        assertEquals("Trip", PlaylistLogic.uniqueName("  Trip ", emptyList()))
        assertEquals("New playlist", PlaylistLogic.uniqueName("   ", emptyList()))
        assertEquals("Trip (2)", PlaylistLogic.uniqueName("Trip", listOf("trip")))
        assertEquals("Trip (3)", PlaylistLogic.uniqueName("Trip", listOf("Trip", "Trip (2)")))
        assertEquals(60, PlaylistLogic.uniqueName("x".repeat(100), emptyList()).length)
    }
}
