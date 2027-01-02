package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingMath
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.data.stats.GoalMath
import ch.schmidtbit.shelfmark.data.stats.StatsCalculator
import ch.schmidtbit.shelfmark.ui.components.nextRating
import ch.schmidtbit.shelfmark.ui.components.packRows
import ch.schmidtbit.shelfmark.ui.library.BookOrder
import ch.schmidtbit.shelfmark.ui.library.LibraryFilter
import ch.schmidtbit.shelfmark.ui.stats.dayAndMonth
import ch.schmidtbit.shelfmark.ui.stats.monthName
import ch.schmidtbit.shelfmark.ui.stats.weekdayName
import ch.schmidtbit.shelfmark.util.BarcodeDecoder
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.OcrText
import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.EAN13Writer
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LogicTest {
    // ---- barcode ----

    /** Draws an EAN-13 barcode into a greyscale frame, the way the camera would see it. */
    private fun barcodeFrame(code: String, width: Int = 640, height: Int = 360): ByteArray {
        val matrix = EAN13Writer().encode(code, BarcodeFormat.EAN_13, 380, 120)
        val frame = ByteArray(width * height) { 0xE6.toByte() }
        val left = (width - matrix.width) / 2
        val top = (height - matrix.height) / 2
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) frame[(top + y) * width + left + x] = 0x14
        }
        return frame
    }

    @Test fun scannerReadsAnIsbnBarcode() {
        assertEquals("9783257229530", BarcodeDecoder.decodeIsbn(barcodeFrame("9783257229530"), 640, 360))
    }

    @Test fun scannerReadsABarcodeThatLiesSidewaysInTheFrame() {
        // Phone held upright: the sensor delivers the picture turned by 90 degrees.
        val sideways = BarcodeDecoder.rotate90(barcodeFrame("9780441172719"), 640, 360)
        assertEquals("9780441172719", BarcodeDecoder.decodeIsbn(sideways, 360, 640))
    }

    @Test fun scannerIgnoresBarcodesThatAreNotBooks() {
        assertNull(BarcodeDecoder.decodeIsbn(barcodeFrame("4006381333931"), 640, 360))
        assertNull(BarcodeDecoder.decodeIsbn(ByteArray(640 * 360) { 0x7F }, 640, 360))
    }

    // ---- OCR ----

    @Test fun ocrLinesBecomeRunningText() {
        fun joined(vararg lines: String) = OcrText.join(lines.toList())
        assertEquals("Die unendliche Geschichte beginnt in einem Antiquariat.", joined("Die unendliche Geschich-", "te beginnt in einem", " Antiquariat. ", ""))
        assertEquals("", OcrText.join(emptyList()))
        // A real compound keeps its hyphen, and nothing comes between.
        assertEquals("Reise nach Nord-Amerika zum Hals-Nasen-Ohren-Arzt", joined("Reise nach Nord-", "Amerika zum Hals-", "Nasen-Ohren-", "Arzt"))
        // Here it stands for a word that is left out.
        assertEquals("Haupt- und Nebensatz, fünf- bis sechsjährige", joined("Haupt-", "und Nebensatz, fünf-", "bis sechsjährige"))
        assertEquals("Er bleibt stehen, unten.", joined("Er bleibt ste-", "hen, un-", "ten."))
        // Words in capitals are parted like all others.
        assertEquals("OHNE FRIEDEN, sagt die US-Armee", joined("OHNE FRIE-", "DEN, sagt die US-", "Armee"))
        assertEquals("1914-1918, und/oder", joined("1914-", "1918, und/", "oder"))
        // Whatever the recogniser took the hyphen for.
        for (hyphen in listOf("\u2010", "\u2011", "\u00AD", "\u00AC", "\u2013")) assertEquals("Fenster", joined("Fen$hyphen", "ster"))
        // A dash is no hyphen.
        assertEquals("das Wetter \u2013 man hörte Regen \u2013", joined("das Wetter -", "man hörte Regen --"))
    }

    @Test fun signsOfAPageAreTidiedUp() {
        fun joined(vararg lines: String) = OcrText.join(lines.toList())
        assertEquals("\u201EWas ist mit mir geschehen?\u201C dachte er.", joined(",,Was ist mit mir ge-", "schehen?\" dachte er."))
        // The second mark is not there at all, but the text goes on in small letters.
        assertEquals("\u201EWas ist mit mir geschehen?\u201C dachte er. Wirklich? Ja.", joined("\u201EWas ist mit mir geschehen? dachte er. Wirklich? Ja."))
        assertEquals("\u00BBKommst du?\u00AB fragte sie. \u00ABJa!\u00BB rief er.", joined("\u00BBKommst du? fragte sie. \u00ABJa! rief er."))
        assertEquals("Was nun? dachte sie.", joined("Was nun? dachte sie."))
        assertEquals("\u201CDo you want to know?\u201D cried his wife, \"or not?\"", joined("\u201CDo you want to know? cried his wife, \"or not?\""))
        // Angles by their shape, for books from Germany as well as from Switzerland.
        assertEquals("\u00BBNein\u00AB, sagte sie, und \"ja\".", joined(">>Nein<\u00AB, sagte sie, und \"ja\"."))
        assertEquals("\u00ABNein\u00BB, sagte sie. 3 < 4", joined("<Nein>, sagte sie. 3 < 4"))
        assertEquals("Wo könnte er schlafen? Öffnen!", OcrText.tidy("Wo kÖnnte  er schlafen? Öffnen!"))
        assertEquals("war Reisender \u2013, hing \u2013 so", OcrText.tidy("war Reisender - -, hing - so"))
        assertEquals("hinterher. Ich wei\u00DF, da\u00DF ihr lacht", OcrText.tidy("| hinterher. |ch weif\u00DF, dal\u00DF ihr lacht |"))
        assertEquals("Ich, Ihnen, It, I'm, also, lieb, lb, als", OcrText.tidy("lch, lhnen, lt, l'm, also, lieb, lb, aIs"))
        assertEquals("Über dem Tisch, Übrigens, Übung, Öffnung, Öffentlich, Offen, Ähnlich, dünn", OcrText.tidyGerman("Uber dem Tisch, Ubrigens, Ubung, Offnung, Offentlich, Offen, Ahnlich, d\u00F9nn"))
        assertEquals("für Träumen trägt gänzlich auf bin", OcrText.tidyGerman("f\u1EE7r Tr\u1EA3umen tr\u0103gt g\u00E0nzlich au\u0165 b\u00ECn"))
        // Not every accent is a mistake.
        for (name in listOf("Knausgård", "Málaga", "Voilà", "vis-à-vis", "Citroën", "Bartók", "così", "Café", "São Paulo")) assertEquals(name, OcrText.tidyGerman(OcrText.tidy(name)))
        assertEquals("\u201EWas ist geschehen?\u201C dachte er. 5 * 3", joined("\u201EWas ist geschehen?* dachte er. 5 * 3"))
    }

    // ---- library ----

    private val books = listOf(
        Book(id = 1, title = "The Hobbit", authors = "J. R. R. Tolkien", status = ReadingStatus.READ, rating = 5f, addedAt = 10),
        Book(id = 2, title = "Der Vorleser", authors = "Bernhard Schlink", status = ReadingStatus.READING, rating = 3f, addedAt = 30),
        Book(id = 3, title = "Emma", authors = "Jane Austen", status = ReadingStatus.WISHLIST, ownership = Ownership.NOT_OWNED, addedAt = 20),
        Book(id = 4, title = "Dune", authors = "Frank Herbert", lentTo = "Ben", addedAt = 40),
        Book(id = 5, title = "Momo", authors = "Michael Ende", ownership = Ownership.BORROWED, addedAt = 50),
    )
    private val links = listOf(BookShelf(1, 7), BookShelf(4, 7))

    private fun titles(filter: LibraryFilter, query: String = "", sort: SortOrder = SortOrder.TITLE) =
        BookOrder().sort(books, sort).pick(links, filter, query).map { it.title }

    @Test fun filtersByListStatusAndOwnership() {
        assertEquals(listOf("Dune", "Emma", "The Hobbit", "Momo", "Der Vorleser"), titles(LibraryFilter.All))
        assertEquals(listOf("The Hobbit"), titles(LibraryFilter.Status(ReadingStatus.READ)))
        assertEquals(listOf("Emma"), titles(LibraryFilter.Status(ReadingStatus.WISHLIST)))
        assertEquals(listOf("Dune", "The Hobbit"), titles(LibraryFilter.OnShelf(7)))
        assertEquals(listOf("Dune"), titles(LibraryFilter.LentOut))
        assertEquals(listOf("Momo"), titles(LibraryFilter.Borrowed))
    }

    @Test fun searchMatchesTitleAndAuthor() {
        assertEquals(listOf("Der Vorleser"), titles(LibraryFilter.All, "schlink"))
        assertEquals(listOf("The Hobbit"), titles(LibraryFilter.All, "tolkien hob"))
        assertTrue(titles(LibraryFilter.All, "xyz").isEmpty())
        // Capitals do not count, and nothing is found from the end of a title into the name behind it.
        assertEquals(listOf("The Hobbit"), titles(LibraryFilter.All, " HOBBIT  Tolkien "))
        assertTrue(titles(LibraryFilter.All, "emmajane").isEmpty())
    }

    @Test fun sortsIgnoreArticlesAndUseSurnames() {
        assertEquals(listOf("Momo", "Dune", "Der Vorleser", "Emma", "The Hobbit"), titles(LibraryFilter.All, sort = SortOrder.ADDED))
        assertEquals(listOf("Emma", "Momo", "Dune", "Der Vorleser", "The Hobbit"), titles(LibraryFilter.All, sort = SortOrder.AUTHOR))
        assertEquals("The Hobbit", titles(LibraryFilter.All, sort = SortOrder.RATING).first())
    }

    @Test fun spinesArePackedIntoRowsThatFit() {
        assertEquals(listOf(0..2, 3..4), packRows(listOf(40f, 40f, 40f, 40f, 40f), maxWidth = 130f, gap = 2f))
        assertEquals(listOf(0..0, 1..1), packRows(listOf(200f, 200f), maxWidth = 130f, gap = 2f))
        assertTrue(packRows(emptyList(), 100f, 2f).isEmpty())
    }

    @Test fun tappingStarsCyclesWholeHalfClear() {
        assertEquals(4f, nextRating(0f, 4))
        assertEquals(3.5f, nextRating(4f, 4))
        assertEquals(0f, nextRating(3.5f, 4))
        assertEquals(2f, nextRating(4f, 2))
    }

    // ---- reading pace ----

    @Test fun timeLeftUsesMeasuredPaceWhenThereIsOne() {
        val book = Book(id = 1, title = "Dune", pageCount = 300, currentPage = 100)
        // No timed session: the reader's general speed of 1.5 minutes a page.
        assertEquals(300, ReadingMath.minutesLeft(book, emptyList(), 1.5f))
        // 40 pages in 80 minutes: 2 minutes a page for this book.
        val timed = listOf(ReadingSession(bookId = 1, startPage = 60, endPage = 100, minutes = 80f))
        assertEquals(400, ReadingMath.minutesLeft(book, timed, 1.5f))
        assertNull(ReadingMath.minutesLeft(book.copy(currentPage = 300), timed, 1.5f))
        assertNull(ReadingMath.minutesLeft(book.copy(pageCount = 0), timed, 1.5f))
    }

    // ---- statistics and goals ----

    private val zone = ZoneOffset.UTC
    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private fun at(date: String) = LocalDate.parse(date).atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val statBooks = listOf(
        Book(id = 1, title = "A", authors = "Jane Austen", pageCount = 300, status = ReadingStatus.READ, readCount = 1, finishedOn = day("2026-03-10"), rating = 4.5f, spice = 2, format = BookFormat.PAPERBACK, genres = "Classics, Romance"),
        Book(id = 2, title = "B", authors = "Jane Austen", pageCount = 200, status = ReadingStatus.READ, readCount = 1, finishedOn = day("2026-03-20"), rating = 3f, format = BookFormat.HARDCOVER, genres = "Classics"),
        Book(id = 3, title = "C", authors = "Frank Herbert", pageCount = 600, status = ReadingStatus.READING, format = BookFormat.PAPERBACK),
        Book(id = 4, title = "D", authors = "Old One", pageCount = 100, status = ReadingStatus.READ, readCount = 1, finishedOn = day("2025-12-01")),
    )
    private val statSessions = listOf(
        ReadingSession(id = 1, bookId = 1, startedAt = at("2026-03-08"), startPage = 0, endPage = 100, minutes = 120f),
        ReadingSession(id = 2, bookId = 1, startedAt = at("2026-03-09"), startPage = 100, endPage = 250, minutes = 0f),
        ReadingSession(id = 3, bookId = 1, startedAt = at("2026-03-10"), startPage = 250, endPage = 300, minutes = 60f),
        ReadingSession(id = 4, bookId = 3, startedAt = at("2026-11-21"), startPage = 0, endPage = 40, minutes = 50f),
    )

    @Test fun yearStatisticsCountBooksPagesAndTime() {
        val stats = StatsCalculator.compute(statBooks, statSessions, quoteCount = 3, today = LocalDate.parse("2026-11-22"), zone = zone)
        assertEquals(2, stats.thisYear.booksFinished)
        // Sessions of book 1 (300) and 3 (40), plus book 2 which was ticked off without sessions (200).
        assertEquals(540, stats.thisYear.pagesRead)
        assertEquals(230, stats.thisYear.minutesRead)
        assertEquals(4, stats.thisYear.sessions)
        assertEquals(2, stats.thisYear.booksPerMonth[2])
        assertEquals(500, stats.thisYear.pagesPerMonth[2])
        assertEquals(1, stats.lastYear.booksFinished)
        assertEquals(100, stats.lastYear.pagesRead)
        assertEquals(3.75f, stats.averageRating)
        assertEquals("Jane Austen" to 2, stats.topAuthors.first())
        assertEquals("Classics" to 2, stats.topGenres.first())
        assertEquals(listOf(0, 0, 1, 0, 1), stats.byRating)
    }

    @Test fun streaksCountConsecutiveDays() {
        assertEquals(3 to 3, StatsCalculator.streaks(setOf(10, 11, 12), today = 12))
        // Nothing read today yet: yesterday's streak still stands.
        assertEquals(3 to 3, StatsCalculator.streaks(setOf(10, 11, 12), today = 13))
        // A whole day missed: the current streak is gone, the record stays.
        assertEquals(0 to 3, StatsCalculator.streaks(setOf(10, 11, 12), today = 14))
        assertEquals(1 to 4, StatsCalculator.streaks(setOf(1, 2, 3, 4, 9), today = 9))
        assertEquals(0 to 0, StatsCalculator.streaks(emptySet(), today = 5))
    }

    @Test fun yearlyBookGoalTracksProgressAndPace() {
        val goal = Goal(id = 1, kind = GoalKind.BOOKS, target = 12, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY)
        val progress = GoalMath.progress(goal, statBooks, statSessions, LocalDate.parse("2026-11-22"), zone)
        assertEquals(day("2026-01-01"), progress.start)
        assertEquals(day("2026-12-31"), progress.end)
        assertEquals(2, progress.done)
        assertEquals(40, progress.daysLeft)
        assertFalse(progress.reached)
        assertFalse(progress.ahead)        // 2 of 12 with the year almost over
        assertEquals(0.25f, progress.perDay)
    }

    @Test fun pageAndTimeGoalsUseTheirOwnPeriods() {
        val today = LocalDate.parse("2026-11-22")   // a Sunday
        val weekly = Goal(id = 2, kind = GoalKind.PAGES, target = 30, startDay = 0, endDay = 0, repeat = GoalRepeat.WEEKLY)
        val week = GoalMath.progress(weekly, statBooks, statSessions, today, zone)
        assertEquals(day("2026-11-16"), week.start)
        assertEquals(day("2026-11-22"), week.end)
        assertEquals(40, week.done)
        assertTrue(week.reached)

        val once = Goal(id = 3, kind = GoalKind.MINUTES, target = 600, startDay = day("2026-03-01"), endDay = day("2026-03-31"))
        val march = GoalMath.progress(once, statBooks, statSessions, today, zone)
        assertEquals(180, march.done)
        assertEquals(0, march.daysLeft)
        assertNull(march.perDay)

        val daily = Goal(id = 4, kind = GoalKind.PAGES, target = 20, startDay = 0, endDay = 0, repeat = GoalRepeat.DAILY)
        assertEquals(0, GoalMath.progress(daily, statBooks, statSessions, today, zone).done)
        assertEquals(40, GoalMath.progress(daily, statBooks, statSessions, LocalDate.parse("2026-11-21"), zone).done)
    }

    // ---- the language of days and months ----

    @Test fun daysAndMonthsAreNamedInTheLanguageOfTheTexts() {
        val before = Locale.getDefault()
        val third = day("2026-03-03")
        fun on(phone: String): List<String> {
            Locale.setDefault(Locale.forLanguageTag(phone))
            return listOf(monthName(2), weekdayName(DayOfWeek.TUESDAY), Dates.format(third), LocalDate.ofEpochDay(third).format(dayAndMonth()))
        }
        try {
            // French, Italian and the other languages the app does not have: its texts are English then, and so is the rest.
            for (phone in listOf("fr-CH", "it", "ja-JP", "ar")) assertEquals(phone, listOf("March", "Tu", "3 Mar 2026", "3 Mar"), on(phone))
            // Who speaks one of the two keeps the ways of their country.
            assertEquals(listOf("März", "Di", "03.03.2026", "3. März"), on("de-CH"))
            assertEquals(listOf("March", "Tu", "Mar 3, 2026", "Mar 3"), on("en-US"))
            assertEquals(Locale.forLanguageTag("de-AT"), Dates.locale(Locale.forLanguageTag("de-AT")))
        } finally {
            Locale.setDefault(before)
        }
    }
}
