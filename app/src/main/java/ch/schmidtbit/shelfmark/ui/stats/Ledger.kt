package ch.schmidtbit.shelfmark.ui.stats

import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.stats.GoalProgress
import ch.schmidtbit.shelfmark.data.stats.LibraryStats
import ch.schmidtbit.shelfmark.data.stats.StatsCalculator
import java.time.LocalDate

// The ledger of the year (tools/render/reference/PAGES.md, "Statistics"): this year and last year beside
// each other, written by hand, and the goals below. What stands in it is worked out here. The website
// counts the same, and both are held against tools/render/reference/furniture-cases.json.

/** The lines of the ledger in the order they are written. */
internal enum class LedgerLine { BOOKS, PAGES, TIME, STREAK, RECORD, SESSIONS }

/** A line of the ledger: what it is [now], this year, and what it was the year [before]. Null where there was nothing then, that place stays empty. */
internal data class LedgerEntry(val line: LedgerLine, val now: Int, val before: Int?)

/**
 * The lines of the ledger. The first four are always there. The streak is the one that is running, and beside it
 * stands the longest one of last year. The longest there ever was gets a line of its own while it is longer
 * than the one that is running, and so do the sessions of readers who log any. [days] are all days somebody read on.
 */
internal fun ledgerOf(stats: LibraryStats, days: Set<Long>): List<LedgerEntry> {
    val now = stats.thisYear
    val before = stats.lastYear
    val first = LocalDate.of(before.year, 1, 1).toEpochDay()
    val last = LocalDate.of(before.year, 12, 31).toEpochDay()
    val streakBefore = StatsCalculator.streaks(days.filterTo(HashSet()) { it in first..last }, last).second
    fun entry(line: LedgerLine, now: Int, before: Int = 0) = LedgerEntry(line, now, before.takeIf { it > 0 })
    return listOfNotNull(
        entry(LedgerLine.BOOKS, now.booksFinished, before.booksFinished),
        entry(LedgerLine.PAGES, now.pagesRead, before.pagesRead),
        entry(LedgerLine.TIME, now.minutesRead, before.minutesRead),
        entry(LedgerLine.STREAK, stats.currentStreak, streakBefore),
        entry(LedgerLine.RECORD, stats.bestStreak).takeIf { stats.bestStreak > stats.currentStreak },
        entry(LedgerLine.SESSIONS, now.sessions, before.sessions).takeIf { now.sessions > 0 || before.sessions > 0 },
    )
}

/** From so many hours on the ledger leaves out the minutes. */
private const val WHOLE_HOURS_FROM = 10

/** So many [minutes] as hours and the minutes left over. Those are null where they no longer matter, from ten hours on. */
internal fun hoursOf(minutes: Int): Pair<Int, Int?> = (minutes / 60).let { hours -> hours to if (hours >= WHOLE_HOURS_FROM) null else minutes % 60 }

/** Strokes are counted up to here at the most. More than that is a number, and a goal beyond it a bar of pages. */
internal const val TALLY_MOST = 30

/** How far a goal is, the way somebody would write it down: a stroke for each, the number alone, or the pages of a book as a bar. */
internal enum class GoalMarks { STROKES, NUMBER, BAR }

internal val GoalProgress.marks: GoalMarks
    get() = when {
        goal.target > TALLY_MOST -> GoalMarks.BAR
        done in 1..TALLY_MOST -> GoalMarks.STROKES
        // None yet, or far beyond the goal.
        else -> GoalMarks.NUMBER
    }

/** So few books are left that the ledger says it ("One to go!"). Null for every other goal, and for one whose time is over: that is not cheered on. */
internal val GoalProgress.toGo: Int? get() = remaining.takeIf { goal.kind == GoalKind.BOOKS && daysLeft > 0 && it in 1..3 }

/** A number as it stands in the ledger and on the seals: from five digits on with a gap between the thousands, "8730" and "10 000". */
internal fun spaced(number: Int): String {
    val digits = number.toString()
    return if (digits.length < 5) digits else digits.reversed().chunked(3).joinToString("\u00A0").reversed()
}
