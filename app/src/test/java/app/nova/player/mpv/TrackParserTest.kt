package app.nova.player.mpv

import app.nova.player.playback.TrackList
import app.nova.player.playback.TrackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackParserTest {
    private class MapReader : PropertyReader {
        val strings = mutableMapOf<String, String>()
        val ints = mutableMapOf<String, Int>()
        val bools = mutableMapOf<String, Boolean>()
        override fun string(name: String) = strings[name]
        override fun int(name: String) = ints[name]
        override fun bool(name: String) = bools[name]

        fun track(n: Int, type: String, id: Int?, vararg extra: Pair<String, String>) {
            strings["track-list/$n/type"] = type
            if (id != null) ints["track-list/$n/id"] = id
            for ((k, v) in extra) strings["track-list/$n/$k"] = v
        }
    }

    @Test fun anAbsentCountMeansNoTracks() {
        assertEquals(TrackList.EMPTY, TrackParser.parse(MapReader()))
    }

    @Test fun parsesAMixedFile() {
        val r = MapReader()
        r.ints["track-list/count"] = 4
        r.track(0, "video", 1, "codec" to "hevc")
        r.ints["track-list/0/demux-w"] = 1920
        r.ints["track-list/0/demux-h"] = 1080
        r.track(1, "audio", 1, "lang" to "jpn", "codec" to "flac", "title" to "Original")
        r.ints["track-list/1/demux-channel-count"] = 2
        r.bools["track-list/1/default"] = true
        r.bools["track-list/1/selected"] = true
        r.track(2, "audio", 2, "lang" to "ind", "codec" to "ac3")
        r.ints["track-list/2/demux-channel-count"] = 6
        r.track(3, "sub", 1, "lang" to "eng", "codec" to "subrip")
        r.bools["track-list/3/external"] = true

        val list = TrackParser.parse(r)
        assertEquals(4, list.tracks.size)
        assertEquals(1, list.video.size)
        assertEquals(listOf(1, 2), list.audio.map { it.id })
        assertEquals("jpn", list.selectedAudio?.language)
        assertEquals("Original", list.selectedAudio?.title)
        assertEquals(2, list.audio[0].channels)
        assertEquals(6, list.audio[1].channels)
        assertTrue(list.audio[0].isDefault)
        assertEquals(1920, list.video[0].width)
        assertEquals(1080, list.video[0].height)
        assertTrue(list.subtitles.single().isExternal)
        assertNull(list.selectedSubtitle)
        assertTrue(list.hasMovingVideo)
    }

    @Test fun skipsEntriesWithoutAnIdOrWithAnUnknownType() {
        val r = MapReader()
        r.ints["track-list/count"] = 3
        r.track(0, "audio", null)
        r.track(1, "data", 5)
        r.track(2, "sub", 3)
        val list = TrackParser.parse(r)
        assertEquals(listOf(TrackType.SUBTITLE), list.tracks.map { it.type })
    }

    @Test fun blankTextBecomesNullAndZeroSizesAreIgnored() {
        val r = MapReader()
        r.ints["track-list/count"] = 1
        r.track(0, "audio", 1, "title" to "  ", "lang" to "", "codec" to "aac")
        r.ints["track-list/0/demux-channel-count"] = 0
        val t = TrackParser.parse(r).tracks.single()
        assertNull(t.title)
        assertNull(t.language)
        assertEquals("aac", t.codec)
        assertNull(t.channels)
    }

    @Test fun coverArtDoesNotCountAsVideo() {
        val r = MapReader()
        r.ints["track-list/count"] = 2
        r.track(0, "video", 1)
        r.bools["track-list/0/albumart"] = true
        r.track(1, "audio", 1)
        val list = TrackParser.parse(r)
        assertTrue(list.video.single().isImage)
        assertFalse(list.hasMovingVideo)
    }

    @Test fun anAbsurdCountIsCapped() {
        val r = MapReader()
        r.ints["track-list/count"] = 100_000
        for (n in 0 until TrackParser.MAX_TRACKS + 10) r.track(n, "audio", n + 1)
        assertEquals(TrackParser.MAX_TRACKS, TrackParser.parse(r).tracks.size)
        r.ints["track-list/count"] = -3
        assertTrue(TrackParser.parse(r).tracks.isEmpty())
    }
}
