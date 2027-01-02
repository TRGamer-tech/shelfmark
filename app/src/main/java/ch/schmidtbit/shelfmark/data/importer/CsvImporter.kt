package ch.schmidtbit.shelfmark.data.importer

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.finishedOnce
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.data.remote.extractYear
import ch.schmidtbit.shelfmark.data.remote.parseFormat
import ch.schmidtbit.shelfmark.data.remote.stripHtml
import ch.schmidtbit.shelfmark.util.Isbn
import ch.schmidtbit.shelfmark.util.Numbers
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The text of a file. Lists that come out of a spreadsheet on Windows are often not UTF-8: read as
 * such every umlaut would be lost, so what is no UTF-8 is read as Windows-1252. A file that begins with
 * the mark of UTF-16 (spreadsheets call it "Unicode text") is that. The website reads files the same way.
 */
fun decodeText(bytes: ByteArray): String {
    fun begins(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
    return when {
        begins(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        begins(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        begins(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> try {
            // A new decoder is a strict one: it says so when something is no UTF-8.
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
}

/**
 * Plain CSV reading: quoted fields, doubled quotes, line breaks inside quotes, any common separator.
 * A quotation mark only opens a field at its beginning. Anywhere else it is a letter like any other:
 * the inches of a 12" record must not swallow all the rows that follow.
 */
object Csv {
    fun parse(text: String): List<List<String>> {
        // A sign that is none, which some programs leave in a file, could not be kept on the server.
        val content = text.removePrefix("﻿").replace("\u0000", "")
        val separator = separatorOf(content.lineSequence().firstOrNull().orEmpty())
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < content.length) {
            val c = content[i]
            when {
                quoted && c == '"' && content.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                c == '"' && field.isBlank() && !quoted -> { field.setLength(0); quoted = true }
                !quoted && c == separator -> { row.add(field.toString()); field.setLength(0) }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && content.getOrNull(i + 1) == '\n') i++
                    row.add(field.toString()); field.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = ArrayList()
                }
                else -> field.append(c)
            }
            i++
        }
        row.add(field.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    private fun separatorOf(header: String): Char = listOf(',', ';', '\t').maxByOrNull { sep -> header.count { it == sep } } ?: ','
}

/** A CSV file with a header row. Columns are found by name, whatever their case or order. */
class CsvTable(rows: List<List<String>>) {
    private val header: List<String> = rows.firstOrNull().orEmpty().map { it.trim().lowercase() }
    val rows: List<List<String>> = rows.drop(1)

    fun has(vararg names: String): Boolean = names.any { it in header }

    /** The value of the first of [names] that exists as a column and is not empty in this row. */
    fun get(row: List<String>, vararg names: String): String {
        for (name in names) {
            val index = header.indexOf(name)
            val value = row.getOrNull(index)?.trim().orEmpty()
            if (index >= 0 && value.isNotEmpty()) return value
        }
        return ""
    }

    /** Everything that stands in the columns called [names]. */
    fun all(names: Set<String>): Sequence<String> {
        val columns = header.indices.filter { header[it] in names }
        return rows.asSequence().flatMap { row -> columns.mapNotNull(row::getOrNull) }
    }
}

/** A book read from a foreign file, with the names of the custom lists it should go on. */
data class PlannedBook(val book: Book, val lists: List<String> = emptyList())

/** What a file holds. [unreadDates] is how many of its dates say something that is no day this app can read. */
data class ImportPlan(val source: String, val books: List<PlannedBook>, val unreadDates: Int = 0)

/**
 * Reads book lists exported by other apps. Goodreads and StoryGraph are recognised by
 * their columns. Anything else is matched by column name, so most CSV exports work.
 */
object CsvImporter {
    const val GOODREADS = "Goodreads"
    const val STORYGRAPH = "StoryGraph"
    const val GENERIC = "CSV"

    /** Returns null when the text is not a table of books (no title column). */
    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): ImportPlan? {
        val table = CsvTable(Csv.parse(text))
        val days = Days(dayFirst = table.all(DATE_COLUMNS).any(::beginsWithTheDay), zone)
        val (source, books) = when {
            table.has("exclusive shelf") && table.has("title") -> GOODREADS to table.rows.mapNotNull { goodreads(table, it, days) }
            table.has("read status") && table.has("title") -> STORYGRAPH to table.rows.mapNotNull { storygraph(table, it, days) }
            table.has("title", "book_title", "name", "titel", "buchtitel") -> GENERIC to table.rows.mapNotNull { generic(table, it, days) }
            else -> return null
        }
        return if (books.isEmpty()) null else ImportPlan(source, books, days.unread)
    }

    private fun goodreads(t: CsvTable, row: List<String>, days: Days): PlannedBook? {
        val (title, series, position) = splitSeries(t.get(row, "title"))
        if (title.isBlank()) return null
        val shelf = t.get(row, "exclusive shelf")
        val owned = (t.get(row, "owned copies").toIntOrNull() ?: 0) > 0
        val status = status(shelf, owned)
        val finished = days.read(t.get(row, "date read"))
        return PlannedBook(
            book = Book(
                title = title,
                authors = (listOf(t.get(row, "author")) + people(t.get(row, "additional authors"))).filter { it.isNotBlank() }.joinToString(", "),
                isbn = isbn(t.get(row, "isbn13"), t.get(row, "isbn")),
                publisher = t.get(row, "publisher"),
                publishedYear = extractYear(t.get(row, "original publication year", "year published")),
                pageCount = t.get(row, "number of pages").toIntOrNull() ?: 0,
                format = parseFormat(t.get(row, "binding")),
                rating = rating(t.get(row, "my rating")),
                review = stripHtml(t.get(row, "my review")),
                finishedOn = finished.takeIf { status == ReadingStatus.READ },
                readCount = if (status == ReadingStatus.READ) (t.get(row, "read count").toIntOrNull() ?: 1).coerceAtLeast(1) else 0,
                series = series,
                seriesPosition = position,
                addedAt = days.moment(t.get(row, "date added")),
            ).finish(status, owned),
            lists = t.get(row, "bookshelves").split(',').map { it.trim() }
                .filter { it.isNotEmpty() && it !in setOf("read", "currently-reading", "to-read") },
        )
    }

    private fun storygraph(t: CsvTable, row: List<String>, days: Days): PlannedBook? {
        val title = t.get(row, "title")
        if (title.isBlank()) return null
        val owned = t.get(row, "owned?", "owned").lowercase() in setOf("yes", "true", "1")
        val status = status(t.get(row, "read status"), owned)
        // "Dates Read" holds ranges like 2024/01/03-2024/01/20, several of them for re-reads.
        val lastRange = t.get(row, "dates read").split(',').lastOrNull().orEmpty().trim()
        val finished = days.read(t.get(row, "last date read"), lastRange.substringAfterLast('-'))
        return PlannedBook(
            book = Book(
                title = title,
                authors = people(t.get(row, "authors")).joinToString(", "),
                isbn = isbn(t.get(row, "isbn/uid")),
                format = when (t.get(row, "format").lowercase()) {
                    "audio" -> BookFormat.AUDIOBOOK
                    "digital" -> BookFormat.EBOOK
                    else -> parseFormat(t.get(row, "format"))
                },
                rating = rating(t.get(row, "star rating")),
                review = stripHtml(t.get(row, "review")),
                startedOn = if ('-' in lastRange) days.read(lastRange.substringBefore('-')) else null,
                finishedOn = finished.takeIf { status == ReadingStatus.READ },
                readCount = if (status == ReadingStatus.READ) (t.get(row, "read count").toIntOrNull() ?: 1).coerceAtLeast(1) else 0,
                tags = t.get(row, "tags"),
                addedAt = days.moment(t.get(row, "date added")),
            ).finish(status, owned),
        )
    }

    private fun generic(t: CsvTable, row: List<String>, days: Days): PlannedBook? {
        val title = t.get(row, "title", "book_title", "name", "titel", "buchtitel")
        if (title.isBlank()) return null
        val status = status(t.get(row, "status", "read status", "exclusive shelf", "shelf", "state", "lesestatus", "regal"), owned = true)
        val cover = t.get(row, "cover_url", "cover", "cover_link", "image", "thumbnail")
        return PlannedBook(
            book = Book(
                title = title,
                subtitle = t.get(row, "subtitle", "untertitel"),
                authors = people(t.get(row, "authors", "author(s)", "author", "author_names", "autor", "autoren", "autorin", "verfasser")).joinToString(", "),
                isbn = isbn(t.get(row, "isbn13", "isbn_13", "isbn", "isbn10", "isbn_10")),
                publisher = t.get(row, "publisher", "verlag"),
                publishedYear = extractYear(t.get(row, "published_date", "published", "publication_date", "published_at", "year", "jahr", "erscheinungsjahr")),
                language = t.get(row, "language", "sprache"),
                description = stripHtml(t.get(row, "description", "beschreibung", "klappentext")),
                format = parseFormat(t.get(row, "type", "format", "book_type", "reading_format", "binding", "einband")),
                pageCount = t.get(row, "pages", "page_count", "pages_count", "number of pages", "total_pages", "seiten", "seitenzahl").toIntOrNull() ?: 0,
                rating = rating(t.get(row, "rating", "my rating", "star_rating", "star rating", "bewertung", "sterne")),
                spice = t.get(row, "spice", "spice_level").toIntOrNull()?.coerceIn(0, 5) ?: 0,
                review = stripHtml(t.get(row, "latest_review", "review", "my review", "rezension")),
                series = t.get(row, "series", "series_name", "reihe", "serie"),
                seriesPosition = t.get(row, "series_position", "series_index", "series_number", "volume", "series_order", "band").let(Numbers::seriesPosition),
                genres = t.get(row, "genres", "genre"),
                tags = t.get(row, "tags"),
                favorite = t.get(row, "favorite", "favourite", "is_favorite").lowercase() in setOf("true", "yes", "1", "y"),
                coverUrl = cover.takeIf { it.startsWith("http") }.orEmpty(),
                startedOn = days.read(t.get(row, "start_date", "started", "date started")),
                finishedOn = days.read(t.get(row, "end_date", "finished", "date read", "date finished")),
                readCount = t.get(row, "read_count", "read count").toIntOrNull() ?: 0,
                addedAt = days.moment(t.get(row, "date_added", "added", "created_at", "dateadded", "date added")),
            ).finish(status, owned = true),
        )
    }

    /** Settles the fields that depend on the list the book ends up on. */
    private fun Book.finish(status: ReadingStatus, owned: Boolean): Book = copy(
        status = status,
        ownership = if (status == ReadingStatus.WISHLIST && !owned) Ownership.NOT_OWNED else Ownership.OWNED,
        lendable = format != BookFormat.EBOOK && format != BookFormat.AUDIOBOOK && !(status == ReadingStatus.WISHLIST && !owned),
        readCount = if (status == ReadingStatus.READ) readCount.coerceAtLeast(1) else readCount,
        currentPage = if (status == ReadingStatus.READ) pageCount else 0,
    )

    /** Maps the many words apps use for a reading state. A book to read that is not owned is a wish. */
    internal fun status(word: String, owned: Boolean): ReadingStatus = when (word.trim().lowercase()) {
        "read", "finished", "completed", "done", "gelesen", "beendet" -> ReadingStatus.READ
        "currently-reading", "currently reading", "reading", "in progress", "in-progress", "paused", "on hold", "on-hold", "am lesen", "lese ich" -> ReadingStatus.READING
        "did-not-finish", "did not finish", "dnf", "gave up", "abandoned", "stopped", "abgebrochen" -> ReadingStatus.ABANDONED
        "to-read", "to read", "want to read", "want-to-read", "tbr", "planned", "wishlist", "wunschliste" ->
            if (owned) ReadingStatus.NONE else ReadingStatus.WISHLIST
        else -> ReadingStatus.NONE
    }

    private val seriesInTitle = Regex("""^(.+?)\s*\((.+?),?\s*#(\d+(?:[.,]\d+)?)\)$""")

    /** Splits "Dune (Dune, #1)" into the title, the series and the position in it. */
    internal fun splitSeries(raw: String): Triple<String, String, Float> {
        val match = seriesInTitle.matchEntire(raw.trim()) ?: return Triple(raw.trim(), "", 0f)
        val (title, series, position) = match.destructured
        return Triple(title.trim(), series.trim(), Numbers.seriesPosition(position))
    }

    private fun people(text: String): List<String> = text.split(',', ';', '&').map { it.trim() }.filter { it.isNotEmpty() }

    /** Goodreads wraps ISBNs as ="0441172717" so that spreadsheets keep the leading zero. */
    private fun isbn(vararg candidates: String): String =
        candidates.firstNotNullOfOrNull { Isbn.to13(it.removePrefix("=").trim('"')) }.orEmpty()

    private fun rating(text: String): Float = (Numbers.decimal(text)?.toFloat() ?: 0f).coerceIn(0f, 5f)

    /** Every column a date is read from. */
    private val DATE_COLUMNS = setOf(
        "date read", "date added", "last date read", "dates read", "start_date", "started", "date started",
        "end_date", "finished", "date finished", "date_added", "added", "created_at", "dateadded",
    )

    // A date with the year at one end, and one digit or two for day and month. A time of day or anything else may follow.
    private val YEAR_FIRST = Regex("""(\d{4})([/-])(\d{1,2})\2(\d{1,2})(?!\d)""")
    private val YEAR_LAST = Regex("""(\d{1,2})([/.])(\d{1,2})\2(\d{4})(?!\d)""")
    private val SLASHES = Regex("""(?<!\d)(\d{1,2})/\d{1,2}/\d{4}(?!\d)""")

    /** Whether there is a date with slashes in [text] that can only begin with its day, such as 25/12/2023. */
    private fun beginsWithTheDay(text: String): Boolean = SLASHES.findAll(text).any { it.groupValues[1].toInt() > 12 }

    /**
     * Reads the days in one file, all of them the same way. 1/5/2024 is the fifth of January where
     * spreadsheets are American, and the first of May elsewhere: one date in the file that can only
     * begin with its day decides it for all ([dayFirst]).
     */
    private class Days(private val dayFirst: Boolean, private val zone: ZoneId) {
        /** How many places hold something that is no day. They are empty in the book, so the reader has to hear of it. */
        var unread = 0
            private set

        /** The day the first of [texts] gives that gives one. Null when none does. */
        fun read(vararg texts: String): Long? {
            val day = texts.firstNotNullOfOrNull { day(it, dayFirst) }
            if (day == null && texts.any { it.isNotBlank() }) unread++
            return day
        }

        /** Noon of the day in [text], or this moment when it gives none. */
        fun moment(text: String): Long =
            read(text)?.let { LocalDate.ofEpochDay(it).atTime(12, 0).atZone(zone).toInstant().toEpochMilli() } ?: System.currentTimeMillis()
    }

    /** The day a [text] from another app gives, with or without a time of day behind it. */
    internal fun day(text: String, dayFirst: Boolean = false): Long? {
        val value = text.trim()
        YEAR_FIRST.matchAt(value, 0)?.destructured?.let { (year, _, month, day) -> return dayOf(year, month, day) }
        val (first, sign, second, year) = YEAR_LAST.matchAt(value, 0)?.destructured ?: return null
        // With points the day always comes first.
        if (sign == ".") return dayOf(year, second, first)
        return if (dayFirst) dayOf(year, second, first) ?: dayOf(year, first, second) else dayOf(year, first, second) ?: dayOf(year, second, first)
    }

    /** The 31st of a short month is its last day. */
    private fun dayOf(year: String, month: String, day: String): Long? {
        if (year.toInt() < 1 || month.toInt() !in 1..12 || day.toInt() !in 1..31) return null
        val of = YearMonth.of(year.toInt(), month.toInt())
        return of.atDay(minOf(day.toInt(), of.lengthOfMonth())).toEpochDay()
    }

    /**
     * Two records describe the same book when the ISBN matches, or title and first author do: another
     * edition of a book is that book. The volumes of a series may all be called like the series, so
     * with two places in it that differ they are two books.
     */
    fun sameBook(a: Book, b: Book): Boolean = (a.isbn.isNotBlank() && a.isbn == b.isbn) || (nameOf(a) == nameOf(b) && !otherVolume(a, b))

    /** What a book is called: its title and its first author, however they are written. */
    private fun nameOf(book: Book): String = RemoteBook.normalise(book.title) + "|" + RemoteBook.normalise(book.authors.substringBefore(','))

    private fun otherVolume(a: Book, b: Book): Boolean = a.seriesPosition > 0f && b.seriesPosition > 0f && a.seriesPosition != b.seriesPosition

    private fun otherIsbn(a: Book, b: Book): Boolean = a.isbn.isNotBlank() && b.isbn.isNotBlank() && a.isbn != b.isbn

    /**
     * A list of books in which the first one that is the same as a given book ([sameBook]) is
     * found at once, by its ISBN and by its title with the first author. A file with a few
     * thousand rows, held against a library of a few thousand books row by row, is millions
     * of comparisons, and the phone stands still for them.
     *
     * A list knows more than two books do. Where several of its books have one name and different
     * ISBNs, that is the name of a series, and a book with yet another ISBN is a volume that is
     * not there. [alongside] are books that are not in the list and say as much: the rows of a file.
     */
    class Index(books: List<Book>, alongside: List<Book> = emptyList()) {
        /** Whether books of one name have been met with more than one ISBN. */
        private class Numbers {
            private var isbn = ""
            var several = false
                private set

            fun hear(book: Book) {
                if (book.isbn.isBlank()) return
                if (isbn.isEmpty()) isbn = book.isbn else if (isbn != book.isbn) several = true
            }
        }

        /**
         * The books of one name, and where they stand, in that order. The list and the books alongside each speak for
         * themselves: one book here and one there with another ISBN are two editions, and no series.
         */
        private class Namesakes {
            val at = ArrayList<Int>(1)
            val here = Numbers()
            val alongside = Numbers()
            val series: Boolean get() = here.several || alongside.several
        }

        private val all = books.toMutableList()
        private val byIsbn = HashMap<String, Int>()
        private val byName = HashMap<String, Namesakes>()

        init {
            all.forEachIndexed { at, book -> note(book, at) }
            alongside.forEach { namesakes(it).alongside.hear(it) }
        }

        val size: Int get() = all.size

        operator fun get(at: Int): Book = all[at]

        /** Where the first book stands that is the same as [book] and is none of those at [but], or -1. */
        fun find(book: Book, but: Set<Int> = emptySet()): Int {
            val isbnAt = if (book.isbn.isBlank()) null else byIsbn[book.isbn]?.let { at -> if (at !in but) at else all.indices.firstOrNull { it !in but && all[it].isbn == book.isbn } }
            val named = byName[nameOf(book)]
            val nameAt = named?.at?.firstOrNull { at -> at !in but && all[at].let { !otherVolume(it, book) && !(named.series && otherIsbn(it, book)) } }
            return when {
                isbnAt == null -> nameAt ?: -1
                nameAt == null -> isbnAt
                else -> minOf(isbnAt, nameAt)
            }
        }

        fun add(book: Book) {
            all += book
            note(book, all.lastIndex)
        }

        /** Puts [book] in the place of the one at [at]. It may have gained an ISBN, by which a later row finds it. */
        fun replace(at: Int, book: Book) {
            all[at] = book
            note(book, at)
        }

        private fun namesakes(book: Book): Namesakes = byName.getOrPut(nameOf(book), ::Namesakes)

        // An ISBN keeps the earliest book it was given: that is the one "the first that matches" means.
        private fun note(book: Book, at: Int) {
            if (book.isbn.isNotBlank()) byIsbn[book.isbn] = minOf(byIsbn[book.isbn] ?: at, at)
            val named = namesakes(book)
            named.here.hear(book)
            val spot = named.at.binarySearch(at)
            if (spot < 0) named.at.add(-spot - 1, at)
        }
    }

    /** Adds what [incoming] knows and [existing] lacks. Nothing the user already entered is overwritten. */
    fun fillGaps(existing: Book, incoming: Book): Book = existing.copy(
        isbn = existing.isbn.ifBlank { incoming.isbn },
        publisher = existing.publisher.ifBlank { incoming.publisher },
        publishedYear = existing.publishedYear.ifBlank { incoming.publishedYear },
        pageCount = if (existing.pageCount > 0) existing.pageCount else incoming.pageCount,
        format = if (existing.format != BookFormat.UNKNOWN) existing.format else incoming.format,
        description = existing.description.ifBlank { incoming.description },
        coverUrl = existing.coverUrl.ifBlank { incoming.coverUrl },
        rating = if (existing.rating > 0f) existing.rating else incoming.rating,
        review = existing.review.ifBlank { incoming.review },
        genres = existing.genres.ifBlank { incoming.genres },
        tags = existing.tags.ifBlank { incoming.tags },
        series = existing.series.ifBlank { incoming.series },
        seriesPosition = if (existing.seriesPosition > 0f) existing.seriesPosition else incoming.seriesPosition,
    ).withReadingOf(incoming)

    /**
     * How far a book was read, once [incoming] has said what is not known here. The day it was finished on comes only together
     * with the finishing: on its own it would stand in a book that nobody has read, and would still be its last day when it is
     * finished some time. A book nobody has said anything about here becomes a read one. Any other stays on its list with its
     * first day and its bookmark, and was read before.
     */
    private fun Book.withReadingOf(incoming: Book): Book {
        if (!incoming.finishedOnce) return copy(startedOn = startedOn ?: incoming.startedOn)
        val ended = finishedOn ?: incoming.finishedOn
        if (status == ReadingStatus.NONE && startedOn == null && currentPage == 0 && readCount == 0) {
            return copy(status = ReadingStatus.READ, startedOn = incoming.startedOn, finishedOn = ended, currentPage = pageCount, readCount = maxOf(1, incoming.readCount))
        }
        // An end after the beginning here is the end of this very reading, which was only not ticked off yet.
        val over = startedOn != null && ended != null && ended > startedOn
        return copy(
            // The first day of a book that is being read is not that of the reading before.
            startedOn = if (status == ReadingStatus.READING) startedOn else startedOn ?: incoming.startedOn,
            finishedOn = ended,
            readCount = if (readCount > 0 || over) readCount else maxOf(1, incoming.readCount),
        )
    }
}
