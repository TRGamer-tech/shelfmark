package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.canTurn
import ch.schmidtbit.shelfmark.data.model.linksToSettle
import ch.schmidtbit.shelfmark.data.model.outOnLoan
import ch.schmidtbit.shelfmark.data.model.ownedByHand
import ch.schmidtbit.shelfmark.data.model.progress
import ch.schmidtbit.shelfmark.data.model.standsFaceOut
import ch.schmidtbit.shelfmark.data.model.tiedDown
import ch.schmidtbit.shelfmark.data.model.withDefaultsFor
import ch.schmidtbit.shelfmark.data.model.withStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookRulesTest {
    private val book = Book(title = "Dune", pageCount = 600)

    @Test fun startingStampsStartDate() {
        val reading = book.withStatus(ReadingStatus.READING, today = 100)
        assertEquals(100L, reading.startedOn)
        assertNull(reading.finishedOn)
    }

    @Test fun finishingStampsEndDateAndFillsProgress() {
        val read = book.withStatus(ReadingStatus.READING, 100).withStatus(ReadingStatus.READ, 120)
        assertEquals(100L, read.startedOn)
        assertEquals(120L, read.finishedOn)
        assertEquals(600, read.currentPage)
        assertEquals(1f, read.progress)
    }

    @Test fun datesTheUserEnteredAreKept() {
        val read = book.copy(startedOn = 5, finishedOn = 9).withStatus(ReadingStatus.READ, 120)
        assertEquals(5L, read.startedOn)
        assertEquals(9L, read.finishedOn)
    }

    @Test fun rereadingStartsOverAndCountsTheSecondRead() {
        val first = book.copy(startedOn = 5).withStatus(ReadingStatus.READ, 9)
        assertEquals(1, first.readCount)
        val again = first.withStatus(ReadingStatus.READING, 200)
        assertEquals(200L, again.startedOn)
        assertNull(again.finishedOn)
        assertEquals(0, again.currentPage)
        assertEquals(2, again.withStatus(ReadingStatus.READ, 230).readCount)
    }

    @Test fun wishlistBooksAreNotOwned() {
        assertEquals(Ownership.NOT_OWNED, book.withDefaultsFor(ReadingStatus.WISHLIST, 1).ownership)
        assertEquals(Ownership.OWNED, book.withDefaultsFor(ReadingStatus.READING, 1).ownership)
    }

    @Test fun onlyPhysicalOwnedBooksNotOnLoanCanBeLent() {
        assertTrue(book.withDefaultsFor(ReadingStatus.NONE, 1).availableToLend)
        assertFalse(book.copy(format = BookFormat.EBOOK).withDefaultsFor(ReadingStatus.NONE, 1).availableToLend)
        assertFalse(book.copy(ownership = Ownership.BORROWED).availableToLend)
        assertFalse(book.copy(lentTo = "Anna").availableToLend)
        assertFalse(book.withDefaultsFor(ReadingStatus.WISHLIST, 1).availableToLend)
    }

    @Test fun aBookStandsFaceOutWhenTurnedOrWhenItIsReadAndTheShelfSaysSo() {
        ReadingStatus.entries.forEach { status ->
            val book = book.copy(status = status)
            // Not turned: only a book being read, and only with the setting.
            assertFalse(status.name, book.standsFaceOut(faceOutReading = false))
            assertEquals(status.name, status == ReadingStatus.READING, book.standsFaceOut(faceOutReading = true))
            // Turned: face out in every list, with the setting and without.
            assertTrue(status.name, book.copy(faceOut = true).standsFaceOut(faceOutReading = false))
            assertTrue(status.name, book.copy(faceOut = true).standsFaceOut(faceOutReading = true))
            // It can be turned unless the setting holds it face out because it is being read.
            assertTrue(status.name, book.canTurn(faceOutReading = false))
            assertEquals(status.name, status != ReadingStatus.READING, book.canTurn(faceOutReading = true))
        }
    }

    @Test fun everyListHasASayOfItsOwnAboutABook() {
        for (status in ReadingStatus.entries) for (turned in listOf(false, true)) for (setting in listOf(false, true)) {
            val book = book.copy(id = 1, status = status, faceOut = turned)
            val name = "$status, turned: $turned, setting: $setting"
            // What the list says counts there, whatever the shelf of the status does.
            assertTrue(name, book.standsFaceOut(BookShelf(1, 7, faceOut = true), setting))
            assertFalse(name, book.standsFaceOut(BookShelf(1, 7, faceOut = false), setting))
            // One that says nothing, from before lists had a say, goes by the shelf of the status.
            assertEquals(name, book.standsFaceOut(setting), book.standsFaceOut(BookShelf(1, 7), setting))
        }
    }

    @Test fun beforeABookIsTurnedItsListsAreToldWhatTheyShow() {
        val links = listOf(BookShelf(1, 7), BookShelf(1, 8, faceOut = true), BookShelf(1, 9, faceOut = false), BookShelf(2, 7))
        fun settled(book: Book, faceOutReading: Boolean) = book.linksToSettle(links, faceOutReading)
        val unread = book.copy(id = 1, status = ReadingStatus.NONE)
        // Only its own link that says nothing yet, and that one gets what is shown at this moment.
        assertEquals(listOf(BookShelf(1, 7, faceOut = false)), settled(unread, faceOutReading = false))
        assertEquals(listOf(BookShelf(1, 7, faceOut = false)), settled(unread, faceOutReading = true))
        assertEquals(listOf(BookShelf(1, 7, faceOut = true)), settled(unread.copy(faceOut = true), faceOutReading = false))
        // A book that shows its cover because it is being read and the setting says so shows it on the list as well.
        val reading = unread.copy(status = ReadingStatus.READING)
        assertEquals(listOf(BookShelf(1, 7, faceOut = false)), settled(reading, faceOutReading = false))
        assertEquals(listOf(BookShelf(1, 7, faceOut = true)), settled(reading, faceOutReading = true))
        assertTrue(unread.linksToSettle(links.drop(1), faceOutReading = false).isEmpty())
    }

    @Test fun aLoanThatIsNotOverTiesABookDownAndOneThatIsOutSaysWhoseItIs() {
        fun loan(state: LoanState, lender: Boolean = true, bookId: Long = 1, id: String = "loan") =
            Loan(id = id, lender = lender, peerId = "ben", peerName = "Ben", bookId = bookId, title = "Dune", state = state, askedAt = 1, updatedAt = 1)
        val mine = book.copy(id = 1)
        for (state in LoanState.entries) {
            // My book that somebody wants, is promised or has.
            assertEquals(state.name, !state.over, mine.tiedDown(listOf(loan(state))))
            assertEquals(state.name, state.out, mine.outOnLoan(listOf(loan(state))))
            // The copy that came with a loan. The lender's book has a number of its own, which may be that of any book of mine.
            val copy = book.copy(id = 5, ownership = Ownership.BORROWED, loanId = "loan")
            assertEquals(state.name, !state.over, copy.tiedDown(listOf(loan(state, lender = false))))
            assertEquals(state.name, state.out, copy.outOnLoan(listOf(loan(state, lender = false))))
            assertFalse(state.name, mine.tiedDown(listOf(loan(state, lender = false))))
        }
        // Somebody else's question about another book is none of its business.
        assertFalse(mine.tiedDown(listOf(loan(LoanState.ON_LOAN, bookId = 2))))
        // With several loans one that runs is enough.
        assertTrue(mine.tiedDown(listOf(loan(LoanState.RETURNED), loan(LoanState.ASKED, id = "next"))))
        assertFalse(mine.outOnLoan(listOf(loan(LoanState.RETURNED), loan(LoanState.ASKED, id = "next"))))
    }

    @Test fun sayingWhoseABookIsByHandEndsWhatALoanThatIsGoneLeftOnIt() {
        val copy = book.copy(id = 5, ownership = Ownership.BORROWED, borrowedFrom = "Anna", loanId = "loan")
        val loan = Loan(id = "loan", lender = false, peerId = "anna", peerName = "Anna", bookId = 1, title = "Dune", state = LoanState.RETURNED, askedAt = 1, updatedAt = 1)
        // While the loan is known it stays the copy that came with it.
        assertEquals(copy.copy(ownership = Ownership.OWNED), copy.ownedByHand(Ownership.OWNED, listOf(loan)))
        // Nobody knows the loan any more.
        assertEquals(copy.copy(ownership = Ownership.OWNED, loanId = ""), copy.ownedByHand(Ownership.OWNED, emptyList()))
        // Nothing said, nothing changed.
        assertEquals(copy, copy.ownedByHand(Ownership.BORROWED, emptyList()))
        assertEquals(book.copy(ownership = Ownership.NOT_OWNED), book.ownedByHand(Ownership.NOT_OWNED, listOf(loan)))
    }
}
