@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui.folders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nova.player.R
import app.nova.player.data.repo.SafFolder
import app.nova.player.domain.FolderItem
import app.nova.player.domain.Formatters
import app.nova.player.domain.LibraryLogic
import app.nova.player.domain.PlayQueue
import app.nova.player.domain.VideoItem
import app.nova.player.ui.common.AddToPlaylistDialog
import app.nova.player.ui.common.ConfirmDialog
import app.nova.player.ui.common.EmptyState
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.MenuEntry
import app.nova.player.ui.common.NovaIcon
import app.nova.player.ui.common.OverflowMenu
import app.nova.player.ui.common.Thumbnail
import app.nova.player.ui.common.VideoDetailsDialog
import app.nova.player.ui.common.VideoListRow
import app.nova.player.ui.common.startPlayback
import app.nova.player.ui.home.VideoMenu
import kotlinx.coroutines.launch

@Composable
fun FoldersScreen(onOpenFolder: (String) -> Unit, onAddFolder: () -> Unit) {
    val container = LocalContainer.current
    val library by container.library.state.collectAsStateWithLifecycle()
    val saf by remember(container) { container.safFolders.folders() }.collectAsStateWithLifecycle(emptyList<SafFolder>())
    val folders = remember(library.videos) { LibraryLogic.folders(library.videos) }
    var removing by remember { mutableStateOf<SafFolder?>(null) }
    val scope = rememberCoroutineScope()

    removing?.let { folder ->
        ConfirmDialog(
            title = "Remove \"${folder.name}\"?",
            text = "The folder stays on your phone. NOVA just stops listing it.",
            confirmLabel = "Remove",
            onConfirm = {
                removing = null
                scope.launch {
                    container.safFolders.remove(folder.treeUri)
                    container.library.refresh()
                }
            },
            onDismiss = { removing = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Folders") },
                actions = {
                    IconButton(onClick = onAddFolder) { NovaIcon(R.drawable.ic_create_new_folder, "Add a folder") }
                },
            )
        },
    ) { padding ->
        if (folders.isEmpty() && saf.isEmpty()) {
            EmptyState(R.drawable.ic_folder, "No folders", "Folders with videos show up here.", Modifier.padding(padding)) {
                OutlinedButton(onClick = onAddFolder) { Text("Add a folder") }
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(folders, key = { it.key }) { folder -> FolderRow(folder) { onOpenFolder(folder.key) } }
                if (saf.isNotEmpty()) {
                    item {
                        Text(
                            "Folders you added",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
                        )
                    }
                    items(saf, key = { it.treeUri }) { folder ->
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            NovaIcon(R.drawable.ic_folder, null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Text(folder.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            OverflowMenu(listOf(MenuEntry("Remove") { removing = folder }))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRow(folder: FolderItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(folder.coverUri, Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${folder.videoCount} videos  ·  ${Formatters.bytes(folder.totalSizeBytes)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            folder.path?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        NovaIcon(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FolderDetailScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val key by container.selectedFolderKey.collectAsStateWithLifecycle()
    val library by container.library.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val progress by remember(container) { container.history.progressById() }.collectAsStateWithLifecycle(emptyMap<String, Float>())
    val videos = remember(library.videos, key, settings.sort) {
        key?.let { LibraryLogic.sort(LibraryLogic.inFolder(library.videos, it), settings.sort) }.orEmpty()
    }
    var addTo by remember { mutableStateOf<VideoItem?>(null) }
    var details by remember { mutableStateOf<VideoItem?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
                title = { Text(videos.firstOrNull()?.folderName ?: "Folder", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { NovaIcon(R.drawable.ic_arrow_back, "Back") } },
                actions = {
                    if (videos.isNotEmpty()) {
                        IconButton(onClick = { scope.launch { addAll(container, videos, snackbar) } }) {
                            NovaIcon(R.drawable.ic_playlist_add, "Add all to a playlist")
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (videos.isEmpty()) {
            EmptyState(R.drawable.ic_folder, "Empty folder", "No videos here.", Modifier.padding(padding))
        } else {
            LazyColumn(Modifier.padding(padding)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { startPlayback(context, container, PlayQueue.of(videos)) }) {
                            NovaIcon(R.drawable.ic_play_arrow, null, Modifier.padding(end = 4.dp), MaterialTheme.colorScheme.onPrimary)
                            Text("Play all")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { startPlayback(context, container, PlayQueue.shuffled(videos)) }) {
                            NovaIcon(R.drawable.ic_shuffle, null, Modifier.padding(end = 4.dp))
                            Text("Shuffle")
                        }
                    }
                }
                items(videos, key = { it.id }) { video ->
                    VideoListRow(video, progress[video.id], {
                        startPlayback(context, container, PlayQueue.of(videos, videos.indexOf(video)))
                    }) { VideoMenu(video, { addTo = it }, { details = it }) }
                }
            }
        }
    }
}

/** Adds the whole folder to a new playlist named after the folder (a quick way to make one). */
private suspend fun addAll(container: app.nova.player.app.AppContainer, videos: List<VideoItem>, snackbar: SnackbarHostState) {
    val name = videos.first().folderName
    container.playlists.create(name, videos)
    snackbar.showSnackbar("Playlist \"$name\" created")
}
