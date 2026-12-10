package app.nova.player.data.library

import app.nova.player.data.repo.SafFolder
import app.nova.player.data.repo.SafFolderRepository
import app.nova.player.domain.MediaAccess
import app.nova.player.domain.SafScan
import app.nova.player.domain.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Reads every video MediaStore knows about. */
fun interface MediaStoreSource {
    suspend fun scan(): List<VideoItem>
}

/** Reads the videos below one folder granted through the document picker. */
fun interface SafSource {
    suspend fun scan(folder: SafFolder): SafScan
}

data class LibraryState(
    val videos: List<VideoItem> = emptyList(),
    val loading: Boolean = false,
    /** True after the first scan finished, whatever it found. */
    val loaded: Boolean = false,
    /** Things the user should know ("A folder is no longer accessible"); empty when all is well. */
    val problems: List<String> = emptyList(),
)

/**
 * The list of all videos from MediaStore and from the folders added by the user. A scan never
 * throws: a failing source becomes a [LibraryState.problems] entry and the other sources still count.
 */
class LibraryRepository(
    private val scope: CoroutineScope,
    private val mediaStore: MediaStoreSource,
    private val saf: SafSource,
    private val safFolders: SafFolderRepository,
    private val access: () -> MediaAccess,
) {
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()
    private var job: Job? = null

    /** Starts a scan; a scan that is still running is replaced. */
    fun refresh(): Job {
        job?.cancel()
        val started = scope.launch { scan() }
        job = started
        return started
    }

    private suspend fun scan() {
        _state.update { it.copy(loading = true) }
        val problems = mutableListOf<String>()
        val found = LinkedHashMap<String, VideoItem>() // by uri: the same file can come from two sources

        if (access() != MediaAccess.DENIED) {
            try {
                for (v in mediaStore.scan()) found.putIfAbsent(v.uri, v)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problems += "Could not read the media library: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        val folders = try { safFolders.foldersOnce() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
        for (folder in folders) {
            try {
                val result = saf.scan(folder)
                for (v in result.videos) found.putIfAbsent(v.uri, v)
                if (result.truncated) problems += "\"${folder.name}\" is very large; only part of it is listed."
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                problems += "No access to \"${folder.name}\" any more. Remove it and add it again."
            } catch (e: Exception) {
                problems += "Could not read \"${folder.name}\": ${e.message ?: e.javaClass.simpleName}"
            }
        }
        _state.value = LibraryState(videos = found.values.toList(), loading = false, loaded = true, problems = problems)
    }
}
