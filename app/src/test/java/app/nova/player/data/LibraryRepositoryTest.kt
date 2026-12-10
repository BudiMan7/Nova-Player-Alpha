package app.nova.player.data

import app.nova.player.data.library.LibraryRepository
import app.nova.player.data.library.MediaStoreSource
import app.nova.player.data.library.SafSource
import app.nova.player.data.repo.SafFolder
import app.nova.player.data.repo.SafFolderRepository
import app.nova.player.domain.MediaAccess
import app.nova.player.domain.SafScan
import app.nova.player.domain.VideoItem
import app.nova.player.domain.video
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRepositoryTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun tearDown() = scope.cancel()

    private val a = video("a"); private val b = video("b"); private val c = video("c")
    private val folders = SafFolderRepository(FakeSafFolderDao(), { 1L })
    private var access = MediaAccess.FULL
    private var mediaStoreResult: () -> List<VideoItem> = { listOf(a, b) }
    private var safResult: (SafFolder) -> SafScan = { SafScan(listOf(c), false) }
    private var mediaStoreCalls = 0

    private fun repo() = LibraryRepository(
        scope,
        MediaStoreSource { mediaStoreCalls++; mediaStoreResult() },
        SafSource { safResult(it) },
        folders,
        { access },
    )

    private fun refreshed(r: LibraryRepository) = runBlocking { r.refresh().join(); r.state.value }

    @Test fun startsEmptyAndNotLoaded() {
        val s = repo().state.value
        assertTrue(s.videos.isEmpty()); assertFalse(s.loaded); assertFalse(s.loading)
    }

    @Test fun mediaStoreAndFoldersAreMerged() {
        runBlocking { folders.add("content://tree/1", "Movies") }
        val s = refreshed(repo())
        assertEquals(listOf(a, b, c).map { it.id }, s.videos.map { it.id })
        assertTrue(s.loaded); assertFalse(s.loading); assertTrue(s.problems.isEmpty())
    }

    @Test fun theSameFileFromTwoSourcesAppearsOnce() {
        runBlocking { folders.add("content://tree/1", "Movies") }
        safResult = { SafScan(listOf(a.copy(id = "saf:x"), c), false) } // same uri as a
        val s = refreshed(repo())
        assertEquals(listOf("a", "b", "c"), s.videos.map { it.title })
    }

    @Test fun withoutPermissionMediaStoreIsNotQueriedButFoldersStillWork() {
        access = MediaAccess.DENIED
        runBlocking { folders.add("content://tree/1", "Movies") }
        val s = refreshed(repo())
        assertEquals(0, mediaStoreCalls)
        assertEquals(listOf("c"), s.videos.map { it.title })
        assertTrue(s.loaded)
    }

    @Test fun aFailingMediaStoreIsReportedAndOtherSourcesStillCount() {
        mediaStoreResult = { throw IllegalStateException("db locked") }
        runBlocking { folders.add("content://tree/1", "Movies") }
        val s = refreshed(repo())
        assertEquals(listOf("c"), s.videos.map { it.title })
        assertEquals(1, s.problems.size)
        assertTrue("db locked" in s.problems.single())
    }

    @Test fun aRevokedFolderAsksTheUserToAddItAgain() {
        runBlocking { folders.add("content://tree/1", "Movies"); folders.add("content://tree/2", "Series") }
        safResult = { f -> if (f.name == "Movies") throw SecurityException("revoked") else SafScan(listOf(c), false) }
        val s = refreshed(repo())
        assertEquals(listOf("a", "b", "c"), s.videos.map { it.title })
        assertEquals(1, s.problems.size)
        assertTrue("Movies" in s.problems.single() && "add it again" in s.problems.single())
    }

    @Test fun aTruncatedFolderIsMentioned() {
        runBlocking { folders.add("content://tree/1", "Huge") }
        safResult = { SafScan(listOf(c), true) }
        assertTrue("Huge" in refreshed(repo()).problems.single())
    }

    @Test fun aNewRefreshReplacesARunningOne() {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        var calls = 0
        val r = LibraryRepository(
            scope,
            MediaStoreSource { if (calls++ == 0) { started.complete(Unit); gate.await(); listOf(a) } else listOf(b) },
            SafSource { SafScan(emptyList(), false) }, folders, { access },
        )
        val j1 = r.refresh()
        runBlocking { started.await() } // the first scan is really running, and stuck
        val j2 = r.refresh()
        runBlocking { j2.join(); j1.join() }
        assertEquals(listOf("b"), r.state.value.videos.map { it.title })
        assertTrue(r.state.value.loaded)
    }
}
