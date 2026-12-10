package androidx.datastore.preferences.core

import androidx.datastore.core.DataStore

abstract class Preferences {
    class Key<T>(val name: String)
    abstract fun asMap(): Map<Key<*>, Any>
}
class MutablePreferences : Preferences() {
    override fun asMap(): Map<Key<*>, Any> = emptyMap()
    operator fun <T> set(key: Key<T>, value: T) {}
}
fun stringPreferencesKey(name: String) = Preferences.Key<String>(name)
suspend fun DataStore<Preferences>.edit(transform: suspend (MutablePreferences) -> Unit): Preferences = throw UnsupportedOperationException("stub")
