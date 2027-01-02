package ch.schmidtbit.shelfmark.data.model

import kotlin.math.roundToInt

/**
 * Moves a book to another built-in list and keeps the reading dates in step:
 * starting a book stamps the start date, finishing it stamps the end date.
 * Dates the user already entered are never overwritten.
 */
fun Book.withStatus(newStatus: ReadingStatus, today: Long): Book {
    if (newStatus == status) return this
    val moved = copy(status = newStatus)
    return when (newStatus) {
        // Picking up a finished book again is a re-read: it starts from the first page, whichever list the book was on in
        // between. The day it was finished on stays until it is finished again: what was read in a year was read in it,
        // whatever one does with the book afterwards.
        ReadingStatus.READING -> {
            // The re-read began already, and the book was only put away for a while. Where nobody knows on what day it was finished, the bookmark tells.
            val goesOn = status != ReadingStatus.READ && startedOn != null && (if (finishedOn != null) startedOn > finishedOn else pageCount !in 1..currentPage)
            when {
                !finishedOnce -> moved.copy(startedOn = startedOn ?: today, finishedOn = null)
                goesOn -> moved
                else -> moved.copy(startedOn = today, currentPage = 0)
            }
        }
        ReadingStatus.READ -> {
            // An end that does not lie after the beginning is that of the reading before, and so is one where nobody knows when this reading began.
            val before = status == ReadingStatus.READING && readCount > 0 && finishedOn != null && (startedOn == null || finishedOn <= startedOn)
            moved.copy(
                finishedOn = if (before) today else finishedOn ?: today,
                currentPage = if (pageCount > 0) pageCount else currentPage,
                readCount = readCount + 1,
            )
        }
        // "Read" that is taken back on the same day was a slip of the finger: the book was never finished, and its bookmark
        // is not at the end. What was finished on another day stays in the year it was finished in.
        ReadingStatus.WISHLIST, ReadingStatus.NONE ->
            if (status == ReadingStatus.READ && finishedOn == today && readCount == 1) {
                moved.copy(finishedOn = null, readCount = 0, currentPage = if (pageCount in 1..currentPage) 0 else currentPage)
            } else moved
        ReadingStatus.ABANDONED -> moved
    }
}

/**
 * Whether the book was finished at least once. These are the books every count goes by, with [Book.finishedOn] for the
 * day, and not only those on the list of what is read: one that is being read again was finished all the same.
 */
val Book.finishedOnce: Boolean get() = status == ReadingStatus.READ || readCount > 0

/**
 * Whether what was read of the book on [day] belongs to another reading than the one that ended on [Book.finishedOn]:
 * the book was begun again since, or it was read before, and on that day the reading that ended there had not begun yet.
 * So it says nothing about how that one went.
 */
fun Book.otherReadingOn(day: Long): Boolean = finishedOn != null && startedOn != null &&
    (if (startedOn >= finishedOn && day > finishedOn) true else readCount > 1 && startedOn <= finishedOn && day < startedOn)

/**
 * How much of its [book] somebody read while this was logged, in the pages the book is counted in: of an audiobook those
 * are minutes, and where nobody noted a place in it the time will do.
 */
fun ReadingSession.covers(book: Book): Int = if (book.isAudio && pages == 0) minutes.roundToInt() else pages

/** On this day, 2 January 2027, the app and the website began to keep the last day of a reading while the book is read again. */
private const val LAST_DAY_KEPT_SINCE = 20_820L

/**
 * A book that was begun again here and finished on a device with an older app. That one writes a last day only where there is none, and
 * there was the one of the reading before: so the end lies before the beginning, which comes from nowhere else. The book was finished
 * when it was changed there. [dayOf] says on which day a moment was.
 */
fun Book.finishedElsewhere(dayOf: (Long) -> Long): Book {
    if (status != ReadingStatus.READ || readCount < 2 || finishedOn == null || startedOn == null || finishedOn >= startedOn) return this
    val day = dayOf(updatedAt)
    return if (day >= maxOf(startedOn, LAST_DAY_KEPT_SINCE)) copy(finishedOn = day) else this
}

/**
 * Takes back a move to another list. [before] is the book as it was when it was moved:
 * the list, the reading dates, the bookmark and the number of reads are what a move
 * changes, and they are put back. Whatever else happened to the book since stays.
 */
fun Book.withStatusOf(before: Book): Book =
    copy(status = before.status, startedOn = before.startedOn, finishedOn = before.finishedOn, currentPage = before.currentPage, readCount = before.readCount)

/**
 * What saving the edit form does to a book. [opened] is the book as the form found it,
 * [form] what the reader made of it, and this is the book as it is stored at the moment
 * of saving, which a sync or another screen may have changed while the form stood open.
 * Only what the form shows is taken from it, and of that only what the reader changed:
 * the stars, the list, the review and everything else the form never showed stay as they
 * are stored, and so does a field the reader left alone.
 */
fun Book.withFormOf(opened: Book, form: Book): Book {
    fun <T> pick(of: (Book) -> T): T = if (of(form) != of(opened)) of(form) else of(this)
    return copy(
        title = pick { it.title },
        subtitle = pick { it.subtitle },
        authors = pick { it.authors },
        isbn = pick { it.isbn },
        publisher = pick { it.publisher },
        publishedYear = pick { it.publishedYear },
        language = pick { it.language },
        pageCount = pick { it.pageCount },
        format = pick { it.format },
        description = pick { it.description },
        coverUrl = pick { it.coverUrl },
        coverPath = pick { it.coverPath },
        genres = pick { it.genres },
        tags = pick { it.tags },
        series = pick { it.series },
        seriesPosition = pick { it.seriesPosition },
    )
}

/** Why a book is on the shelf without being in the reader's hands. */
enum class Away {
    /** Somebody else has it: lent by hand, or through a loan that is out. */
    LENT,

    /** It was borrowed and went back to its owner before the reader finished it. */
    RETURNED,

    /** It is not the reader's and never was: a wish, a copy from the library. */
    NOT_MINE,
}

/**
 * Whether this book is away, and why (see "Books that are away" in supabase/README.md,
 * and samples/away-cases.json there for every combination). The website decides it the
 * same way, from the book alone, in this order:
 *
 *  - lent: [Book.lentTo] says to whom, in every list. A loan that is out writes that name,
 *    a loan that is over takes it away again, and so does "got it back" for a book lent by hand.
 *  - read: a book that is read and not lent is solid, whoever owns it.
 *  - given back, not finished: the book is not the reader's and was borrowed, through a loan
 *    or by hand.
 *  - not mine: the book is not the reader's and never was, or it is on the wishlist while it
 *    says it is owned (a move to the wishlist leaves the ownership as it was).
 *
 * Everything else is here: an owned book in every list but the wishlist, and a borrowed book
 * in every list, since the reader has it.
 */
val Book.away: Away?
    get() = when {
        lentTo.isNotBlank() -> Away.LENT
        status == ReadingStatus.READ -> null
        ownership == Ownership.NOT_OWNED -> if (loanId.isNotBlank() || borrowedFrom.isNotBlank()) Away.RETURNED else Away.NOT_MINE
        ownership == Ownership.OWNED && status == ReadingStatus.WISHLIST -> Away.NOT_MINE
        else -> null
    }

/**
 * Whether the book shows its cover on the shelf of its status in the spine view: when it was
 * turned there, and when books being read stand face out ([faceOutReading], a setting of the
 * account) and it is being read. So it stands where books are shown without a shelf as well, in
 * the results of a search for instance. See "Face out" in supabase/README.md.
 */
fun Book.standsFaceOut(faceOutReading: Boolean): Boolean = faceOut || (faceOutReading && status == ReadingStatus.READING)

/**
 * Whether the book shows its cover on the list that [link] puts it on. Every shelf has a say of
 * its own; a link that says nothing leaves it to the shelf of the status.
 */
fun Book.standsFaceOut(link: BookShelf, faceOutReading: Boolean): Boolean = link.faceOut ?: standsFaceOut(faceOutReading)

/**
 * Whether turning the book changes how it stands on the shelf of its status. A book that stands
 * face out because it is being read stays so whatever it says itself, until the setting is off or
 * it is read. On a list of the reader's own it can always be turned.
 */
fun Book.canTurn(faceOutReading: Boolean): Boolean = !(faceOutReading && status == ReadingStatus.READING)

/**
 * The [links] of this book that have to be written before its own [Book.faceOut] changes: those
 * that say nothing yet get what is shown at that moment. So turning the book on the shelf of its
 * status turns it nowhere else, and a library from before lists had a say looks as it did.
 */
fun Book.linksToSettle(links: List<BookShelf>, faceOutReading: Boolean): List<BookShelf> =
    links.filter { it.bookId == id && it.faceOut == null }.map { it.copy(faceOut = standsFaceOut(faceOutReading)) }

/** Sensible defaults for a book that is being added to the given list. */
fun Book.withDefaultsFor(newStatus: ReadingStatus, today: Long): Book {
    val owned = if (newStatus == ReadingStatus.WISHLIST) Ownership.NOT_OWNED else ownership
    val physical = format != BookFormat.EBOOK && format != BookFormat.AUDIOBOOK
    return copy(ownership = owned, lendable = physical).withStatus(newStatus, today)
}

val Book.isAudio: Boolean get() = format == BookFormat.AUDIOBOOK

fun Book.genreList(): List<String> = genres.split(',').map { it.trim() }.filter { it.isNotEmpty() }

fun Book.tagList(): List<String> = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }

/** Reading progress from 0 to 1, or null when it cannot be computed. */
val Book.progress: Float?
    get() = if (pageCount > 0 && currentPage > 0) (currentPage.toFloat() / pageCount).coerceIn(0f, 1f) else null
