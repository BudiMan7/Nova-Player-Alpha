package app.nova.player.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLogicTest {
    private fun titles(list: List<VideoItem>) = list.map { it.title }

    @Test fun naturalOrderPutsEpisode2BeforeEpisode10() {
        val sorted = listOf("Episode 10", "Episode 2", "Episode 1").sortedWith(NaturalOrder)
        assertEquals(listOf("Episode 1", "Episode 2", "Episode 10"), sorted)
    }

    @Test fun naturalOrderIgnoresCaseAndLeadingZeros() {
        assertTrue(NaturalOrder.compare("a", "B") < 0)
        assertTrue(NaturalOrder.compare("file007", "file8") < 0)
        assertTrue(NaturalOrder.compare("file08", "file8") != 0) // tie-break keeps the order total
        assertEquals(0, NaturalOrder.compare("same", "same"))
    }

    @Test fun naturalOrderHandlesPrefixesAndEmptyStrings() {
        assertTrue(NaturalOrder.compare("", "a") < 0)
        assertTrue(NaturalOrder.compare("ab", "abc") < 0)
        assertTrue(NaturalOrder.compare("S01E09", "S01E10") < 0)
    }

    @Test fun naturalOrderIsConsistentForSorting() {
        // A broken comparator makes sortedWith throw "Comparison method violates its general contract".
        val names = (1..300).map { "Clip ${(it * 37) % 101} part ${it % 7}" } + listOf("", "Z", "z", "10", "9", "09")
        val sorted = names.sortedWith(NaturalOrder)
        assertEquals(names.size, sorted.size)
        for (i in 0 until sorted.size - 1) assertTrue(NaturalOrder.compare(sorted[i], sorted[i + 1]) <= 0)
    }

    @Test fun sortByTitleAscendingAndDescending() {
        val v = listOf(video("b"), video("A"), video("c10"), video("c9"))
        assertEquals(listOf("A", "b", "c9", "c10"), titles(LibraryLogic.sort(v, SortSpec(SortKey.TITLE, true))))
        assertEquals(listOf("c10", "c9", "b", "A"), titles(LibraryLogic.sort(v, SortSpec(SortKey.TITLE, false))))
    }

    @Test fun sortByDateNewestFirstIsTheDefault() {
        val v = listOf(video("old", dateAdded = 10), video("new", dateAdded = 30), video("mid", dateAdded = 20))
        assertEquals(listOf("new", "mid", "old"), titles(LibraryLogic.sort(v, SortSpec.Default)))
    }

    @Test fun sortBySizeAndDurationBreakTiesByTitle() {
        val v = listOf(video("b", size = 5, durationMs = 9), video("a", size = 5, durationMs = 9), video("c", size = 1, durationMs = 1))
        assertEquals(listOf("c", "a", "b"), titles(LibraryLogic.sort(v, SortSpec(SortKey.SIZE, true))))
        assertEquals(listOf("c", "a", "b"), titles(LibraryLogic.sort(v, SortSpec(SortKey.DURATION, true))))
    }

    @Test fun sortSpecEncodeDecodeRoundTrip() {
        for (key in SortKey.values()) for (asc in listOf(true, false)) {
            val spec = SortSpec(key, asc)
            assertEquals(spec, SortSpec.decode(spec.encode()))
        }
    }

    @Test fun sortSpecDecodeFallsBackToDefaultOnGarbage() {
        assertEquals(SortSpec.Default, SortSpec.decode(null))
        assertEquals(SortSpec.Default, SortSpec.decode(""))
        assertEquals(SortSpec.Default, SortSpec.decode("TITLE"))
        assertEquals(SortSpec.Default, SortSpec.decode("NOPE:asc"))
        assertEquals(SortSpec.Default, SortSpec.decode("TITLE:sideways"))
        assertEquals(SortSpec.Default, SortSpec.decode("TITLE:asc:extra"))
    }

    @Test fun searchMatchesAllWordsInAnyOrderIgnoringCaseAndAccents() {
        val v = listOf(video("Café Society 2016", folder = "Films"), video("Holiday", folder = "Family"))
        assertEquals(listOf("Café Society 2016"), titles(LibraryLogic.search(v, "cafe 2016")))
        assertEquals(listOf("Café Society 2016"), titles(LibraryLogic.search(v, "SOCIETY cafe")))
        assertEquals(listOf("Holiday"), titles(LibraryLogic.search(v, "family")))   // folder name counts
        assertEquals(emptyList<String>(), titles(LibraryLogic.search(v, "cafe holiday")))
    }

    @Test fun blankSearchReturnsEverything() {
        val v = listOf(video("a"), video("b"))
        assertEquals(v, LibraryLogic.search(v, ""))
        assertEquals(v, LibraryLogic.search(v, "   "))
    }

    @Test fun foldersAreGroupedCountedAndSortedNaturally() {
        val v = listOf(
            video("a", folder = "Season 10", dateAdded = 5, size = 100),
            video("b", folder = "Season 2", dateAdded = 9, size = 50, uri = "content://newest"),
            video("c", folder = "Season 2", dateAdded = 1, size = 25),
        )
        val folders = LibraryLogic.folders(v)
        assertEquals(listOf("Season 2", "Season 10"), folders.map { it.name })
        val s2 = folders[0]
        assertEquals(2, s2.videoCount)
        assertEquals(75L, s2.totalSizeBytes)
        assertEquals(9L, s2.latestDateAddedSec)
        assertEquals("content://newest", s2.coverUri)
    }

    @Test fun inFolderFiltersByKey() {
        val v = listOf(video("a", folder = "X"), video("b", folder = "Y"), video("c", folder = "X"))
        assertEquals(listOf("a", "c"), titles(LibraryLogic.inFolder(v, "key:X")))
        assertTrue(LibraryLogic.inFolder(v, "key:none").isEmpty())
    }

    @Test fun emptyLibraryHasNoFolders() {
        assertTrue(LibraryLogic.folders(emptyList()).isEmpty())
    }

    @Test fun resolutionLabelUsesTheLongerSide() {
        assertNull(ResolutionLabel.of(0, 0))
        assertEquals("1080p", ResolutionLabel.of(1920, 1080))
        assertEquals("1080p", ResolutionLabel.of(1920, 800))   // letterboxed
        assertEquals("1080p", ResolutionLabel.of(1080, 1920))  // portrait
        assertEquals("720p", ResolutionLabel.of(1280, 720))
        assertEquals("480p", ResolutionLabel.of(854, 480))
        assertEquals("SD", ResolutionLabel.of(640, 360))
        assertEquals("1440p", ResolutionLabel.of(2560, 1440))
        assertEquals("4K", ResolutionLabel.of(3840, 2160))
        assertEquals("4K", ResolutionLabel.of(4096, 1716))
        assertEquals("8K", ResolutionLabel.of(7680, 4320))
    }
}
