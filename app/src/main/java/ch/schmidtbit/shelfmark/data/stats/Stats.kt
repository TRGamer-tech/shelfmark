package ch.schmidtbit.shelfmark.data.stats

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil

data class YearStats(
    val year: Int,
    val booksFinished: Int,
    val pagesRead: Int,
    val minutesRead: Int,
    val sessions: Int,
    /** Index 0 is January. */
    val booksPerMonth: List<Int>,
    val pagesPerMonth: List<Int>,
)

data class LibraryStats(
    val totalBooks: Int,
    val read: Int,
    val reading: Int,
    val unread: Int,
    val wishlist: Int,
    val abandoned: Int,
    val averageRating: Float,
    val averageSpice: Float,
    val quotes: Int,
    val currentStreak: Int,
    val bestStreak: Int,
    val byFormat: List<Pair<BookFormat, Int>>,
    /** Index 0 counts books rated up to one star, index 4 those above four. */
    val byRating: List<Int>,
    val topAuthors: List<Pair<String, Int>>,
    val topGenres: List<Pair<String, Int>>,
    /** Pages read per weekday, Monday first. */
    val pagesByWeekday: List<Int>,
    val thisYear: YearStats,
    val lastYear: YearStats,
)

/** Counts names that stand in texts such as "Jane Austen, Mary Shelley". */
internal class Names {
    private val counts = HashMap<String, Int>()

    fun add(list: String) {
        var from = 0
        while (from < list.length) {
            val comma = list.indexOf(',', from)
            val to = if (comma < 0) list.length else comma
            val name = list.substring(from, to).trim()
            if (name.isNotEmpty()) counts[name] = (counts[name] ?: 0) + 1
            from = to + 1
        }
    }

    /** The names that came most often, in the order of the alphabet where two came equally often. */
    fun top(most: Int): List<Pair<String, Int>> = counts.toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(most)
}

object StatsCalculator {
    private const val STARS = 5

    /** Monday is 0. The first day of 1970 was a Thursday. */
    internal fun weekdayOf(day: Long): Int = Math.floorMod(day + 3, 7L).toInt()

    fun compute(books: List<Book>, sessions: List<ReadingSession>, quoteCount: Int, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): LibraryStats =
        compute(Diary(books, sessions, zone), quoteCount, today)

    fun compute(diary: Diary, quoteCount: Int, today: LocalDate): LibraryStats {
        val books = diary.books
        val byStatus = IntArray(ReadingStatus.entries.size)
        val byFormat = LinkedHashMap<BookFormat, Int>()
        val byRating = IntArray(STARS)
        val genres = Names()
        var stars = 0.0
        var rated = 0
        var chillies = 0.0
        var spiced = 0
        books.forEach { book ->
            byStatus[book.status.ordinal]++
            if (book.format != BookFormat.UNKNOWN) byFormat[book.format] = (byFormat[book.format] ?: 0) + 1
            if (book.rating > 0f) {
                rated++
                stars += book.rating
                if (book.rating <= STARS) byRating[ceil(book.rating).toInt() - 1]++
            }
            if (book.spice > 0) {
                spiced++
                chillies += book.spice
            }
            genres.add(book.genres)
        }
        val authors = Names().apply { diary.finished.forEach { add(it.authors) } }
        val pagesByWeekday = IntArray(7)
        diary.days.values.forEach { pagesByWeekday[weekdayOf(it.day)] += it.pages }
        val (current, best) = streaks(diary.days.keys, today.toEpochDay())
        return LibraryStats(
            totalBooks = books.size,
            read = byStatus[ReadingStatus.READ.ordinal],
            reading = byStatus[ReadingStatus.READING.ordinal],
            unread = byStatus[ReadingStatus.NONE.ordinal],
            wishlist = byStatus[ReadingStatus.WISHLIST.ordinal],
            abandoned = byStatus[ReadingStatus.ABANDONED.ordinal],
            averageRating = if (rated == 0) 0f else (stars / rated).toFloat(),
            averageSpice = if (spiced == 0) 0f else (chillies / spiced).toFloat(),
            quotes = quoteCount,
            currentStreak = current,
            bestStreak = best,
            byFormat = byFormat.toList().sortedByDescending { it.second },
            byRating = byRating.toList(),
            topAuthors = authors.top(5),
            topGenres = genres.top(6),
            pagesByWeekday = pagesByWeekday.toList(),
            thisYear = diary.year(today.year),
            lastYear = diary.year(today.year - 1),
        )
    }

    /**
     * Current and best run of consecutive reading days. The current streak still counts
     * when today has no reading yet, it only breaks once a whole day was missed.
     */
    fun streaks(days: Set<Long>, today: Long): Pair<Int, Int> {
        if (days.isEmpty()) return 0 to 0
        val sorted = days.toLongArray().apply { sort() }
        var best = 1
        var run = 1
        for (i in 1 until sorted.size) {
            run = if (sorted[i] == sorted[i - 1] + 1) run + 1 else 1
            best = maxOf(best, run)
        }
        var current = 0
        var day = if (today in days) today else today - 1
        while (day in days) {
            current++
            day--
        }
        return current to best
    }
}

data class GoalProgress(
    val goal: Goal,
    /** The period that counts right now, as epoch days. */
    val start: Long,
    val end: Long,
    val done: Int,
    /** The days there still are to read on, today among them. Before the first day they are all still to come. */
    val daysLeft: Int,
    /** Share of the period that is over, 0 to 1. */
    val timeFraction: Float,
    /** False while the first day is still to come: then nobody can be ahead or behind. */
    val begun: Boolean = true,
) {
    val fraction: Float get() = if (goal.target <= 0) 0f else (done.toFloat() / goal.target).coerceIn(0f, 1f)
    val reached: Boolean get() = done >= goal.target
    val ahead: Boolean get() = fraction >= timeFraction
    val remaining: Int get() = (goal.target - done).coerceAtLeast(0)

    /** How much per remaining day is needed to get there, or null when the period is over. */
    val perDay: Float? get() = if (reached || daysLeft <= 0) null else remaining.toFloat() / daysLeft
}

object GoalMath {
    /** The current period of a goal: its own dates, or the running day, week, month or year. */
    fun window(goal: Goal, today: LocalDate): Pair<Long, Long> = when (goal.repeat) {
        GoalRepeat.ONCE -> goal.startDay to goal.endDay
        GoalRepeat.DAILY -> today.toEpochDay() to today.toEpochDay()
        GoalRepeat.WEEKLY -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay() to
            today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).toEpochDay()
        GoalRepeat.MONTHLY -> today.withDayOfMonth(1).toEpochDay() to today.with(TemporalAdjusters.lastDayOfMonth()).toEpochDay()
        GoalRepeat.YEARLY -> today.withDayOfYear(1).toEpochDay() to today.with(TemporalAdjusters.lastDayOfYear()).toEpochDay()
    }

    fun progress(goal: Goal, books: List<Book>, sessions: List<ReadingSession>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): GoalProgress =
        progress(goal, Diary(books, sessions, zone), today)

    fun progress(goal: Goal, diary: Diary, today: LocalDate): GoalProgress {
        val (start, end) = window(goal, today)
        val now = today.toEpochDay()
        val total = (end - start + 1).coerceAtLeast(1)
        return GoalProgress(
            goal = goal,
            start = start,
            end = end,
            done = diary.done(goal.kind, start, end),
            // Today still counts as a day to read on.
            daysLeft = (end - maxOf(now, start) + 1).coerceAtLeast(0).toInt(),
            // And it is not over yet: on the morning of the first day nobody is behind.
            timeFraction = (now - start).coerceIn(0, total).toFloat() / total,
            begun = now >= start,
        )
    }
}
