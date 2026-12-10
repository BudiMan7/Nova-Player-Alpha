@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui.common

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nova.player.R
import app.nova.player.app.AppContainer
import app.nova.player.data.repo.PlaylistSummary
import app.nova.player.domain.Formatters
import app.nova.player.domain.PlayQueue
import app.nova.player.domain.VideoItem
import app.nova.player.player.PlayerActivity
import kotlinx.coroutines.launch

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer was not provided") }

/** Opens the queue in the player screen. */
fun startPlayback(context: Context, container: AppContainer, queue: PlayQueue) {
    container.player.open(queue)
    context.startActivity(Intent(context, PlayerActivity::class.java))
}

@Composable
fun NovaIcon(res: Int, description: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Icon(painter = painterResource(res), contentDescription = description, modifier = modifier, tint = tint)
}

/** A picture from the video, or a quiet placeholder while it loads (or when it cannot be made). */
@Composable
fun Thumbnail(uri: String?, modifier: Modifier = Modifier, widthPx: Int = 360) {
    val container = LocalContainer.current
    val show by container.settings.settings.collectAsStateWithLifecycle()
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(if (uri != null) container.thumbnails.cached(uri, widthPx) else null) }
    LaunchedEffect(uri, show.showThumbnails) {
        if (uri != null && show.showThumbnails && bitmap == null) bitmap = container.thumbnails.load(uri, widthPx, widthPx * 9 / 16)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null && show.showThumbnails) {
            Image(bitmap = image.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            NovaIcon(R.drawable.ic_movie, null, Modifier.size(28.dp), MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Color.White, fontSize = 11.sp, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xB3000000)).padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** Thumbnail with duration, resolution and watched progress on top of it. */
@Composable
fun VideoThumbnail(video: VideoItem, progress: Float?, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(10.dp))) {
        Thumbnail(video.uri, Modifier.fillMaxSize())
        video.resolutionLabel?.let { Badge(it, Modifier.align(Alignment.TopStart).padding(6.dp)) }
        if (video.durationMs > 0) Badge(Formatters.duration(video.durationMs), Modifier.align(Alignment.BottomEnd).padding(6.dp))
        if (progress != null && progress > 0f) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color(0x66000000),
            )
        }
    }
}

@Composable
fun VideoGridCard(video: VideoItem, progress: Float?, onClick: () -> Unit, menu: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        VideoThumbnail(video, progress, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.folderName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            menu()
        }
    }
}

@Composable
fun VideoListRow(video: VideoItem, progress: Float?, onClick: () -> Unit, menu: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        VideoThumbnail(video, progress, Modifier.width(128.dp).aspectRatio(16f / 9f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(Formatters.videoSubtitle(video), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(video.folderName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        menu()
    }
}

data class MenuEntry(val label: String, val onClick: () -> Unit)

/** The "..." button of a list item. */
@Composable
fun OverflowMenu(entries: List<MenuEntry>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { NovaIcon(R.drawable.ic_more_vert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (entry in entries) {
                DropdownMenuItem(text = { Text(entry.label) }, onClick = { open = false; entry.onClick() })
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
fun EmptyState(icon: Int, title: String, text: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        NovaIcon(icon, null, Modifier.size(48.dp), MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        actions()
    }
}

@Composable
fun TextInputDialog(title: String, initial: String, confirmLabel: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it.take(60) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun VideoDetailsDialog(video: VideoItem, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                DetailLine("File", video.fileName)
                DetailLine("Folder", video.folderPath ?: video.folderName)
                DetailLine("Size", Formatters.bytes(video.sizeBytes).takeIf { video.sizeBytes > 0 })
                DetailLine("Duration", Formatters.duration(video.durationMs).takeIf { video.durationMs > 0 })
                DetailLine("Resolution", if (video.width > 0 && video.height > 0) "${video.width} x ${video.height}" else null)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun DetailLine(label: String, value: String?) {
    if (value == null) return
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Lets the user pick a playlist (or make a new one) for the given videos. */
@Composable
fun AddToPlaylistDialog(videos: List<VideoItem>, onDone: (String?) -> Unit) {
    val container = LocalContainer.current
    val lists by remember(container) { container.playlists.playlists() }.collectAsStateWithLifecycle(emptyList<PlaylistSummary>())
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        TextInputDialog("New playlist", "", "Create", onConfirm = { name ->
            scope.launch {
                container.playlists.create(name, videos)
                onDone("Added to a new playlist")
            }
        }, onDismiss = { creating = false })
        return
    }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Add to playlist") },
        text = {
            LazyColumn {
                item {
                    Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        NovaIcon(R.drawable.ic_add, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("New playlist", color = MaterialTheme.colorScheme.primary)
                    }
                }
                items(lists) { list ->
                    Row(Modifier.fillMaxWidth().clickable {
                        scope.launch {
                            val added = container.playlists.add(list.id, videos)
                            onDone(if (added == 0) "Already in \"${list.name}\"" else "Added to \"${list.name}\"")
                        }
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        NovaIcon(R.drawable.ic_playlist_play, null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(list.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${list.itemCount} videos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}
