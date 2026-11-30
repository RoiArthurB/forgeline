package fr.arthurbrugiere.forgeline.core.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import fr.arthurbrugiere.forgeline.core.data.collections.CollectionDao
import fr.arthurbrugiere.forgeline.core.data.collections.CollectionEntity
import fr.arthurbrugiere.forgeline.core.data.collections.CollectionRepoEntity
import fr.arthurbrugiere.forgeline.core.data.inbox.BaselineDao
import fr.arthurbrugiere.forgeline.core.data.inbox.BaselineEntity
import fr.arthurbrugiere.forgeline.core.data.inbox.DoneDao
import fr.arthurbrugiere.forgeline.core.data.inbox.DoneEntity
import fr.arthurbrugiere.forgeline.core.data.inbox.HeldActionDao
import fr.arthurbrugiere.forgeline.core.data.inbox.HeldActionEntity
import fr.arthurbrugiere.forgeline.core.data.inbox.KeptReadEntity
import fr.arthurbrugiere.forgeline.core.data.inbox.KeptUnreadDao
import fr.arthurbrugiere.forgeline.core.data.inbox.KeptUnreadEntity
import fr.arthurbrugiere.forgeline.core.data.reading.ReadingMarkDao
import fr.arthurbrugiere.forgeline.core.data.reading.ReadingMarkEntity
import fr.arthurbrugiere.forgeline.core.data.trending.TrendingMeasurementDao
import fr.arthurbrugiere.forgeline.core.data.trending.TrendingMeasurementEntity

@Database(
    entities = [
        ReadingMarkEntity::class, DoneEntity::class, TrendingMeasurementEntity::class, KeptUnreadEntity::class, BaselineEntity::class,
        CollectionEntity::class, CollectionRepoEntity::class, HeldActionEntity::class, KeptReadEntity::class,
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
    ],
)
abstract class UserStateDatabase : RoomDatabase() {
    abstract fun readingMarkDao(): ReadingMarkDao

    abstract fun doneDao(): DoneDao

    abstract fun keptUnreadDao(): KeptUnreadDao

    abstract fun heldActionDao(): HeldActionDao

    abstract fun baselineDao(): BaselineDao

    abstract fun trendingMeasurementDao(): TrendingMeasurementDao

    abstract fun collectionDao(): CollectionDao
}

const val CACHE_DATABASE = "forgeline.db"
const val USER_STATE_DATABASE = "forgeline-state.db"

fun userStateDatabase(context: Context, configure: RoomDatabase.Builder<UserStateDatabase>.() -> Unit = {}): UserStateDatabase =
    Room.databaseBuilder(context, UserStateDatabase::class.java, USER_STATE_DATABASE)
        .addCallback(
            object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = carryOver(context, db)
            },
        )
        .apply(configure)
        .build()

private val MOVED = mapOf(
    "reading_marks" to "list, itemKey, position, markedAtMillis",
    "inbox_done" to "accountId, threadId, updatedAtMillis",
    "trending_measurements" to "host, state, measuredAtMillis",
)

private fun carryOver(context: Context, state: SupportSQLiteDatabase) {
    val file = context.getDatabasePath(CACHE_DATABASE)
    if (!file.exists()) return
    try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { cache ->
            MOVED.forEach { (table, columns) ->
                try {
                    cache.rawQuery("SELECT $columns FROM $table", null).use { rows ->
                        val places = columns.split(", ").joinToString(", ") { "?" }
                        while (rows.moveToNext()) {
                            val values = Array<Any?>(rows.columnCount) { i ->
                                when (rows.getType(i)) {
                                    android.database.Cursor.FIELD_TYPE_INTEGER -> rows.getLong(i)
                                    android.database.Cursor.FIELD_TYPE_NULL -> null
                                    else -> rows.getString(i)
                                }
                            }
                            state.execSQL("INSERT OR IGNORE INTO $table ($columns) VALUES ($places)", values)
                        }
                    }
                } catch (e: SQLiteException) {
                }
            }
        }
    } catch (e: SQLiteException) {
    }
}
