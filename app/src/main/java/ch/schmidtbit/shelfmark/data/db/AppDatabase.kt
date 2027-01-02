package ch.schmidtbit.shelfmark.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import ch.schmidtbit.shelfmark.data.model.Blocked
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Friend
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.Note
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import java.io.File
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.Shelf

@Database(
    entities = [
        Book::class, Shelf::class, BookShelf::class, Quote::class, ReadingSession::class, Note::class, Goal::class,
        Purchase::class, Ornament::class,
        Friend::class, FriendBook::class, Loan::class, Blocked::class,
        Change::class,
    ],
    // Every change to the tables gets a new version and a migration, so an update of the
    // app keeps the library. The schema of each version is kept in app/schemas.
    version = 7,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4, spec = AppDatabase.LoansReplaceRequests::class),
        // Version 5: a book can stand face out in the spine view.
        AutoMigration(from = 4, to = 5),
        // Version 6: it can on each of its shelves by itself, the people somebody blocked are remembered, and
        // since when a friend is one.
        AutoMigration(from = 5, to = 6),
        // Version 7: the database counts how often the library changes (see Changes.kt).
        AutoMigration(from = 6, to = 7),
    ],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun shelves(): ShelfDao
    abstract fun quotes(): QuoteDao
    abstract fun sessions(): SessionDao
    abstract fun notes(): NoteDao
    abstract fun goals(): GoalDao
    abstract fun purchases(): PurchaseDao
    abstract fun ornaments(): OrnamentDao
    abstract fun social(): SocialDao
    abstract fun changes(): ChangeDao

    /**
     * Version 4: loans between friends live on the server and are only remembered here.
     * Borrow requests and the messages that carried them are gone, and Room wants to be told
     * that the two tables are dropped on purpose.
     */
    @DeleteTable.Entries(DeleteTable(tableName = "lend_requests"), DeleteTable(tableName = "outbox"))
    class LoansReplaceRequests : AutoMigrationSpec

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "shelfmark.db")
                .addCallback(Counting)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) { runCatching { anew(context).createNewFile() } }
                })
                .openHelperFactory { configuration -> FrameworkSQLiteOpenHelperFactory().create(keepingWhatIsDamaged(configuration)) }
                .build()

        /**
         * Lies there from the moment a database is made until the sync has drawn its conclusions: at the very first start, and after Android has taken a
         * damaged one away. Either way what is in the database has never met an account, whatever the settings remember (see ServerSync).
         */
        fun anew(context: Context) = File(context.applicationContext.filesDir, "database_anew")

        /** Lies there from the moment a damaged database was taken away until the reader was told. */
        fun damaged(context: Context) = File(context.applicationContext.filesDir, "database_damaged")

        /**
         * A file that is damaged is deleted by Android, and an empty one takes its place. A copy stays beside it: whoever has no account and no
         * backup can at least have somebody look at it.
         */
        private fun keepingWhatIsDamaged(of: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper.Configuration {
            val room = of.callback
            val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
                override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
                override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
                override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
                override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
                override fun onCorruption(db: SupportSQLiteDatabase) {
                    runCatching { damaged(of.context).createNewFile() }
                    runCatching { db.path?.let { path -> File(path).copyTo(File("$path.damaged"), overwrite = true) } }
                    room.onCorruption(db)
                }
            }
            return SupportSQLiteOpenHelper.Configuration.builder(of.context).name(of.name).callback(callback).noBackupDirectory(of.useNoBackupDirectory).allowDataLossOnRecovery(of.allowDataLossOnRecovery).build()
        }

        fun inMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, AppDatabase::class.java)
                .allowMainThreadQueries()
                .addCallback(Counting)
                .build()
    }
}
