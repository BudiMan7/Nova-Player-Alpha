package app.nova.player.data.repo

import app.nova.player.settings.AppSettings
import app.nova.player.settings.SettingsCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where the encoded settings live (DataStore on the device). */
interface SettingsStore {
    val data: Flow<Map<String, String>>
    suspend fun write(values: Map<String, String>)
}

/**
 * Holds the settings in memory (one process, one writer) and persists every change. Reading the
 * state never waits for the disk; [load] runs once at start-up.
 */
class SettingsRepository(private val store: SettingsStore) {
    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    private val mutex = Mutex()

    /** Reads the stored settings; a damaged or missing file simply leaves the defaults. */
    suspend fun load() {
        val stored = try { store.data.first() } catch (e: Exception) { emptyMap() }
        _settings.value = SettingsCodec.decode(stored)
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        mutex.withLock {
            val next = transform(_settings.value)
            if (next == _settings.value) return
            _settings.value = next // visible at once; a failing disk does not undo the change for this run
            try { store.write(SettingsCodec.encode(next)) } catch (e: Exception) { /* kept in memory only */ }
        }
    }

    suspend fun reset() = update { AppSettings() }
}
