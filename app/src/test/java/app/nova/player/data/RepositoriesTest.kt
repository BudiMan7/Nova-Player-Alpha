package app.nova.player.data

import app.nova.player.data.repo.HistoryRepository
import app.nova.player.data.repo.PlaylistRepository
import app.nova.player.data.repo.SafFolderRepository
import app.nova.player.data.repo.SettingsRepository
import app.nova.player.data.repo.SettingsStore
import app.nova.player.domain.video
import app.nova.player.domain.VideoSource
import app.nova.player.settings.AppSettings
import app.nova.player.settings.DecoderMode
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoriesTest {
    private val clock = AtomicLong(1000)
    private val tick = { clock.incrementAndGet() }
    private val a = video("a", durationMs = 600_000); private val b = video("b", durationMs = 600_000); private val c = video("c")

    // ---- history / resume
    @Test fun recordThenFindReturnsThePosition() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        assertNull(repo.find(a.id))
        repo.record(a, 120_000, 600_000)
        assertEquals(120_000L, repo.find(a.id)!!.positionMs)
        assertEquals(600_000L, repo.find(a.id)!!.durationMs)
    }

    @Test fun anUnknownDurationFallsBackToTheLibraryValue() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        repo.record(a, 5_000, 0)
        assertEquals(600_000L, repo.find(a.id)!!.durationMs)
    }

    @Test fun recentIsNewestFirstAndKeepsTheVideoData() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        repo.record(a, 20_000, 600_000); repo.record(b, 30_000, 600_000); repo.record(a, 40_000, 600_000)
        val recent = repo.recent().first()
        assertEquals(listOf(a.id, b.id), recent.map { it.item.id })
        assertEquals(a, recent[0].item)
        assertEquals(40_000L, recent[0].positionMs)
    }

    @Test fun inProgressExcludesTinyAndFinishedPositions() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        repo.record(a, 3_000, 600_000); repo.record(b, 590_000, 600_000); repo.record(c.copy(durationMs = 600_000), 300_000, 600_000)
        val byId = repo.recent().first().associateBy { it.item.id }
        assertFalse(byId.getValue(a.id).inProgress)
        assertFalse(byId.getValue(b.id).inProgress)
        assertTrue(byId.getValue(b.id).completed)
        assertTrue(byId.getValue(c.id).inProgress)
        assertEquals(0.5f, byId.getValue(c.id).progress, 0.001f)
    }

    @Test fun progressMapCoversStartedVideosOnly() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        repo.record(a, 3_000, 600_000); repo.record(b, 590_000, 600_000); repo.record(c.copy(durationMs = 600_000), 300_000, 600_000)
        val map = repo.progressById().first()
        assertEquals(setOf(b.id, c.id), map.keys)
        assertEquals(1f, map.getValue(b.id), 0f)
        assertEquals(0.5f, map.getValue(c.id), 0.001f)
    }

    @Test fun removeAndClear() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        repo.record(a, 20_000, 600_000); repo.record(b, 20_000, 600_000)
        repo.remove(a.id)
        assertEquals(listOf(b.id), repo.recent().first().map { it.item.id })
        repo.clear()
        assertTrue(repo.recent().first().isEmpty())
    }

    @Test fun savedVideosKeepTheirSource() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao(), tick)
        val saf = a.copy(source = VideoSource.SAF)
        repo.record(saf, 20_000, 600_000)
        assertEquals(VideoSource.SAF, repo.recent().first().single().item.source)
    }

    // ---- playlists
    @Test fun createAddAndReadBackInOrder() = runBlocking {
        val repo = PlaylistRepository(FakePlaylistDao(), tick)
        val id = repo.create("Trip", listOf(a, b))
        assertEquals(2, repo.add(id, listOf(b, c, c.copy(title = "dup"))).let { it + 1 }) // only c is new
        val detail = repo.playlist(id).first()!!
        assertEquals("Trip", detail.name)
        assertEquals(listOf(a, b, c).map { it.id }, detail.videos.map { it.id })
        assertEquals(a, detail.videos[0])
        assertEquals(listOf(a, b, c).map { it.id }, repo.queue(id).map { it.id })
    }

    @Test fun summariesShowCountAndCoverAndNewestFirst() = runBlocking {
        val repo = PlaylistRepository(FakePlaylistDao(), tick)
        val first = repo.create("One", listOf(a, b))
        val second = repo.create("Two")
        val list = repo.playlists().first()
        assertEquals(listOf(second, first), list.map { it.id })
        assertEquals(0, list[0].itemCount); assertNull(list[0].coverUri)
        assertEquals(2, list[1].itemCount); assertEquals(a.uri, list[1].coverUri)
    }

    @Test fun duplicateNamesGetANumber() = runBlocking {
        val repo = PlaylistRepository(FakePlaylistDao(), tick)
        repo.create("Mix"); repo.create("mix"); repo.create("")
        assertEquals(setOf("Mix", "mix (2)", "New playlist"), repo.playlists().first().map { it.name }.toSet())
    }

    @Test fun renameKeepsOwnNameFreeButAvoidsOthers() = runBlocking {
        val repo = PlaylistRepository(FakePlaylistDao(), tick)
        val one = repo.create("One"); repo.create("Two")
        repo.rename(one, "ONE")
        assertEquals("ONE", repo.playlist(one).first()!!.name)
        repo.rename(one, "two")
        assertEquals("two (2)", repo.playlist(one).first()!!.name)
        repo.rename(999, "x") // unknown id: nothing happens
    }

    @Test fun removeMoveAndDelete() = runBlocking {
        val repo = PlaylistRepository(FakePlaylistDao(), tick)
        val id = repo.create("L", listOf(a, b, c))
        repo.move(id, 2, 0)
        assertEquals(listOf("c", "a", "b"), repo.playlist(id).first()!!.videos.map { it.title })
        repo.move(id, 0, 9) // out of range: unchanged
        assertEquals(listOf("c", "a", "b"), repo.playlist(id).first()!!.videos.map { it.title })
        val entry = repo.playlist(id).first()!!.entries[1]
        repo.removeEntry(entry.itemId)
        assertEquals(listOf("c", "b"), repo.playlist(id).first()!!.videos.map { it.title })
        repo.add(id, listOf(a)) // appended after the existing order
        assertEquals(listOf("c", "b", "a"), repo.playlist(id).first()!!.videos.map { it.title })
        repo.delete(id)
        assertNull(repo.playlist(id).first())
        assertTrue(repo.queue(id).isEmpty())
    }

    // ---- SAF folders
    @Test fun safFoldersAreAddedOnceAndRemoved() = runBlocking {
        val repo = SafFolderRepository(FakeSafFolderDao(), tick)
        repo.add("content://tree/1", "Movies"); repo.add("content://tree/2", "Series"); repo.add("content://tree/1", "Films")
        assertEquals(listOf("Series", "Films"), repo.foldersOnce().map { it.name })
        repo.remove("content://tree/2")
        assertEquals(listOf("content://tree/1"), repo.folders().first().map { it.treeUri })
    }

    // ---- settings
    private class MemoryStore(initial: Map<String, String> = emptyMap()) : SettingsStore {
        val state = MutableStateFlow(initial)
        var failWrites = false
        var failReads = false
        override val data: Flow<Map<String, String>> get() = if (failReads) throw IllegalStateException("corrupt") else state
        override suspend fun write(values: Map<String, String>) {
            if (failWrites) throw IllegalStateException("disk full")
            state.value = state.value + values
        }
    }

    @Test fun settingsStartAsDefaultsAndLoadWhatWasStored() = runBlocking {
        val repo = SettingsRepository(MemoryStore(mapOf("decoder" to "SOFTWARE", "garbage" to "1")))
        assertEquals(AppSettings(), repo.settings.value)
        repo.load()
        assertEquals(DecoderMode.SOFTWARE, repo.settings.value.decoder)
    }

    @Test fun updatesAreVisibleAtOnceAndPersisted() = runBlocking {
        val store = MemoryStore()
        val repo = SettingsRepository(store)
        repo.update { it.copy(deband = true) }
        repo.update { it.copy(subtitleBold = true) } // computed from the first update, not from the disk
        assertTrue(repo.settings.value.deband && repo.settings.value.subtitleBold)
        val reloaded = SettingsRepository(store).also { it.load() }
        assertEquals(repo.settings.value, reloaded.settings.value)
    }

    @Test fun anUnchangedUpdateWritesNothing() = runBlocking {
        val store = MemoryStore()
        val repo = SettingsRepository(store)
        repo.update { it }
        assertTrue(store.state.value.isEmpty())
    }

    @Test fun diskFailuresDoNotLoseTheChangeForThisRun() = runBlocking {
        val store = MemoryStore().also { it.failWrites = true }
        val repo = SettingsRepository(store)
        repo.update { it.copy(deband = true) }
        assertTrue(repo.settings.value.deband)
        val unreadable = MemoryStore().also { it.failReads = true }
        val fresh = SettingsRepository(unreadable)
        fresh.load()
        assertEquals(AppSettings(), fresh.settings.value)
    }

    @Test fun resetGoesBackToDefaults() = runBlocking {
        val repo = SettingsRepository(MemoryStore())
        repo.update { it.copy(deband = true) }
        repo.reset()
        assertEquals(AppSettings(), repo.settings.value)
    }
}
