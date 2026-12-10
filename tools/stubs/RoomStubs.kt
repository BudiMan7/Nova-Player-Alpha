// Annotation and class stubs so the host harness (kotlinc + JUnit, no Gradle, no Maven access) can
// compile the data layer. They mirror the names and shapes of androidx.room 2.8; the real library
// is only used by the Gradle build. NOT part of the app.
package androidx.room

import android.content.Context
import kotlin.reflect.KClass

annotation class Entity(
    val tableName: String = "",
    val foreignKeys: Array<ForeignKey> = [],
    val indices: Array<Index> = [],
)
annotation class PrimaryKey(val autoGenerate: Boolean = false)
annotation class ForeignKey(
    val entity: KClass<*>, val parentColumns: Array<String>, val childColumns: Array<String>, val onDelete: Int = 1,
) { companion object { const val CASCADE = 5 } }
annotation class Index(vararg val value: String, val unique: Boolean = false)
annotation class Dao
annotation class Query(val value: String)
annotation class Insert
annotation class Upsert
annotation class Transaction
annotation class Database(val entities: Array<KClass<*>>, val version: Int, val exportSchema: Boolean = true)

abstract class RoomDatabase

object Room {
    class Builder<T : RoomDatabase> { fun build(): T = throw UnsupportedOperationException("stub") }
    fun <T : RoomDatabase> databaseBuilder(context: Context, klass: Class<T>, name: String): Builder<T> = Builder()
}
