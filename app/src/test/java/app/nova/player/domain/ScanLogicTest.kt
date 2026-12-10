package app.nova.player.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanLogicTest {
    // ---- VideoFiles
    @Test fun videoMimeTypeWins() {
        assertTrue(VideoFiles.isVideo("video/x-matroska", "a.bin"))
        assertFalse(VideoFiles.isVideo("audio/mpeg", "song.mp4"))
        assertFalse(VideoFiles.isVideo("image/jpeg", "a.mkv"))
    }

    @Test fun extensionIsUsedOnlyWhenTheMimeTypeIsMissingOrGeneric() {
        assertTrue(VideoFiles.isVideo(null, "Movie.MKV"))
        assertTrue(VideoFiles.isVideo("application/octet-stream", "clip.ts"))
        assertFalse(VideoFiles.isVideo(null, "notes.txt"))
        assertFalse(VideoFiles.isVideo(null, "noextension"))
        assertFalse(VideoFiles.isVideo("application/pdf", "a.mp4"))
    }

    @Test fun titleDropsTheExtension() {
        assertEquals("My.Movie.2020", VideoFiles.titleOf("My.Movie.2020.mkv"))
        assertEquals("plain", VideoFiles.titleOf("plain"))
        assertEquals(".mkv", VideoFiles.titleOf(".mkv"))
    }

    // ---- MediaStore
    private fun row(
        id: Long = 7, name: String? = "Holiday.mp4", title: String? = "Holiday", bucketId: Long? = 99, bucket: String? = "Camera",
        rel: String? = "DCIM/Camera/", data: String? = null,
    ) = MediaStoreRow(id, name, title, 90_000, 5_000_000, 1_700_000_000, 1920, 1080, bucketId, bucket, rel, data)

    private val uriOf = { id: Long -> "content://media/external/video/media/$id" }

    @Test fun mediaStoreRowBecomesAVideoItem() {
        val v = MediaStoreMapping.toVideo(row(), uriOf)
        assertEquals("ms:7", v.id)
        assertEquals("content://media/external/video/media/7", v.uri)
        assertEquals("Holiday", v.title)
        assertEquals("Holiday.mp4", v.fileName)
        assertEquals("ms:99", v.folderKey)
        assertEquals("Camera", v.folderName)
        assertEquals("/storage/emulated/0/DCIM/Camera", v.folderPath)
        assertEquals(VideoSource.MEDIASTORE, v.source)
        assertEquals("1080p", v.resolutionLabel)
    }

    @Test fun missingNamesAndFoldersGetSensibleFallbacks() {
        val v = MediaStoreMapping.toVideo(row(name = null, title = null, bucketId = null, bucket = null, rel = null, data = "/sdcard/Movies/Trips/x.mp4"), uriOf)
        assertEquals("Video 7", v.fileName)
        assertEquals("path:/sdcard/Movies/Trips", v.folderKey)
        assertEquals("Trips", v.folderName)
        val nothing = MediaStoreMapping.toVideo(row(bucketId = null, bucket = null, rel = null, data = null), uriOf)
        assertEquals("Unknown", nothing.folderName)
        assertEquals("path:Unknown", nothing.folderKey)
    }

    @Test fun negativeNumbersAreClamped() {
        val v = MediaStoreMapping.toVideo(row().copy(durationMs = -1, sizeBytes = -5, width = -1, height = -1), uriOf)
        assertEquals(0L, v.durationMs); assertEquals(0L, v.sizeBytes); assertEquals(0, v.width)
    }

    // ---- SAF
    private class Tree(private val dirs: Map<String, List<DocEntry>>) : DocumentSource {
        var calls = 0
        override fun children(parentDocumentId: String): List<DocEntry> { calls++; return dirs[parentDocumentId].orEmpty() }
        override fun uriOf(documentId: String) = "content://tree/$documentId"
    }

    private fun file(id: String, name: String, mime: String? = "video/mp4") = DocEntry(id, name, mime, 1000, 5_000)
    private fun dir(id: String, name: String) = DocEntry(id, name, DocEntry.DIRECTORY_MIME, 0, 0)

    @Test fun walkerFindsVideosInNestedFoldersAndSkipsOtherFiles() {
        val tree = Tree(mapOf(
            "root" to listOf(file("root/a.mp4", "a.mp4"), dir("root/sub", "Sub"), file("root/readme.txt", "readme.txt", "text/plain")),
            "root/sub" to listOf(file("root/sub/b.mkv", "b.mkv", null), file("root/sub/c.jpg", "c.jpg", "image/jpeg")),
        ))
        val scan = SafWalker.scan(tree, "T1", "root", "Movies")
        assertFalse(scan.truncated)
        assertEquals(listOf("a.mp4", "b.mkv"), scan.videos.map { it.fileName })
        val a = scan.videos[0]; val b = scan.videos[1]
        assertEquals("saf:root/a.mp4", a.id)
        assertEquals("content://tree/root/a.mp4", a.uri)
        assertEquals("Movies", a.folderName); assertEquals("Movies", a.folderPath)
        assertEquals("Sub", b.folderName); assertEquals("Movies/Sub", b.folderPath)
        assertTrue(a.folderKey != b.folderKey)
        assertEquals(VideoSource.SAF, a.source)
        assertEquals(5L, a.dateAddedSec)
    }

    @Test fun walkerSurvivesALoopingTree() {
        val tree = Tree(mapOf("root" to listOf(dir("root", "again"), file("root/a.mp4", "a.mp4"))))
        val scan = SafWalker.scan(tree, "T", "root", "R")
        assertEquals(1, scan.videos.size)
        assertEquals(1, tree.calls)
    }

    @Test fun walkerStopsAtTheDepthLimit() {
        val dirs = HashMap<String, List<DocEntry>>()
        for (i in 0..SafWalker.MAX_DEPTH + 3) dirs["d$i"] = listOf(dir("d${i + 1}", "d${i + 1}"), file("d$i/v.mp4", "v$i.mp4"))
        val scan = SafWalker.scan(Tree(dirs), "T", "d0", "d0")
        assertTrue(scan.truncated)
        assertEquals(SafWalker.MAX_DEPTH + 1, scan.videos.size)
    }

    @Test fun walkerStopsAtTheVideoLimit() {
        val many = (0 until SafWalker.MAX_VIDEOS + 10).map { file("r/$it.mp4", "$it.mp4") }
        val scan = SafWalker.scan(Tree(mapOf("r" to many)), "T", "r", "R")
        assertTrue(scan.truncated)
        assertEquals(SafWalker.MAX_VIDEOS, scan.videos.size)
    }
}
