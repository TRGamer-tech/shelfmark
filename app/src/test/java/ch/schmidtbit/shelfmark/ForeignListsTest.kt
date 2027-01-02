package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.importer.Csv
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.importer.decodeText
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.withStatus
import ch.schmidtbit.shelfmark.data.repo.LibraryJoin
import ch.schmidtbit.shelfmark.data.repo.LoanBooks
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.ZoneOffset

/** How a list from another app is read, letter by letter, and which of its books are the same ones. The website reads it the same way. */
class ForeignListsTest {
    private fun day(text: String) = LocalDate.parse(text).toEpochDay()
    private fun parse(csv: String) = CsvImporter.parse(csv, ZoneOffset.UTC)!!

    // ---- letters ----

    @Test fun umlautsArriveHoweverTheFileWasSaved() {
        val list = "Titel;Autor;Verlag\nAnsichten eines Clowns;Heinrich Böll;Köln\nCafé «Mühle»;Zoë;12 €"
        val windows = Charset.forName("windows-1252")
        assertEquals(list, decodeText(list.toByteArray()))
        assertEquals(list, decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + list.toByteArray()))
        assertEquals(list, decodeText(list.toByteArray(windows)))
        // What a spreadsheet calls "Unicode text", and the same from a computer that writes the large half first.
        assertEquals(list, decodeText(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE)))
        assertEquals(list, decodeText(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + list.toByteArray(Charsets.UTF_16BE)))
        assertEquals("", decodeText(ByteArray(0)))
    }

    // ---- quotation marks ----

    @Test fun aQuotationMarkInTheMiddleOfAFieldIsALetter() {
        val rows = Csv.parse("title,author,status\nDas 12\" Buch,Autor A,read\nMomo,Michael Ende,read\nEmma,Jane Austen,read")
        assertEquals(listOf("title", "Das 12\" Buch", "Momo", "Emma"), rows.map { it.first() })
        // Tables with tabs hardly ever quote.
        assertEquals(3, Csv.parse("title\treview\nDune\tWas für ein \"Buch\nMomo\tJa").size)
        assertEquals(listOf("Momo", "Ende"), Csv.parse("Mo\u0000mo,En\u0000de").single())
        // At the beginning it opens a field, also after a blank, and there everything is as it was.
        assertEquals(listOf("a", "b, c", "say \"hi\"", "x\ny"), Csv.parse("a, \"b, c\",\"say \"\"hi\"\"\",\"x\ny\"").single().map { it.trim() })
        // What follows a field that was closed belongs to it.
        assertEquals(listOf(listOf("Das Parfum\" und ich\"", "Süskind"), listOf("Momo", "Ende")), Csv.parse("\"Das \"Parfum\" und ich\",Süskind\nMomo,Ende"))
        // As Goodreads wraps its numbers, with and without quotes around them.
        val goodreads = parse("Title,Author,ISBN,ISBN13,Exclusive Shelf\nDune,Frank Herbert,=\"0441172717\",=\"9780441172719\",read\nMomo,Michael Ende,=\"\",\"=\"\"9783522202558\"\"\",to-read")
        assertEquals(listOf("9780441172719", "9783522202558"), goodreads.books.map { it.book.isbn })
    }

    // ---- dates ----

    @Test fun datesAreReadTheWayPeopleWriteThem() {
        for (text in listOf("2024-01-05", "2024-1-5", "2024/01/05", "2024/1/5 08:00:00", "2024-01-05T10:00:00Z", "5.1.2024", "05.01.2024", "5.1.2024 12:30", "1/5/2024", "01/05/2024 7:15 PM")) {
            assertEquals(text, day("2024-01-05"), CsvImporter.day(text))
        }
        // Only one way of reading these makes sense.
        assertEquals(day("2023-12-25"), CsvImporter.day("25/12/2023"))
        assertEquals(day("2023-12-25"), CsvImporter.day("12/25/2023", dayFirst = true))
        // February has no 31st: its last day.
        assertEquals(day("2024-02-29"), CsvImporter.day("31.02.2024"))
        for (text in listOf("", "soon", "2024", "5 January 2024", "13.13.2024", "2024-13-01", "0000-01-01", "1/5/24", "1/5/20245")) assertNull(text, CsvImporter.day(text))
    }

    @Test fun oneDateThatBeginsWithItsDayDecidesForTheWholeFile() {
        fun finished(vararg dates: String) = parse("title,status,finished,added\n" + dates.withIndex().joinToString("\n") { (n, date) -> "Buch $n,read,$date,1/2/2024" })
        // An American spreadsheet.
        assertEquals(listOf(day("2024-01-05"), day("2024-12-25")), finished("1/5/2024", "12/25/2024").books.map { it.book.finishedOn })
        // A British one: the third row says so for the first, and for the day the books were added.
        val british = finished("1/5/2024", "3/4/2024", "25/12/2023")
        assertEquals(listOf(day("2024-05-01"), day("2024-04-03"), day("2023-12-25")), british.books.map { it.book.finishedOn })
        assertEquals(day("2024-02-01"), british.books.first().book.addedAt / 86_400_000)
        assertEquals(0, british.unreadDates)
        // Also where it stands at the end of a range, as in the lists of StoryGraph.
        val range = parse("Title,Read Status,Dates Read\nDune,read,3/1/2024-25/1/2024").books.single().book
        assertEquals(day("2024-01-03") to day("2024-01-25"), range.startedOn to range.finishedOn)
    }

    @Test fun datesThatCannotBeReadAreCounted() {
        val plan = parse("title,status,started,finished,added\nDune,read,im Mai,5 January 2024,2024-01-06\nMomo,read,,2024-02-01,gestern\nEmma,read,,,")
        assertEquals(3, plan.unreadDates)
        assertEquals(listOf(null, day("2024-02-01"), null), plan.books.map { it.book.finishedOn })
        assertEquals(0, parse("title,finished\nDune,2024-01-05\nMomo,").unreadDates)
    }

    // ---- the same book ----

    private val first = Book(title = "One piece", authors = "Eiichiro Oda", isbn = "9783551756114", series = "One Piece", seriesPosition = 1f)
    private val second = first.copy(isbn = "9783551756121", seriesPosition = 2f)
    private val third = first.copy(isbn = "9783551756138", seriesPosition = 3f)

    /** As the catalogues of the libraries know them: no word about a series. */
    private fun Book.bare() = copy(series = "", seriesPosition = 0f)

    @Test fun volumesThatShareTheirTitleAreDifferentBooks() {
        assertFalse(CsvImporter.sameBook(first, second))
        // The place alone says it, whatever is known about the numbers.
        assertFalse(CsvImporter.sameBook(first.copy(isbn = ""), second))
        assertFalse(CsvImporter.sameBook(first.copy(isbn = "", series = ""), second.copy(isbn = "", series = "")))
        // The same place in another edition is the same volume, and the same number the same book, whatever else is written.
        assertTrue(CsvImporter.sameBook(first, first.copy(isbn = "9783551799999")))
        assertTrue(CsvImporter.sameBook(first, first.copy(title = "One Piece 1", seriesPosition = 0f)))
        // A novel in two editions is one book, also where only one of the two lists knows the series.
        val stone = Book(title = "Der Stein der Weisen", authors = "J. K. Rowling", isbn = "9783551551672", series = "Harry Potter", seriesPosition = 1f)
        val scanned = stone.bare().copy(isbn = "9783551354013")
        assertTrue(CsvImporter.sameBook(stone, scanned))
        // It learns its place from the list, and the same list finds it again the next time.
        val filled = CsvImporter.fillGaps(scanned, stone)
        assertEquals("Harry Potter" to 1f, filled.series to filled.seriesPosition)
        assertTrue(CsvImporter.sameBook(stone, filled))
        assertTrue(CsvImporter.sameBook(stone, filled.copy(seriesPosition = 0f)))
    }

    @Test fun severalBooksOfOneNameSayThatItIsTheNameOfASeries() {
        // One of them could be another edition. Of two that are on the shelf with different numbers, a third is a third.
        assertEquals(0, CsvImporter.Index(listOf(first.bare())).find(second.bare()))
        val two = CsvImporter.Index(listOf(first.bare(), second.bare()))
        assertEquals(-1, two.find(third.bare()))
        assertEquals(1, two.find(second.bare()))
        // A book without a number may be any of them.
        assertEquals(0, two.find(third.bare().copy(isbn = "")))
        // The rows of a file say as much before any of them is on the shelf.
        assertEquals(-1, CsvImporter.Index(listOf(first.bare()), alongside = listOf(second.bare(), third.bare())).find(second.bare()))
        // One book here and one in the file with another number are two editions of the same.
        assertEquals(0, CsvImporter.Index(listOf(first.bare()), alongside = listOf(second.bare())).find(second.bare()))
        // A book that gains a number speaks up as well.
        val grown = CsvImporter.Index(listOf(first.bare(), second.bare().copy(isbn = "", authors = "Oda")))
        grown.replace(1, second.bare())
        assertEquals(-1, grown.find(third.bare()))
        assertEquals(1, grown.find(second.bare()))
    }

    @Test fun twoLibrariesWithVolumesOfOneSeriesKeepThemAll() {
        fun library(from: Int, bare: Boolean) = BackupPayload(
            exportedAt = 0, shelves = emptyList(), links = emptyList(), quotes = emptyList(),
            books = (from..from + 2).map { first.copy(id = it.toLong(), isbn = "978355175${6000 + it}", seriesPosition = it.toFloat(), addedAt = 1, updatedAt = 1).let { b -> if (bare) b.bare() else b } },
        )
        for (bare in listOf(false, true)) {
            val joined = LibraryJoin.join(account = library(1, bare), device = library(4, bare))
            assertEquals((1..6).map { "978355175${6000 + it}" }, joined.books.map { it.isbn }.sorted())
        }
        // One volume there and two others here, and one that both have: only the two of the device say that this is a series.
        fun one(number: Int) = first.copy(id = number.toLong(), isbn = "978355175${6000 + number}", addedAt = 1, updatedAt = 1).bare()
        val there = library(1, bare = true).copy(books = listOf(one(1)))
        for (here in listOf(listOf(one(2), one(3)), listOf(one(3), one(1), one(2)), listOf(one(1), one(2), one(3)))) {
            val joined = LibraryJoin.join(account = there, device = there.copy(books = here))
            assertEquals((1..3).map { "978355175${6000 + it}" }, joined.books.map { it.isbn }.sorted())
        }
    }

    @Test fun borrowingOneVolumeLeavesTheWishForAnotherAlone() {
        fun wish(id: Long, book: Book) = book.bare().copy(id = id, status = ReadingStatus.WISHLIST, ownership = Ownership.NOT_OWNED, addedAt = 1, updatedAt = 1)
        val loan = Loan(id = "0a1b2c3d-4e5f-4000-8000-000000000001", lender = false, peerId = "anna", peerName = "Anna", bookId = 7, title = third.title, authors = third.authors, isbn = third.isbn, state = LoanState.ON_LOAN)
        // The wish for this very volume becomes the copy, although one for another volume stands before it.
        val changed = LoanBooks.follow(listOf(wish(1, first), wish(2, second), wish(3, third)), listOf(loan), emptyList(), now = 9).single()
        assertEquals(3L, changed.id)
        // Nobody wished for this one. That there are several says the whole library, not only the wishes.
        for (other in listOf(wish(1, first), wish(1, first).copy(ownership = Ownership.OWNED))) {
            val fresh = LoanBooks.follow(listOf(other, wish(2, second)), listOf(loan), emptyList(), now = 9).single()
            assertEquals(LoanBooks.loanBookId(loan.id), fresh.id)
        }
    }

    /** The website is held against the same days (csvImport.test.ts, "a last day comes only with the reading it ended"). */
    @Test fun aLastDayComesOnlyWithTheReadingItEnded() {
        val theirs = Book(title = "Emma", authors = "Jane Austen", pageCount = 300, status = ReadingStatus.READ, currentPage = 300, readCount = 2, startedOn = 19_700, finishedOn = 19_787)
        val now = 20_807L
        fun of(book: Book) = listOf(book.status, book.startedOn, book.finishedOn, book.currentPage, book.readCount)
        val here = Book(title = "Emma", authors = "Jane Austen", pageCount = 320)
        // Scanned, and nothing said about reading it. Also where an import of before left only the day.
        val read = listOf(ReadingStatus.READ, 19_700L, 19_787L, 320, 2)
        assertEquals(read, of(CsvImporter.fillGaps(here, theirs)))
        assertEquals(read, of(CsvImporter.fillGaps(here.copy(finishedOn = 19_787), theirs)))
        // Being read for another time, since a day that is known or not. Finished now, it is finished today.
        for (begun in listOf(20_788L, null)) {
            val again = CsvImporter.fillGaps(here.copy(status = ReadingStatus.READING, startedOn = begun, currentPage = 40), theirs)
            assertEquals(listOf(ReadingStatus.READING, begun, 19_787L, 40, 2), of(again))
            assertEquals(listOf(ReadingStatus.READ, begun, now, 320, 3), of(again.withStatus(ReadingStatus.READ, now)))
        }
        // The other app knew first that this reading is over: then that is its last day, and it was read once.
        val over = CsvImporter.fillGaps(here.copy(status = ReadingStatus.READING, startedOn = 19_780), theirs)
        assertEquals(listOf(ReadingStatus.READING, 19_780L, 19_787L, 0, 0), of(over))
        assertEquals(listOf(ReadingStatus.READ, 19_780L, 19_787L, 320, 1), of(over.withStatus(ReadingStatus.READ, now)))
        // A wish stays a wish, and what is known here stays as it is.
        assertEquals(listOf(ReadingStatus.WISHLIST, 19_700L, 19_787L, 0, 2), of(CsvImporter.fillGaps(here.copy(status = ReadingStatus.WISHLIST), theirs)))
        val known = here.copy(status = ReadingStatus.READ, readCount = 1, startedOn = 20_000, finishedOn = 20_010, currentPage = 320)
        assertEquals(of(known), of(CsvImporter.fillGaps(known, theirs)))
        // A day in a list that does not call the book read says nothing.
        assertEquals(of(here), of(CsvImporter.fillGaps(here, theirs.copy(status = ReadingStatus.NONE, readCount = 0, startedOn = null))))
    }
}
