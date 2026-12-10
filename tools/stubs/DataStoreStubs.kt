// Shapes of the androidx.datastore API used by the app, for the host type-check only. NOT part of the app.
package androidx.datastore.core

import kotlinx.coroutines.flow.Flow

interface DataStore<T> { val data: Flow<T> }
