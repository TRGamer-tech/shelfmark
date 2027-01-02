package ch.schmidtbit.shelfmark.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * How many times something on this device was written so far. The database counts by itself: a trigger on every table that
 * belongs to [what] adds one for each row that is added, changed or deleted, in the same transaction, whoever writes. So one
 * small row tells whether anything has happened to a library since somebody last looked, without reading the library.
 */
@Entity(tableName = "changes")
data class Change(@PrimaryKey val what: String, val times: Long) {
    companion object {
        /** Everything that goes to the account: the tables a [ch.schmidtbit.shelfmark.data.share.BackupPayload] is made of. */
        const val LIBRARY = "library"

        /** The loans between friends, as the server last told them. */
        const val LOANS = "loans"

        internal val TABLES: Map<String, List<String>> = mapOf(
            LIBRARY to listOf("books", "shelves", "book_shelf", "quotes", "sessions", "notes", "goals", "purchases", "ornaments"),
            LOANS to listOf("loans"),
        )
    }
}

@Dao
interface ChangeDao {
    /** Empty where nothing is counted. */
    @Query("SELECT * FROM changes")
    suspend fun all(): List<Change>

    /** How often the library has changed, or null where nobody counts it. */
    @Query("SELECT times FROM changes WHERE what = 'library'")
    suspend fun library(): Long?
}

/**
 * Hangs the triggers on the tables. That is looked after with every opening: a migration that builds a table anew drops what
 * hung on the old one. The rows they count in come last, so that there is never a count without a trigger behind it.
 */
internal object Counting : RoomDatabase.Callback() {
    private val EVENTS = listOf("INSERT", "UPDATE", "DELETE")

    override fun onOpen(db: SupportSQLiteDatabase) {
        val there = db.query("SELECT (SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name GLOB 'count_*'), (SELECT COUNT(*) FROM changes)").use { it.moveToFirst(); it.getInt(0) to it.getInt(1) }
        if (there == Change.TABLES.values.sumOf { it.size } * EVENTS.size to Change.TABLES.size) return
        db.beginTransaction()
        try {
            for ((what, tables) in Change.TABLES) {
                for (table in tables) for (event in EVENTS) {
                    db.execSQL("CREATE TRIGGER IF NOT EXISTS count_${table}_${event.lowercase()} AFTER $event ON $table BEGIN UPDATE changes SET times = times + 1 WHERE what = '$what'; END")
                }
                db.execSQL("INSERT OR IGNORE INTO changes (what, times) VALUES ('$what', 0)")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
