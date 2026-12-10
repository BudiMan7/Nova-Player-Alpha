package app.nova.player.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.nova.player.data.repo.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Every setting is one string preference named like its codec key. */
class PreferencesSettingsStore(context: Context) : SettingsStore {
    private val dataStore = context.applicationContext.settingsDataStore

    override val data: Flow<Map<String, String>> = dataStore.data.map { prefs ->
        prefs.asMap().entries.associate { (key, value) -> key.name to value.toString() }
    }

    override suspend fun write(values: Map<String, String>) {
        dataStore.edit { prefs -> values.forEach { (key, value) -> prefs[stringPreferencesKey(key)] = value } }
    }
}
