package app.nova.player.app

import android.content.Context
import app.nova.player.data.PreferencesSettingsStore
import app.nova.player.data.db.NovaDatabase
import app.nova.player.data.library.LibraryRepository
import app.nova.player.data.repo.HistoryRepository
import app.nova.player.data.repo.PlaylistRepository
import app.nova.player.data.repo.SafFolderRepository
import app.nova.player.data.repo.SettingsRepository
import app.nova.player.domain.MediaAccess
import app.nova.player.platform.AndroidAudioFocus
import app.nova.player.platform.AndroidEngineFactory
import app.nova.player.platform.AndroidSafScanner
import app.nova.player.platform.MediaStoreScanner
import app.nova.player.platform.Permissions
import app.nova.player.platform.ServiceHost
import app.nova.player.platform.ThumbnailLoader
import app.nova.player.playback.PlayerController
import app.nova.player.settings.MpvPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking

/** Builds the app's long-lived objects once and hands them to the screens (no DI library). */
class AppContainer(context: Context) {
    private val app: Context = context.applicationContext

    /** Main thread; lives as long as the process. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val database = NovaDatabase.create(app)
    val history = HistoryRepository(database.history())
    val playlists = PlaylistRepository(database.playlists())
    val safFolders = SafFolderRepository(database.safFolders())
    val settings = SettingsRepository(PreferencesSettingsStore(app))
    val thumbnails = ThumbnailLoader(app)

    private val _access = MutableStateFlow(Permissions.mediaAccess(app))
    val access: StateFlow<MediaAccess> = _access.asStateFlow()

    val library = LibraryRepository(scope, MediaStoreScanner(app), AndroidSafScanner(app), safFolders) { _access.value }

    val player: PlayerController

    /** The folder whose videos the folder screen shows (set before navigating to it). */
    val selectedFolderKey = MutableStateFlow<String?>(null)

    init {
        // A few bytes from disk, once, so that the first video already starts with the saved settings.
        runBlocking(Dispatchers.IO) { settings.load() }
        player = PlayerController(
            scope = scope,
            engineFactory = AndroidEngineFactory(app),
            settings = settings.settings,
            paths = MpvPaths(configDir = app.filesDir.path, cacheDir = app.cacheDir.path),
            resume = history,
            audioFocus = AndroidAudioFocus(app),
            host = ServiceHost(app),
        )
    }

    /** Call when the app comes to the front or a permission dialog closed. Rescans if access changed. */
    fun refreshAccess() {
        val now = Permissions.mediaAccess(app)
        if (now != _access.value) {
            _access.value = now
            library.refresh()
        }
    }
}
