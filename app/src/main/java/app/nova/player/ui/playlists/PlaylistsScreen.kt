@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui.playlists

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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.nova.player.data.repo.PlaylistDetail
import app.nova.player.data.repo.PlaylistEntry
import app.nova.player.data.repo.PlaylistSummary
import app.nova.player.domain.PlayQueue
import app.nova.player.ui.common.ConfirmDialog
import app.nova.player.ui.common.EmptyState
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.MenuEntry
import app.nova.player.ui.common.NovaIcon
import app.nova.player.ui.common.OverflowMenu
import app.nova.player.ui.common.TextInputDialog
import app.nova.player.ui.common.Thumbnail
import app.nova.player.ui.common.VideoListRow
import app.nova.player.ui.common.startPlayback
import kotlinx.coroutines.launch

@Composable
fun PlaylistsScreen(onOpen: (Long) -> Unit) {
    val container = LocalContainer.current
    val lists by remember(container) { container.playlists.playlists() }.collectAsStateWithLifecycle(emptyList<PlaylistSummary>())
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<PlaylistSummary?>(null) }
    var deleting by remember { mutableStateOf<PlaylistSummary?>(null) }

    if (creating) {
        TextInputDialog("New playlist", "", "Create", onConfirm = { name ->
            creating = false
            scope.launch { container.playlists.create(name) }
        }, onDismiss = { creating = false })
    }
    renaming?.let { list ->
        TextInputDialog("Rename playlist", list.name, "Rename", onConfirm = { name ->
            renaming = null
            scope.launch { container.playlists.rename(list.id, name) }
        }, onDismiss = { renaming = null })
    }
    deleting?.let { list ->
        ConfirmDialog("Delete \"${list.name}\"?", "The videos stay on your phone.", "Delete", onConfirm = {
            deleting = null
            scope.launch { container.playlists.delete(list.id) }
        }, onDismiss = { deleting = null })
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Playlists") }, actions = {
                IconButton(onClick = { creating = true }) { NovaIcon(R.drawable.ic_add, "New playlist") }
            })
        },
    ) { padding ->
        if (lists.isEmpty()) {
            EmptyState(
                R.drawable.ic_playlist_play, "No playlists",
                "Make a playlist, then add videos from the menu next to any video.",
                Modifier.padding(padding),
            ) { OutlinedButton(onClick = { creating = true }) { Text("New playlist") } }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(lists, key = { it.id }) { list ->
                    Row(Modifier.fillMaxWidth().clickable { onOpen(list.id) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumbnail(list.coverUri, Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(list.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${list.itemCount} videos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OverflowMenu(listOf(MenuEntry("Rename") { renaming = list }, MenuEntry("Delete") { deleting = list }))
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(id: Long, onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val detail by remember(container, id) { container.playlists.playlist(id) }.collectAsStateWithLifecycle(null as PlaylistDetail?)
    val progress by remember(container) { container.history.progressById() }.collectAsStateWithLifecycle(emptyMap<String, Float>())
    val scope = rememberCoroutineScope()
    var seen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    // The playlist was deleted while it was open.
    LaunchedEffect(detail) {
        if (detail != null) seen = true else if (seen) onBack()
    }
    val current = detail

    if (renaming && current != null) {
        TextInputDialog("Rename playlist", current.name, "Rename", onConfirm = { name ->
            renaming = false
            scope.launch { container.playlists.rename(id, name) }
        }, onDismiss = { renaming = false })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current?.name ?: "Playlist", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { NovaIcon(R.drawable.ic_arrow_back, "Back") } },
                actions = {
                    if (current != null) IconButton(onClick = { renaming = true }) { NovaIcon(R.drawable.ic_edit, "Rename") }
                },
            )
        },
    ) { padding ->
        if (current == null || current.entries.isEmpty()) {
            EmptyState(R.drawable.ic_playlist_play, "Empty playlist", "Add videos from the menu next to any video.", Modifier.padding(padding))
        } else {
            val videos = current.videos
            LazyColumn(Modifier.padding(padding)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Button(onClick = { startPlayback(context, container, PlayQueue.of(videos)) }) {
                            NovaIcon(R.drawable.ic_play_arrow, null, Modifier.padding(end = 4.dp), MaterialTheme.colorScheme.onPrimary)
                            Text("Play")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { startPlayback(context, container, PlayQueue.shuffled(videos)) }) {
                            NovaIcon(R.drawable.ic_shuffle, null, Modifier.padding(end = 4.dp))
                            Text("Shuffle")
                        }
                    }
                }
                items(current.entries, key = { it.itemId }) { entry ->
                    val index = current.entries.indexOf(entry)
                    VideoListRow(entry.video, progress[entry.video.id], {
                        startPlayback(context, container, PlayQueue.of(videos, index))
                    }) {
                        EntryMenu(
                            entry, index, current.entries.size,
                            onMove = { to -> scope.launch { container.playlists.move(id, index, to) } },
                            onRemove = { scope.launch { container.playlists.removeEntry(entry.itemId) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryMenu(entry: PlaylistEntry, index: Int, size: Int, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val entries = buildList {
        if (index > 0) add(MenuEntry("Move up") { onMove(index - 1) })
        if (index < size - 1) add(MenuEntry("Move down") { onMove(index + 1) })
        add(MenuEntry("Remove from playlist") { onRemove() })
    }
    OverflowMenu(entries)
}
