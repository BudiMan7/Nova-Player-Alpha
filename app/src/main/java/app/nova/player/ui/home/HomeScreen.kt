@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.nova.player.R
import app.nova.player.app.AppContainer
import app.nova.player.data.repo.HistoryEntry
import app.nova.player.domain.LibraryLogic
import app.nova.player.domain.MediaAccess
import app.nova.player.domain.PlayQueue
import app.nova.player.domain.SortKey
import app.nova.player.domain.SortSpec
import app.nova.player.domain.VideoItem
import app.nova.player.settings.LibraryLayout
import app.nova.player.ui.common.AddToPlaylistDialog
import app.nova.player.ui.common.EmptyState
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.MenuEntry
import app.nova.player.ui.common.NovaIcon
import app.nova.player.ui.common.OverflowMenu
import app.nova.player.ui.common.VideoDetailsDialog
import app.nova.player.ui.common.VideoGridCard
import app.nova.player.ui.common.VideoListRow
import app.nova.player.ui.common.VideoThumbnail
import app.nova.player.ui.common.containerFactory
import app.nova.player.ui.common.startPlayback
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val progress = container.history.progressById()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val recent = container.history.recent(20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<HistoryEntry>())

    fun setSort(spec: SortSpec) {
        container.scope.launch { container.settings.update { it.copy(sort = spec) } }
    }

    fun setLayout(layout: LibraryLayout) {
        container.scope.launch { container.settings.update { it.copy(libraryLayout = layout) } }
    }
}

/** What the permission banner shows, given the access level. */
@Composable
private fun AccessBanner(access: MediaAccess, onGrant: () -> Unit) {
    if (access == MediaAccess.FULL) return
    val text = if (access == MediaAccess.PARTIAL) {
        "You allowed only some videos. Allow all videos to see everything."
    } else {
        "Allow access to videos to show them here."
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onGrant) { Text("Allow") }
    }
}

@Composable
fun HomeScreen(onRequestAccess: () -> Unit, onAddFolder: () -> Unit) {
    val container = LocalContainer.current
    val vm: HomeViewModel = viewModel(factory = containerFactory(container) { HomeViewModel(it) })
    val context = LocalContext.current
    val library by container.library.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val access by container.access.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf<VideoItem?>(null) }
    var details by remember { mutableStateOf<VideoItem?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val videos = remember(library.videos, query, settings.sort) {
        LibraryLogic.sort(LibraryLogic.search(library.videos, query), settings.sort)
    }
    val byId = remember(library.videos) { library.videos.associateBy { it.id } }
    // "Continue watching": unfinished videos that still exist on the phone.
    val continueWatching = remember(recent, byId) {
        recent.filter { it.inProgress }.mapNotNull { entry -> byId[entry.item.id]?.let { entry to it } }
    }

    fun play(video: VideoItem) {
        val index = videos.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
        if (videos.isNotEmpty()) startPlayback(context, container, PlayQueue.of(videos, index))
    }

    addTo?.let { video ->
        AddToPlaylistDialog(listOf(video)) { message ->
            addTo = null
            if (message != null) scope.launch { snackbar.showSnackbar(message) }
        }
    }
    details?.let { VideoDetailsDialog(it) { details = null } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text("Search videos") }, modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text("NOVA")
                    }
                },
                actions = {
                    IconButton(onClick = { if (searching) query = ""; searching = !searching }) {
                        NovaIcon(if (searching) R.drawable.ic_close else R.drawable.ic_search, if (searching) "Close search" else "Search")
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { NovaIcon(R.drawable.ic_sort, "Sort") }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            for ((key, label) in SORT_LABELS) {
                                val selected = settings.sort.key == key
                                DropdownMenuItem(
                                    text = { Text(label + if (selected) (if (settings.sort.ascending) "  ▲" else "  ▼") else "") },
                                    onClick = {
                                        sortMenu = false
                                        // Choosing the active key again flips the direction.
                                        vm.setSort(if (selected) settings.sort.copy(ascending = !settings.sort.ascending) else SortSpec(key, key == SortKey.TITLE))
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = {
                        vm.setLayout(if (settings.libraryLayout == LibraryLayout.GRID) LibraryLayout.LIST else LibraryLayout.GRID)
                    }) {
                        val grid = settings.libraryLayout == LibraryLayout.GRID
                        NovaIcon(if (grid) R.drawable.ic_view_list else R.drawable.ic_grid_view, if (grid) "List view" else "Grid view")
                    }
                    IconButton(onClick = { container.refreshAccess(); container.library.refresh() }) { NovaIcon(R.drawable.ic_refresh, "Refresh") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            AccessBanner(access, onRequestAccess)
            if (library.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            library.problems.forEach {
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            when {
                videos.isEmpty() && (library.loaded || access == MediaAccess.DENIED) -> {
                    if (query.isNotBlank()) {
                        EmptyState(R.drawable.ic_search, "No match", "Nothing found for \"$query\".")
                    } else {
                        EmptyState(R.drawable.ic_video_library, "No videos yet", "Videos on your phone appear here. You can also add a folder by hand.") {
                            if (access != MediaAccess.FULL) Button(onClick = onRequestAccess) { Text("Allow access") }
                            TextButton(onClick = onAddFolder) { Text("Add a folder") }
                        }
                    }
                }
                settings.libraryLayout == LibraryLayout.GRID -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(168.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (continueWatching.isNotEmpty() && query.isBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { ContinueRow(continueWatching, 0.dp) { play(it) } }
                    }
                    items(videos, key = { it.id }) { video ->
                        VideoGridCard(video, progress[video.id], { play(video) }) {
                            VideoMenu(video, { addTo = it }, { details = it })
                        }
                    }
                }
                else -> LazyColumn {
                    if (continueWatching.isNotEmpty() && query.isBlank()) {
                        item { ContinueRow(continueWatching, 16.dp) { play(it) } }
                    }
                    items(videos, key = { it.id }) { video ->
                        VideoListRow(video, progress[video.id], { play(video) }) {
                            VideoMenu(video, { addTo = it }, { details = it })
                        }
                    }
                }
            }
        }
    }
}

private val SORT_LABELS = listOf(
    SortKey.DATE_ADDED to "Date added",
    SortKey.TITLE to "Name",
    SortKey.DURATION to "Duration",
    SortKey.SIZE to "Size",
)

@Composable
fun VideoMenu(video: VideoItem, onAddToPlaylist: (VideoItem) -> Unit, onDetails: (VideoItem) -> Unit) {
    OverflowMenu(listOf(MenuEntry("Add to playlist") { onAddToPlaylist(video) }, MenuEntry("Details") { onDetails(video) }))
}

@Composable
private fun ContinueRow(items: List<Pair<HistoryEntry, VideoItem>>, inset: Dp, onPlay: (VideoItem) -> Unit) {
    Column(Modifier.padding(horizontal = inset)) {
        Text("Continue watching", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(items, key = { it.second.id }) { (entry, video) ->
                Column(Modifier.width(200.dp).clickable { onPlay(video) }) {
                    VideoThumbnail(video, entry.progress, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Text(video.title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}
