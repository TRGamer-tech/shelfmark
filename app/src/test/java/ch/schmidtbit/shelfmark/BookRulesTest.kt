package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.canTurn
import ch.schmidtbit.shelfmark.data.model.finishedElsewhere
import ch.schmidtbit.shelfmark.data.model.finishedOnce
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
        assertEquals(0, again.currentPage)
        val second = again.withStatus(ReadingStatus.READ, 230)
        assertEquals(2, second.readCount)
        assertEquals(230L, second.finishedOn)
    }

    @Test fun aSecondReadingKeepsTheDayOfTheFirstUntilItIsThrough() {
        val again = book.copy(startedOn = 5).withStatus(ReadingStatus.READ, 9).withStatus(ReadingStatus.READING, 200)
        // What was finished in a year was finished in it, also while it is being read again.
        assertEquals(9L, again.finishedOn)
        assertTrue(again.finishedOnce)
        // Started and finished again within a day, that of the first reading.
        val quick = book.withStatus(ReadingStatus.READ, 9).withStatus(ReadingStatus.READING, 9)
        assertEquals(9L, quick.withStatus(ReadingStatus.READ, 9).finishedOn)
        assertEquals(11L, quick.withStatus(ReadingStatus.READ, 11).finishedOn)
        // An end the reader wrote down for this reading stays, and so does one of a book that was never started again.
        assertEquals(220L, again.copy(finishedOn = 220).withStatus(ReadingStatus.READ, 230).finishedOn)
        assertEquals(9L, book.copy(startedOn = 9, finishedOn = 9, readCount = 1).withStatus(ReadingStatus.READ, 230).finishedOn)
        // A book that was never finished begins without an end, whatever day somebody wrote down for it.
        for (status in listOf(ReadingStatus.NONE, ReadingStatus.WISHLIST, ReadingStatus.ABANDONED)) {
            assertNull(status.name, book.copy(status = status, finishedOn = 9).withStatus(ReadingStatus.READING, 200).finishedOn)
        }
    }

    @Test fun aBookIsReadAgainFromWhicheverListItWasOnInBetween() {
        // First back to what is still to be read, and started from there weeks later.
        for (status in listOf(ReadingStatus.NONE, ReadingStatus.WISHLIST, ReadingStatus.ABANDONED)) {
            val again = book.copy(startedOn = 5).withStatus(ReadingStatus.READ, 9).withStatus(status, 150).withStatus(ReadingStatus.READING, 200)
            assertEquals(status.name, 200L to 9L, again.startedOn to again.finishedOn)
            assertEquals(status.name, 0 to 1, again.currentPage to again.readCount)
            assertEquals(status.name, 230L, again.withStatus(ReadingStatus.READ, 230).finishedOn)
        }
        // A second reading that was put away for a while goes on where it was.
        val away = book.copy(startedOn = 5).withStatus(ReadingStatus.READ, 9).withStatus(ReadingStatus.READING, 100).copy(currentPage = 250).withStatus(ReadingStatus.ABANDONED, 120)
        val on = away.withStatus(ReadingStatus.READING, 200)
        assertEquals(100L to 9L, on.startedOn to on.finishedOn)
        assertEquals(250, on.currentPage)
    }

    @Test fun aBookThatWasReadOnADayNobodyKnowsBeginsOnItsFirstPageAgain() {
        // As from a list of another app: read, with the bookmark at the end and without a day.
        val brought = book.copy(status = ReadingStatus.READ, readCount = 1, currentPage = 600)
        val again = brought.withStatus(ReadingStatus.READING, 200)
        assertEquals(200L to null, again.startedOn to again.finishedOn)
        assertEquals(0, again.currentPage)
        // Put away in the middle it goes on there, and not from the beginning.
        val on = again.copy(currentPage = 250).withStatus(ReadingStatus.ABANDONED, 210).withStatus(ReadingStatus.READING, 230)
        assertEquals(200L to 250, on.startedOn to on.currentPage)
        // Back to the unread ones first, as it came.
        val later = brought.copy(startedOn = 100).withStatus(ReadingStatus.NONE, 150).withStatus(ReadingStatus.READING, 200)
        assertEquals(200L to 0, later.startedOn to later.currentPage)
    }

    @Test fun aSecondReadingThatAnOlderAppFinishedGetsItsLastDay() {
        val day = 24 * 60 * 60 * 1000L
        // Begun again here on 2 January 2027. The older app counts it as read and leaves the day of the first reading.
        val there = book.copy(startedOn = 20_570).withStatus(ReadingStatus.READ, 20_574).withStatus(ReadingStatus.READING, 20_820).copy(status = ReadingStatus.READ, readCount = 2, updatedAt = 20_838 * day + 1)
        val mended = there.finishedElsewhere { it / day }
        assertEquals(20_838L, mended.finishedOn)
        assertEquals(mended, mended.finishedElsewhere { it / day })
        // Everything else is left alone: one that is still read, one that was read once, and odd days from before there was this.
        for (other in listOf(there.copy(status = ReadingStatus.READING), there.copy(readCount = 1), there.copy(updatedAt = 20_800 * day), there.copy(finishedOn = 20_821))) assertEquals(other, other.finishedElsewhere { it / day })
    }

    @Test fun readTakenBackOnTheSameDayWasNeverRead() {
        for (status in listOf(ReadingStatus.NONE, ReadingStatus.WISHLIST)) {
            val back = book.withStatus(ReadingStatus.READ, 50).withStatus(status, 50)
            assertNull(status.name, back.finishedOn)
            assertEquals(status.name, 0, back.readCount)
            assertEquals(status.name, 0, back.currentPage)
            assertFalse(status.name, back.finishedOnce)
            // The day after, and for a book that was read before, it is not a slip of the finger any more.
            val later = book.withStatus(ReadingStatus.READ, 50).withStatus(status, 51)
            assertEquals(status.name, 50L to 1, later.finishedOn to later.readCount)
            val twice = book.copy(readCount = 1).withStatus(ReadingStatus.READ, 50).withStatus(status, 50)
            assertEquals(status.name, 50L to 2, twice.finishedOn to twice.readCount)
        }
        // Given up is not taken back.
        assertEquals(1, book.withStatus(ReadingStatus.READ, 50).withStatus(ReadingStatus.ABANDONED, 50).readCount)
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
