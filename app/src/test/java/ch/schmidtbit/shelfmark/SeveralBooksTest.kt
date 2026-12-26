package ch.schmidtbit.shelfmark

import android.content.Context
import androidx.compose.ui.state.ToggleableState
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.importer.ImportPlan
import ch.schmidtbit.shelfmark.data.importer.PlannedBook
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.model.withStatus
import ch.schmidtbit.shelfmark.data.repo.CoverStore
import ch.schmidtbit.shelfmark.data.repo.LibraryRepository
import ch.schmidtbit.shelfmark.ui.library.LibraryState
import ch.schmidtbit.shelfmark.ui.library.chosenBooks
import ch.schmidtbit.shelfmark.ui.library.nextTick
import ch.schmidtbit.shelfmark.ui.library.onList
import ch.schmidtbit.shelfmark.ui.library.shared
import ch.schmidtbit.shelfmark.util.Dates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What is done to several books at once, what of it is taken back, and a book that is turned on one of its shelves. */
@RunWith(RobolectricTestRunner::class)
class SeveralBooksTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = AppDatabase.inMemory(context)
    private val covers = CoverStore(context)
    private val library = LibraryRepository(db, covers)

    @After fun tearDown() = db.close()

    /** The books as they are now, by their titles, without the moment they were last changed. */
    private suspend fun now(): Map<String, Book> = library.allBooks().associate { it.title to it.copy(updatedAt = 0) }
    private suspend fun changedAt(id: Long): Long = library.getBook(id)!!.updatedAt
    private suspend fun links(): Set<BookShelf> = library.links.first().toSet()

    private fun loan(state: LoanState, lender: Boolean, bookId: Long, id: String) =
        Loan(id = id, lender = lender, peerId = "ben", peerName = "Ben", bookId = bookId, title = "?", state = state, askedAt = 1, updatedAt = 1)

    // ---- to another list ----

    @Test fun eachBookIsMovedAsItsPageWouldMoveIt() = runBlocking {
        val today = Dates.today()
        val emma = library.addBook(Book(title = "Emma", pageCount = 474))
        val dune = library.addBook(Book(title = "Dune", pageCount = 896, status = ReadingStatus.READING, startedOn = today - 9, currentPage = 300))
        val momo = library.addBook(Book(title = "Momo", pageCount = 304, status = ReadingStatus.READ, readCount = 2, finishedOn = today - 100, currentPage = 304))
        val faust = library.addBook(Book(title = "Faust"))
        val before = now()
        val untouched = changedAt(momo)
        Thread.sleep(5)

        val deed = library.moveBooks(setOf(emma, dune, momo), ReadingStatus.READ)
        assertEquals(3, deed.count)
        assertEquals(0, deed.leftAlone)
        // The dates, the page and how often it was read are those the book page would write.
        val moved = now()
        for (title in listOf("Emma", "Dune", "Momo")) assertEquals(title, before.getValue(title).withStatus(ReadingStatus.READ, today), moved.getValue(title))
        assertEquals(today, moved.getValue("Emma").finishedOn)
        assertEquals(896, moved.getValue("Dune").currentPage)
        assertEquals(1, moved.getValue("Dune").readCount)
        // One that stood there already was not written, and one that was not chosen has not moved.
        assertEquals(untouched, changedAt(momo))
        assertTrue(changedAt(emma) > untouched)
        assertEquals(before.getValue("Faust"), moved.getValue("Faust"))

        // And back, with everything the move had written.
        deed.undo!!()
        assertEquals(before, now())
        assertEquals(ReadingStatus.NONE, library.getBook(faust)!!.status)
    }

    @Test fun takenBackIsOnlyWhatWasDone() = runBlocking {
        val emma = library.addBook(Book(title = "Emma"))
        val dune = library.addBook(Book(title = "Dune"))
        val momo = library.addBook(Book(title = "Momo"))
        val deed = library.moveBooks(setOf(emma, dune, momo), ReadingStatus.WISHLIST)
        // Meanwhile Emma got stars, Dune went on to another list, and Momo is gone.
        library.modify(emma) { it.copy(rating = 5f) }
        library.setStatus(dune, ReadingStatus.READING)
        library.deleteBook(momo)
        deed.undo!!()
        assertEquals(ReadingStatus.NONE, library.getBook(emma)!!.status)
        assertEquals(5f, library.getBook(emma)!!.rating)
        assertEquals(ReadingStatus.READING, library.getBook(dune)!!.status)
        assertNotNull(library.getBook(dune)!!.startedOn)
        assertNull(library.getBook(momo))
    }

    // ---- whose they are ----

    @Test fun whoseTheBooksAreIsSaidOfAllThatAreNotOutOnALoan() = runBlocking {
        val mine = library.addBook(Book(title = "Emma", ownership = Ownership.NOT_OWNED))
        val asked = library.addBook(Book(title = "Asked for"))
        val lent = library.addBook(Book(title = "Lent", lentTo = "Ben", loanId = "lent"))
        val copy = library.addBook(Book(title = "Borrowed", ownership = Ownership.BORROWED, borrowedFrom = "Ben", loanId = "borrowed"))
        val back = library.addBook(Book(title = "On its way back", ownership = Ownership.BORROWED, borrowedFrom = "Ben", loanId = "given"))
        val kept = library.addBook(Book(title = "Kept", ownership = Ownership.BORROWED, borrowedFrom = "Ben", loanId = "long gone"))
        db.social().upsertLoans(
            listOf(
                loan(LoanState.ASKED, lender = true, bookId = asked, id = "asked"),
                loan(LoanState.ON_LOAN, lender = true, bookId = lent, id = "lent"),
                loan(LoanState.ON_LOAN, lender = false, bookId = 900, id = "borrowed"),
                loan(LoanState.GIVEN_BACK, lender = false, bookId = 901, id = "given"),
            ),
        )
        val before = now()
        val deed = library.ownBooks(setOf(mine, asked, lent, copy, back, kept), Ownership.OWNED)
        // Those out on a loan say what the loan says. A question is no loan yet, and a loan nobody knows any more is over.
        assertEquals(3, deed.count)
        assertEquals(3, deed.leftAlone)
        for (title in listOf("Lent", "Borrowed", "On its way back")) assertEquals(before.getValue(title), now().getValue(title))
        for (title in listOf("Emma", "Asked for", "Kept")) assertEquals(title, Ownership.OWNED, now().getValue(title).ownership)
        // Said by hand, what the loan that is gone had left on the book is over, as on its page.
        assertEquals("", library.getBook(kept)!!.loanId)
        deed.undo!!()
        assertEquals(before, now())

        // When every one of them is out, nothing is done and nothing can be taken back.
        val none = library.ownBooks(setOf(lent, copy), Ownership.NOT_OWNED)
        assertEquals(0, none.count)
        assertEquals(2, none.leftAlone)
        assertEquals(before, now())
    }

    // ---- favourites ----

    @Test fun allBecomeFavouritesOrNoneAndBackGoesEachToWhatItWas() = runBlocking {
        val emma = library.addBook(Book(title = "Emma", favorite = true))
        val dune = library.addBook(Book(title = "Dune"))
        val deed = library.favourBooks(setOf(emma, dune), true)
        assertEquals(2, deed.count)
        assertTrue(library.allBooks().all { it.favorite })
        deed.undo!!()
        assertEquals(mapOf("Emma" to true, "Dune" to false), library.allBooks().associate { it.title to it.favorite })
        library.favourBooks(setOf(emma, dune), false)
        assertTrue(library.allBooks().none { it.favorite })
    }

    // ---- lists of one's own ----

    @Test fun aListGetsAllOfThemOrNoneAndOneThatWasNotTouchedStaysAsItIs() = runBlocking {
        val (emma, dune, momo) = listOf("Emma", "Dune", "Momo").map { library.addBook(Book(title = it)) }
        val (fantasy, holidays, half) = listOf("Fantasy", "Ferien", "Halb").map { library.createShelf(it) }
        library.setOnShelf(dune, fantasy, true)
        library.turn(dune, fantasy, out = true, faceOutReading = false)
        library.setOnShelf(emma, holidays, true)
        library.turn(emma, holidays, out = true, faceOutReading = false)
        library.setOnShelf(momo, holidays, true)
        library.setOnShelf(emma, half, true)
        val before = links()

        val deed = library.listBooks(setOf(emma, dune), mapOf(fantasy to true, holidays to false))
        assertEquals(2, deed.count)
        assertEquals(
            setOf(
                // Emma is new on it and shows her spine there, and Dune goes on showing its cover.
                BookShelf(emma, fantasy, faceOut = false), BookShelf(dune, fantasy, faceOut = true),
                // Only the chosen ones are gone from the other. And nobody said a word about the third.
                BookShelf(momo, holidays, faceOut = false), BookShelf(emma, half, faceOut = false),
            ),
            links(),
        )
        deed.undo!!()
        assertEquals(before, links())

        // What happened in the meantime stays: a list that was deleted does not come back, nor does a book on it.
        val again = library.listBooks(setOf(emma, dune), mapOf(fantasy to true, holidays to false))
        library.deleteShelf(holidays)
        library.deleteBook(dune)
        again.undo!!()
        assertEquals(setOf(BookShelf(emma, half, faceOut = false)), links())
    }

    @Test fun aListThatIsMadeForThemIsThereAfterwardsAndGoesWithTheWayBack() = runBlocking {
        val ids = listOf("Emma", "Dune").map { library.addBook(Book(title = it)) }.toSet()
        library.createShelf("Schon da")
        val made = listOf(Shelf(id = 41, name = "Fantasy", createdAt = 1), Shelf(id = 42, name = "Leer", createdAt = 1))
        val deed = library.listBooks(ids, mapOf(41L to true), made)
        assertEquals(listOf("Schon da", "Fantasy", "Leer"), library.shelves.first().map { it.name })
        assertEquals(ids, links().filter { it.shelfId == 41L }.map { it.bookId }.toSet())
        deed.undo!!()
        assertEquals(listOf("Schon da"), library.shelves.first().map { it.name })

        // Unless something stands on it by now: another book, or a thing.
        val second = library.listBooks(ids, mapOf(41L to true, 42L to true), made)
        val momo = library.addBook(Book(title = "Momo"), listOf(41L))
        library.addOrnament("list_42", OrnamentKind.CAT, 0)
        second.undo!!()
        assertEquals(listOf("Schon da", "Fantasy", "Leer"), library.shelves.first().map { it.name })
        assertEquals(setOf(BookShelf(momo, 41, faceOut = false)), links())
    }

    // ---- deleting ----

    @Test fun aBookThatALoanIsAboutIsNotDeletedWithTheOthers() = runBlocking {
        covers.file("several.jpg").writeBytes(byteArrayOf(1, 2, 3))
        val emma = library.addBook(Book(title = "Emma", coverPath = "several.jpg"))
        val dune = library.addBook(Book(title = "Dune"))
        val asked = library.addBook(Book(title = "Asked for"))
        val copy = library.addBook(Book(title = "Borrowed", ownership = Ownership.BORROWED, loanId = "borrowed"))
        library.addBook(Book(title = "Not chosen"))
        db.social().upsertLoans(listOf(loan(LoanState.ASKED, lender = true, bookId = asked, id = "asked"), loan(LoanState.ON_LOAN, lender = false, bookId = 900, id = "borrowed"), loan(LoanState.RETURNED, lender = true, bookId = dune, id = "over")))
        val deed = library.deleteBooks(setOf(emma, dune, asked, copy))
        assertEquals(2, deed.count)
        assertEquals(2, deed.leftAlone)
        assertNull(deed.undo)
        assertEquals(setOf("Asked for", "Borrowed", "Not chosen"), library.allBooks().map { it.title }.toSet())
        assertFalse(covers.file("several.jpg").exists())
    }

    // ---- what the sheets show ----

    @Test fun whatTheChosenBooksHaveInCommonIsShown() {
        val books = listOf(Book(id = 1, title = "Emma", status = ReadingStatus.READ), Book(id = 2, title = "Dune", status = ReadingStatus.READ), Book(id = 3, title = "Momo"))
        val state = LibraryState(all = books, links = listOf(BookShelf(1, 7), BookShelf(2, 7), BookShelf(3, 7), BookShelf(1, 8), BookShelf(99, 9)))
        // One that is gone meanwhile is not among them any more.
        assertEquals(listOf(1L, 3L), state.chosenBooks(setOf(3, 1, 77)).map { it.id })
        assertEquals(ReadingStatus.READ, books.take(2).shared { it.status })
        assertNull(books.shared { it.status })
        assertNull(emptyList<Book>().shared { it.status })
        assertEquals(ToggleableState.On, state.onList(7, books))
        assertEquals(ToggleableState.Indeterminate, state.onList(8, books))
        assertEquals(ToggleableState.On, state.onList(8, books.take(1)))
        assertEquals(ToggleableState.Off, state.onList(9, books))
    }

    @Test fun aBoxGoesFromHalfToAllToNoneAndBackToWhatItWas() {
        val (on, off, half) = Triple(ToggleableState.On, ToggleableState.Off, ToggleableState.Indeterminate)
        fun round(before: ToggleableState) = generateSequence(before) { nextTick(before, it) }.drop(1).take(3).toList()
        assertEquals(listOf(on, off, half), round(half))
        assertEquals(listOf(off, on, off), round(on))
        assertEquals(listOf(on, off, on), round(off))
    }

    // ---- turned on one shelf ----

    @Test fun aBookIsTurnedOnOneOfItsShelvesOnly() = runBlocking {
        val dune = library.addBook(Book(title = "Dune"))
        val (fantasy, holidays) = listOf("Fantasy", "Ferien").map { library.createShelf(it) }
        // A book that is put on a list starts there with its spine, also when it shows its cover elsewhere.
        library.turn(dune, shelfId = null, out = true, faceOutReading = false)
        library.setOnShelf(dune, fantasy, true)
        library.setOnShelf(dune, holidays, true)
        suspend fun stands() = listOf(library.getBook(dune)!!.faceOut) + library.linksOf(dune).first().sortedBy { it.shelfId }.map { it.faceOut }
        assertEquals(listOf(true, false, false), stands())
        library.turn(dune, fantasy, out = true, faceOutReading = false)
        assertEquals(listOf(true, true, false), stands())
        library.turn(dune, shelfId = null, out = false, faceOutReading = false)
        assertEquals(listOf(false, true, false), stands())
        library.turn(dune, fantasy, out = false, faceOutReading = false)
        assertEquals(listOf(false, false, false), stands())
        // A list it is not on, and a book that is gone: nothing to turn.
        library.turn(dune, shelfId = 999, out = true, faceOutReading = false)
        library.turn(998, shelfId = null, out = true, faceOutReading = false)
        assertEquals(listOf(false, false, false), stands())
    }

    @Test fun aListFromBeforeLooksTheSameAfterTheBookIsTurnedOnTheShelfOfItsStatus() = runBlocking {
        val fantasy = library.createShelf("Fantasy")
        /** A book on a list as an older version of the app left it, turned on the shelf of its status. Returns how it stands on the list then. */
        suspend fun turned(book: Book, out: Boolean, faceOutReading: Boolean): Boolean? {
            val id = library.addBook(book)
            db.shelves().link(BookShelf(id, fantasy))
            library.turn(id, shelfId = null, out = out, faceOutReading = faceOutReading)
            assertEquals(out, library.getBook(id)!!.faceOut)
            return library.linksOf(id).first().single().faceOut
        }
        for (setting in listOf(false, true)) {
            assertEquals(false, turned(Book(title = "Emma"), out = true, faceOutReading = setting))
            assertEquals(true, turned(Book(title = "Dune", faceOut = true), out = false, faceOutReading = setting))
        }
        // One that is being read shows its cover on the list as long as the setting says so.
        assertEquals(false, turned(Book(title = "Momo", status = ReadingStatus.READING), out = true, faceOutReading = false))
        assertEquals(true, turned(Book(title = "Faust", status = ReadingStatus.READING), out = true, faceOutReading = true))

        // Turned on the list itself, the shelf of its status and the other lists are left out of it.
        val heidi = library.addBook(Book(title = "Heidi"))
        val holidays = library.createShelf("Ferien")
        db.shelves().link(BookShelf(heidi, fantasy))
        db.shelves().link(BookShelf(heidi, holidays))
        library.turn(heidi, fantasy, out = true, faceOutReading = false)
        assertFalse(library.getBook(heidi)!!.faceOut)
        assertEquals(mapOf(fantasy to true, holidays to null), library.linksOf(heidi).first().associate { it.shelfId to it.faceOut })
    }

    @Test fun whateverPutsABookOnAListSaysHowItStandsThere() = runBlocking {
        val fantasy = library.createShelf("Fantasy")
        library.addBook(Book(title = "Emma", faceOut = true), listOf(fantasy))
        library.addBooks(listOf(Book(title = "Dune", faceOut = true) to listOf(fantasy)))
        library.importBooks(ImportPlan("Test", listOf(PlannedBook(Book(title = "Momo", faceOut = true), lists = listOf("Fantasy")))))
        library.listBooks(setOf(library.addBook(Book(title = "Faust", faceOut = true))), mapOf(fantasy to true))
        // Its spine, whatever it shows elsewhere.
        assertEquals(listOf(false, false, false, false), links().map { it.faceOut })
    }
}
