package ch.schmidtbit.shelfmark.data.stats

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.covers
import ch.schmidtbit.shelfmark.data.model.finishedOnce
import ch.schmidtbit.shelfmark.data.model.isAudio
import ch.schmidtbit.shelfmark.data.model.otherReadingOn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Everything that happened on one day. */
data class DaySummary(
    val day: Long,
    val pages: Int = 0,
    val minutes: Int = 0,
    val sessions: Int = 0,
    /** Books read in on this day. */
    val bookIds: Set<Long> = emptySet(),
    /** Books finished on this day. */
    val finishedIds: Set<Long> = emptySet(),
    /** How many of the [pages] and of the [minutes] nobody logged: the rest of the books finished on this day. On which days it was read nobody knows. */
    val restPages: Int = 0,
    val restMinutes: Int = 0,
) {
    /** What the calendar colours by: pages, or minutes for a day of only listening. */
    val amount: Int get() = if (pages > 0) pages else minutes

    /** What was read on this very day, as far as it was logged. */
    val loggedPages: Int get() = pages - restPages
    val loggedMinutes: Int get() = minutes - restMinutes

    /** As [amount], of what was logged. */
    val logged: Int get() = if (loggedPages > 0) loggedPages else loggedMinutes
}

/**
 * What was read on which day, written once in a single pass over the sessions and the books. The statistics, the goals,
 * the calendar, the look back and the milestones all read from it. So they say the same, and the day of a session is not
 * worked out again for each of them.
 *
 * A finished book counts with all its pages: what was logged of them on its own days, and the rest on the day the book was
 * finished. So people who log some evenings, or only tick books off, still get page totals. What was logged of another
 * reading of the book changes nothing about that.
 */
class Diary(val books: List<Book>, sessions: List<ReadingSession>, zone: ZoneId = ZoneId.systemDefault()) {
    val byId: Map<Long, Book>

    /** The books that were finished at least once, in the order of [books]. */
    val finished: List<Book> = books.filter { it.finishedOnce }

    /** One entry per day on which something was read or finished. */
    val days: Map<Long, DaySummary>

    /** All sessions, also those whose book is not here. */
    val sessionCount: Int = sessions.size

    /** The day of every session and the hour it began at, in the order the sessions came in. */
    private val sessionDays = LongArray(sessions.size)
    private val sessionHours = IntArray(sessions.size)

    /** A day while it is being written. */
    private class Page {
        var pages = 0
        var minutes = 0
        var sessions = 0
        var restPages = 0
        var restMinutes = 0
        val books = LinkedHashSet<Long>(4)
        val finished = LinkedHashSet<Long>(2)
    }

    init {
        byId = books.associateBy { it.id }
        val open = HashMap<Long, Page>()
        // How much was logged of the books that are finished.
        val logged = HashMap<Long, Int>()
        val clock = WallClock(zone)
        sessions.forEachIndexed { i, session ->
            val second = clock.at(session.startedAt)
            val day = Math.floorDiv(second, DAY)
            sessionDays[i] = day
            sessionHours[i] = (Math.floorMod(second, DAY) / HOUR).toInt()
            // Books and sessions come from the database one after the other, so a session can be here before its book.
            val book = byId[session.bookId] ?: return@forEachIndexed
            if (book.finishedOn != null && !book.otherReadingOn(day)) logged.merge(book.id, session.covers(book), Int::plus)
            val page = open.getOrPut(day) { Page() }
            if (!book.isAudio) page.pages += session.pages
            // An audiobook's positions are minutes, so listening time is the distance covered.
            page.minutes += if (book.isAudio && session.minutes <= 0f) session.pages else session.minutes.roundToInt()
            page.sessions++
            page.books += book.id
        }
        finished.forEach { book ->
            val page = open.getOrPut(book.finishedOn ?: return@forEach) { Page() }
            val rest = book.pageCount - (logged[book.id] ?: 0)
            if (rest > 0) {
                if (book.isAudio) page.restMinutes += rest else page.restPages += rest
            }
            page.books += book.id
            page.finished += book.id
        }
        days = open.mapValues { (day, page) ->
            DaySummary(day, page.pages + page.restPages, page.minutes + page.restMinutes, page.sessions, page.books, page.finished, page.restPages, page.restMinutes)
        }
    }

    /** What came together between two days, both included: books finished, pages or minutes. */
    fun done(kind: GoalKind, from: Long, to: Long): Int = days.values.sumOf { day ->
        if (day.day !in from..to) 0 else when (kind) {
            GoalKind.BOOKS -> day.finishedIds.size
            GoalKind.PAGES -> day.pages
            GoalKind.MINUTES -> day.minutes
        }
    }

    fun year(year: Int): YearStats {
        val first = LocalDate.of(year, 1, 1)
        val span = first.toEpochDay()..first.toEpochDay() + first.lengthOfYear() - 1
        val books = IntArray(MONTHS)
        val pages = IntArray(MONTHS)
        var minutes = 0
        days.values.forEach { day ->
            if (day.day !in span) return@forEach
            val month = LocalDate.ofEpochDay(day.day).monthValue - 1
            books[month] += day.finishedIds.size
            pages[month] += day.pages
            minutes += day.minutes
        }
        return YearStats(
            year = year,
            booksFinished = books.sum(),
            pagesRead = pages.sum(),
            minutesRead = minutes,
            sessions = sessionDays.count { it in span },
            booksPerMonth = books.toList(),
            pagesPerMonth = pages.toList(),
        )
    }

    /** Goes through the sessions between two days, both included, in the order they came in: [each] gets the day and the hour they began at. */
    internal fun eachSession(from: Long, to: Long, each: (day: Long, hour: Int) -> Unit) =
        sessionDays.forEachIndexed { i, day -> if (day in from..to) each(day, sessionHours[i]) }

    private companion object {
        const val HOUR = 3_600L
        const val DAY = 24 * HOUR
        const val MONTHS = 12
    }
}

/**
 * The clock on the wall where the reader is. It is put forward and back at most a few times a year, so how far it is from
 * that of Greenwich is kept together with the time it holds for, instead of being looked up for each of a few thousand sessions.
 */
internal class WallClock(zone: ZoneId) {
    private val rules = zone.rules

    /** From this second to the one before that it is off by [offset]. Nothing is known at first. */
    private var from = 0L
    private var until = 0L
    private var offset = 0L

    /** So many seconds after the beginning of 1970 the clock on the wall says it is, at a moment in [millis]. */
    fun at(millis: Long): Long {
        val second = Math.floorDiv(millis, 1_000L)
        if (second < from || second >= until) {
            val moment = Instant.ofEpochSecond(second)
            offset = rules.getOffset(moment).totalSeconds.toLong()
            from = rules.previousTransition(moment.plusSeconds(1))?.instant?.epochSecond ?: Long.MIN_VALUE
            until = rules.nextTransition(moment)?.instant?.epochSecond ?: Long.MAX_VALUE
        }
        return second + offset
    }
}
