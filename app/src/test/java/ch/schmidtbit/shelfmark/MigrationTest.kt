package ch.schmidtbit.shelfmark

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Blocked
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.standsFaceOut
import ch.schmidtbit.shelfmark.data.repo.CoverStore
import ch.schmidtbit.shelfmark.data.repo.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * An update of the app must keep the library: the data of every earlier version has to open
 * in this one. The old database is built from the schema file Room exported for that
 * version, then opened with the current code. Room migrates it and refuses to open if the
 * result does not match.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val name = "migration-test.db"
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** Creates a database exactly as the given version of the app would have. */
    private fun createOldDatabase(version: Int, fill: (SQLiteDatabase) -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/ch.schmidtbit.shelfmark.data.db.AppDatabase/$version.json").readText()).jsonObject
            .getValue("database").jsonObject
        context.deleteDatabase(name)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            schema.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                    db.execSQL(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            fill(db)
            db.version = version
        }
    }

    @Test fun libraryOfVersionOneSurvivesTheUpdate() = runBlocking {
        createOldDatabase(1) { db ->
            db.execSQL(
                "INSERT INTO books (id, title, subtitle, authors, isbn, publisher, publishedYear, language, pageCount, format, description, " +
                    "coverUrl, coverPath, status, ownership, borrowedFrom, lendable, lentTo, lentSince, rating, spice, review, startedOn, finishedOn, " +
                    "currentPage, readCount, favorite, genres, tags, series, seriesPosition, addedAt, updatedAt) VALUES " +
                    "(7, 'Der Vorleser', '', 'Bernhard Schlink', '9783257229530', 'Diogenes', '1997', 'de', 206, 'PAPERBACK', '', " +
                    "'', '', 'READ', 'OWNED', '', 1, 'Ben', 20000, 4.5, 2, 'Stark.', 19990, 20000, 206, 1, 1, 'Roman', '', '', 0, 1000, 2000)",
            )
            db.execSQL("INSERT INTO quotes (id, bookId, text, page, note, fromOcr, createdAt) VALUES (1, 7, 'Ein Zitat.', 12, '', 0, 3000)")
            db.execSQL("INSERT INTO sessions (id, bookId, startedAt, startPage, endPage, minutes, note) VALUES (1, 7, 4000, 0, 50, 60.0, '')")
            db.execSQL("INSERT INTO shelves (id, name, position, createdAt) VALUES (3, 'Favoriten', 0, 5000)")
            db.execSQL("INSERT INTO book_shelf (bookId, shelfId) VALUES (7, 3)")
            db.execSQL("INSERT INTO friends (id, name, sharedAt, importedAt, includesStatus, includesRatings) VALUES ('friend-1', 'Ben', 6000, 7000, 1, 0)")
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val book = db.books().get(7)!!
            assertEquals("Der Vorleser", book.title)
            assertEquals(ReadingStatus.READ, book.status)
            assertEquals(4.5f, book.rating)
            assertEquals(2, book.spice)
            assertEquals("Ben", book.lentTo)
            assertTrue(book.favorite)
            assertEquals("Ein Zitat.", db.quotes().all().single().text)
            assertEquals(50, db.sessions().all().single().endPage)
            assertEquals(3L, db.shelves().allLinks().single().shelfId)

            // The tables that are new in version 2 are there and usable.
            db.purchases().insert(Purchase(bookId = 7, day = 20001, price = 14.9, currency = "CHF", store = "Orell"))
            assertEquals(14.9, db.purchases().observeForBook(7).first().single().price, 0.0)
            db.ornaments().insert(ch.schmidtbit.shelfmark.data.model.Ornament(shelfKey = "READ", kind = OrnamentKind.TROPHY, position = 1))
            assertEquals(OrnamentKind.TROPHY, db.ornaments().all().single().kind)

            // Version 3: a friend from before is simply not connected through the server.
            val friend = db.social().getFriend("friend-1")!!
            assertEquals("Ben", friend.name)
            assertEquals(false, friend.online)
            assertEquals(0L, friend.serverAt)
            db.social().markOnline("friend-1", 99)
            assertEquals(listOf("friend-1"), db.social().onlineFriends().map { it.id })

            // Version 4: the book that was lent by hand still is, and no loan between friends has touched it.
            assertEquals("", book.loanId)
            assertEquals(20000L, book.lentSince)
            assertTrue(db.social().loans().isEmpty())

            // Version 5: it shows its spine, as every book did before.
            assertFalse(book.faceOut)

            // Version 6: its list has no say of its own yet, nobody is blocked, and since when Ben is a friend nobody has said.
            assertNull(db.shelves().allLinks().single().faceOut)
            assertTrue(db.social().blocked().isEmpty())
            assertEquals(0L, friend.since)

            // Version 7: nothing was counted so far.
            assertTrue(db.changes().all().isEmpty())
        } finally {
            db.close()
        }
    }

    /** The app opens its database with the triggers that count. They are there after an update as well, and every table of the library has them. */
    @Test fun afterTheUpdateEveryChangeToTheLibraryIsCounted() = runBlocking {
        context.deleteDatabase("shelfmark.db")
        repeat(2) { turn ->
            val db = AppDatabase.create(context)
            try {
                suspend fun counts(table: String, write: suspend () -> Unit) {
                    val before = db.changes().library()!!
                    write()
                    assertTrue(table, db.changes().library()!! > before)
                }
                val id = 10L + turn
                counts("books") { db.books().insert(ch.schmidtbit.shelfmark.data.model.Book(id = id, title = "Emma")) }
                counts("books, a change") { db.books().update(db.books().get(id)!!.copy(rating = 4f)) }
                counts("shelves") { db.shelves().insert(ch.schmidtbit.shelfmark.data.model.Shelf(id = id, name = "Ferien")) }
                counts("book_shelf") { db.shelves().link(ch.schmidtbit.shelfmark.data.model.BookShelf(id, id)) }
                counts("quotes") { db.quotes().insert(ch.schmidtbit.shelfmark.data.model.Quote(bookId = id, text = "Ein Zitat.")) }
                counts("sessions") { db.sessions().insert(ch.schmidtbit.shelfmark.data.model.ReadingSession(bookId = id)) }
                counts("notes") { db.notes().insert(ch.schmidtbit.shelfmark.data.model.Note(bookId = id, text = "Eine Notiz.")) }
                counts("goals") { db.goals().insert(ch.schmidtbit.shelfmark.data.model.Goal(target = 12, startDay = 0, endDay = 0)) }
                counts("purchases") { db.purchases().insert(Purchase(bookId = id, day = 1)) }
                counts("ornaments") { db.ornaments().insert(ch.schmidtbit.shelfmark.data.model.Ornament(shelfKey = "READ", kind = OrnamentKind.TROPHY)) }
                // What goes with the book is counted with it: the list it was on, its quote, session, note and purchase.
                val before = db.changes().library()!!
                db.books().delete(id)
                assertEquals(6L, db.changes().library()!! - before)
                assertEquals(setOf("library", "loans"), db.changes().all().map { it.what }.toSet())
            } finally {
                db.close()
            }
        }
        context.deleteDatabase("shelfmark.db")
        Unit
    }

    @Test fun borrowRequestsOfVersionThreeMakeWayForLoans() = runBlocking {
        createOldDatabase(3) { db ->
            db.execSQL(
                "INSERT INTO books (id, title, subtitle, authors, isbn, publisher, publishedYear, language, pageCount, format, description, " +
                    "coverUrl, coverPath, status, ownership, borrowedFrom, lendable, lentTo, lentSince, rating, spice, review, startedOn, finishedOn, " +
                    "currentPage, readCount, favorite, genres, tags, series, seriesPosition, addedAt, updatedAt) VALUES " +
                    "(7, 'Dune', '', 'Frank Herbert', '', '', '', '', 896, 'HARDCOVER', '', " +
                    "'', '', 'NONE', 'OWNED', '', 1, 'Ben', 20000, 0, 0, '', NULL, NULL, 0, 0, 0, '', '', '', 0, 1000, 2000)",
            )
            db.execSQL("INSERT INTO quotes (id, bookId, text, page, note, fromOcr, createdAt) VALUES (1, 7, 'Fear is the mind-killer.', 12, '', 0, 3000)")
            db.execSQL("INSERT INTO friends (id, name, sharedAt, importedAt, includesStatus, includesRatings, online, serverAt) VALUES ('friend-1', 'Ben', 6000, 7000, 1, 0, 1, 42)")
            db.execSQL(
                "INSERT INTO friend_books (localId, friendId, remoteId, title, authors, isbn, coverUrl, pageCount, format, description, status, ownership, available, rating, spice, review, startedOn, finishedOn, shelves) " +
                    "VALUES (1, 'friend-1', 3, 'Emma', 'Jane Austen', '', '', 0, 'UNKNOWN', '', NULL, 'OWNED', 1, 0, 0, '', NULL, NULL, '')",
            )
            // What the borrow requests left behind: an answered request, one of my own, and a message that never left.
            db.execSQL(
                "INSERT INTO lend_requests (id, incoming, bookRemoteId, bookTitle, bookAuthors, isbn, peerId, peerName, note, status, createdAt, answeredAt) VALUES " +
                    "('req-1', 1, 7, 'Dune', 'Frank Herbert', '', 'friend-1', 'Ben', 'Für die Ferien?', 'ACCEPTED', 8000, 9000), " +
                    "('req-2', 0, 3, 'Emma', 'Jane Austen', '', 'friend-1', 'Ben', '', 'PENDING', 9500, NULL)",
            )
            db.execSQL("INSERT INTO outbox (id, toId, payload, createdAt) VALUES (1, 'friend-1', '{\"app\":\"shelfmark\",\"v\":1,\"type\":\"lend_request\"}', 9600)")
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            // The library is what it was. The book a request had marked as lent is lent by hand now.
            val dune = db.books().get(7)!!
            assertEquals("Ben", dune.lentTo)
            assertEquals(20000L, dune.lentSince)
            assertEquals("", dune.loanId)
            assertEquals("Fear is the mind-killer.", db.quotes().all().single().text)
            val friend = db.social().getFriend("friend-1")!!
            assertTrue(friend.online)
            assertEquals(42L, friend.serverAt)
            assertEquals("Emma", db.social().findFriendBook("friend-1", 3)!!.title)

            // The two tables of the borrow requests are gone, and the one for loans is there.
            val tables = db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toSet()
            }
            assertTrue("lend_requests" !in tables && "outbox" !in tables)
            assertTrue("loans" in tables)
            assertTrue(db.social().loans().isEmpty())

            // A loan can be remembered, with and without a day, and a book can say which loan it is out on.
            val loan = Loan(id = "3f2a9c1e-7b4d-4e8a-9c0d-112233445566", lender = true, peerId = "friend-1", peerName = "Ben", bookId = 7, title = "Dune", state = LoanState.ON_LOAN, dueOn = 20030, askedAt = 1, receivedAt = 2, updatedAt = 3)
            db.social().upsertLoans(listOf(loan, loan.copy(id = "second", state = LoanState.ASKED, dueOn = null, askedAt = 5)))
            assertEquals(listOf("second", loan.id), db.social().observeLoans().first().map { it.id })
            assertEquals(loan, db.social().getLoan(loan.id))
            db.social().markDueSaid(loan.id)
            assertEquals(20030L, db.social().getLoan(loan.id)!!.dueSaid)
            db.books().update(dune.copy(loanId = loan.id))
            assertEquals(loan.id, db.books().get(7)!!.loanId)
            db.social().deleteLoan("second")
            db.social().clearLoans()
            assertTrue(db.social().loans().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun aLibraryOfVersionFourKeepsEverythingAndItsBooksShowTheirSpines() = runBlocking {
        createOldDatabase(4) { db ->
            db.execSQL(
                "INSERT INTO books (id, title, subtitle, authors, isbn, publisher, publishedYear, language, pageCount, format, description, " +
                    "coverUrl, coverPath, status, ownership, borrowedFrom, lendable, lentTo, lentSince, loanId, rating, spice, review, startedOn, finishedOn, " +
                    "currentPage, readCount, favorite, genres, tags, series, seriesPosition, addedAt, updatedAt) VALUES " +
                    "(7, 'Dune', '', 'Frank Herbert', '', '', '', '', 896, 'HARDCOVER', '', " +
                    "'', '', 'READING', 'OWNED', '', 1, 'Ben', 20000, '3f2a9c1e-7b4d-4e8a-9c0d-112233445566', 4.5, 0, 'Sand.', 19990, NULL, 300, 0, 1, '', '', 'Dune', 1, 1000, 2000)",
            )
            db.execSQL("INSERT INTO shelves (id, name, position, createdAt) VALUES (3, 'Favoriten', 0, 5000)")
            db.execSQL("INSERT INTO book_shelf (bookId, shelfId) VALUES (7, 3)")
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val dune = db.books().get(7)!!
            assertEquals("Dune", dune.title)
            assertEquals(ReadingStatus.READING, dune.status)
            assertEquals("Ben", dune.lentTo)
            assertEquals("3f2a9c1e-7b4d-4e8a-9c0d-112233445566", dune.loanId)
            assertEquals(4.5f, dune.rating)
            assertEquals(300, dune.currentPage)
            assertEquals(3L, db.shelves().allLinks().single().shelfId)
            assertFalse(dune.faceOut)
            // And it can be turned to show its cover.
            db.books().update(dune.copy(faceOut = true))
            assertTrue(db.books().get(7)!!.faceOut)
        } finally {
            db.close()
        }
    }

    @Test fun aLibraryOfVersionFiveLooksTheSameUntilABookIsTurned() = runBlocking {
        createOldDatabase(5) { db ->
            // Emma was turned to show her cover, Dune was not, and both are on the list as well.
            db.execSQL("INSERT INTO shelves (id, name, position, createdAt) VALUES (3, 'Favoriten', 0, 5000)")
            for ((id, title, faceOut) in listOf(Triple(7, "Emma", 1), Triple(8, "Dune", 0))) {
                db.execSQL(
                    "INSERT INTO books (id, title, subtitle, authors, isbn, publisher, publishedYear, language, pageCount, format, description, " +
                        "coverUrl, coverPath, status, ownership, borrowedFrom, lendable, lentTo, lentSince, loanId, rating, spice, review, startedOn, finishedOn, " +
                        "currentPage, readCount, favorite, faceOut, genres, tags, series, seriesPosition, addedAt, updatedAt) VALUES " +
                        "($id, '$title', '', '', '', '', '', '', 300, 'PAPERBACK', '', " +
                        "'', '', 'NONE', 'OWNED', '', 1, '', NULL, '', 0, 0, '', NULL, NULL, 0, 0, 0, $faceOut, '', '', '', 0, 1000, 2000)",
                )
                db.execSQL("INSERT INTO book_shelf (bookId, shelfId) VALUES ($id, 3)")
            }
            db.execSQL("INSERT INTO friends (id, name, sharedAt, importedAt, includesStatus, includesRatings, online, serverAt) VALUES ('friend-1', 'Ben', 6000, 7000, 1, 0, 1, 42)")
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            // The places on the list are there and say nothing, so each book stands there as it stood before.
            val links = db.shelves().allLinks().associateBy { it.bookId }
            assertEquals(setOf(7L, 8L), links.keys)
            assertTrue(links.values.all { it.faceOut == null })
            assertTrue(db.books().get(7)!!.standsFaceOut(links.getValue(7), faceOutReading = false))
            assertFalse(db.books().get(8)!!.standsFaceOut(links.getValue(8), faceOutReading = false))

            // Turned back on the shelf of its status, Emma still shows her cover on the list, and so on.
            val library = LibraryRepository(db, CoverStore(context))
            library.turn(7, shelfId = null, out = false, faceOutReading = false)
            library.turn(8, shelfId = 3, out = true, faceOutReading = false)
            assertEquals(mapOf(7L to false, 8L to false), db.books().all().associate { it.id to it.faceOut })
            assertEquals(mapOf<Long, Boolean?>(7L to true, 8L to true), db.shelves().allLinks().associate { it.bookId to it.faceOut })

            // Ben is a friend as before. Since when is remembered as soon as the server says it.
            val ben = db.social().getFriend("friend-1")!!
            assertEquals("Ben", ben.name)
            assertTrue(ben.online)
            assertEquals(42L, ben.serverAt)
            assertEquals(0L, ben.since)
            db.social().setSince("friend-1", 1_790_000_000_000)
            assertEquals(ben.copy(since = 1_790_000_000_000), db.social().getFriend("friend-1"))

            // Nobody is blocked, and somebody can be.
            assertTrue(db.social().blocked().isEmpty())
            db.social().upsertBlocked(listOf(Blocked("ben", "Ben", 9000), Blocked("anna", "anna", 8000)))
            assertEquals(listOf("anna", "Ben"), db.social().observeBlocked().first().map { it.name })
            db.social().deleteBlocked("anna")
            assertEquals(listOf(Blocked("ben", "Ben", 9000)), db.social().blocked())
        } finally {
            db.close()
        }
    }
}
