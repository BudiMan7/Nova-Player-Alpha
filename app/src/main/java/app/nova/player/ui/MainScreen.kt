@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.nova.player.R
import app.nova.player.platform.Permissions
import app.nova.player.platform.SafFolderNames
import app.nova.player.player.PlayerActivity
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.NovaIcon
import app.nova.player.ui.folders.FolderDetailScreen
import app.nova.player.ui.folders.FoldersScreen
import app.nova.player.ui.home.HomeScreen
import app.nova.player.ui.playlists.PlaylistDetailScreen
import app.nova.player.ui.playlists.PlaylistsScreen
import app.nova.player.ui.settings.DiagnosticsScreen
import app.nova.player.ui.settings.LicensesScreen
import app.nova.player.ui.settings.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object Route {
    const val HOME = "home"
    const val FOLDERS = "folders"
    const val FOLDER = "folder"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST = "playlist/{id}"
    const val SETTINGS = "settings"
    const val DIAGNOSTICS = "diagnostics"
    const val LICENSES = "licenses"
    fun playlist(id: Long) = "playlist/$id"
}

private data class Tab(val route: String, val label: String, val icon: Int)

private val TABS = listOf(
    Tab(Route.HOME, "Home", R.drawable.ic_home),
    Tab(Route.FOLDERS, "Folders", R.drawable.ic_folder),
    Tab(Route.PLAYLISTS, "Playlists", R.drawable.ic_playlist_play),
    Tab(Route.SETTINGS, "Settings", R.drawable.ic_settings),
)

@Composable
fun MainScreen() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val scope = container.scope

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        container.refreshAccess()
        container.library.refresh()
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val name = withContext(Dispatchers.IO) { SafFolderNames.displayName(context.contentResolver, uri) }
                    container.safFolders.add(uri.toString(), name)
                    container.library.refresh()
                } catch (e: Exception) {
                    // The picker returned a folder we cannot keep access to; nothing was saved.
                }
            }
        }
    }
    val requestAccess = { permissionLauncher.launch(Permissions.toRequest()) }
    val addFolder = { folderLauncher.launch(null) }

    val showBars = route in TABS.map { it.route }
    Scaffold(
        bottomBar = {
            Column {
                NowPlayingBar(Modifier.then(if (showBars) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBars)))
                if (showBars) {
                    NavigationBar {
                        for (tab in TABS) {
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = {
                                    nav.navigate(tab.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { NovaIcon(tab.icon, null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Route.HOME, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Route.HOME) { HomeScreen(onRequestAccess = requestAccess, onAddFolder = addFolder) }
            composable(Route.FOLDERS) {
                FoldersScreen(onOpenFolder = { key ->
                    container.selectedFolderKey.value = key
                    nav.navigate(Route.FOLDER)
                }, onAddFolder = addFolder)
            }
            composable(Route.FOLDER) { FolderDetailScreen(onBack = { nav.popBackStack() }) }
            composable(Route.PLAYLISTS) { PlaylistsScreen(onOpen = { nav.navigate(Route.playlist(it)) }) }
            composable(Route.PLAYLIST, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                PlaylistDetailScreen(entry.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
            }
            composable(Route.SETTINGS) {
                SettingsScreen(onOpenDiagnostics = { nav.navigate(Route.DIAGNOSTICS) }, onOpenLicenses = { nav.navigate(Route.LICENSES) })
            }
            composable(Route.DIAGNOSTICS) { DiagnosticsScreen(onBack = { nav.popBackStack() }) }
            composable(Route.LICENSES) { LicensesScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

/** A thin bar to get back to the player while a video is open in the background. */
@Composable
private fun NowPlayingBar(modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val ui by container.player.ui.collectAsStateWithLifecycle()
    val item = ui.item ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable { context.startActivity(Intent(context, PlayerActivity::class.java)) }.padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (ui.isPlaying) "Playing" else "Paused",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { container.player.togglePause() }) {
                NovaIcon(if (ui.paused) R.drawable.ic_play_arrow else R.drawable.ic_pause, if (ui.paused) "Play" else "Pause")
            }
            IconButton(onClick = { container.player.stop() }) { NovaIcon(R.drawable.ic_close, "Close player") }
        }
    }
}
