package ch.schmidtbit.shelfmark.ui.stats

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.stats.DaySummary
import java.time.LocalDate
import java.time.YearMonth

// The calendar is a printer's type case with a compartment for every day (tools/render/reference/PAGES.md,
// "Calendar"). Which day has which compartment, how bright it is lit, and the year as holes in the board
// below. The website counts the same, and both are held against tools/render/reference/furniture-cases.json.

/** The days of [month] in rows of a week, Monday first, by their number. Null where a compartment belongs to no day of this month. */
internal fun weeksOf(month: YearMonth): List<List<Int?>> {
    val lead = month.atDay(1).dayOfWeek.value - 1
    return (0 until lead + month.lengthOfMonth()).chunked(7).map { week ->
        List(7) { column -> week.getOrNull(column)?.let { it - lead + 1 }?.takeIf { it >= 1 } }
    }
}

/** The light in the compartment of a day with the least of reading, and how much is added to that on the best day of a month. */
private const val GLOW_LEAST = 0.45f
private const val GLOW_MORE = 0.40f

/** How much light is in the compartment of a day somebody read this [amount] on, from 0 to 1, when the best day of the month had [most]. */
internal fun glowOf(amount: Int, most: Int): Float =
    GLOW_LEAST + GLOW_MORE * if (most > 0) (amount.toFloat() / most).coerceIn(0f, 1f) else 0f

/** What a month came to, and the amount of its best day, by which the others are lit. */
internal data class MonthSum(val pages: Int, val minutes: Int, val finished: Int, val most: Int)

internal fun sumOf(month: YearMonth, days: Map<Long, DaySummary>): MonthSum {
    val read = (1..month.lengthOfMonth()).mapNotNull { days[month.atDay(it).toEpochDay()] }
    return MonthSum(
        pages = read.sumOf { it.pages },
        minutes = read.sumOf { it.minutes },
        finished = read.flatMap { it.finishedIds }.distinct().size,
        most = read.maxOfOrNull { it.amount } ?: 0,
    )
}

/** The books of a day that are still there, in the order they stand: the first in front, a second one looks out behind it. */
internal fun DaySummary.standing(books: Map<Long, Book>): List<Book> = bookIds.mapNotNull { books[it] }

/** How strongly light comes through the hole of a day: 0 not at all, then in quarters of the best day of the year, from 1 up to a quarter of it to 4 above three quarters. */
internal fun strengthOf(amount: Int, most: Int): Int = when {
    amount <= 0 -> 0
    amount * 4L <= most -> 1
    amount * 2L <= most -> 2
    amount * 4L <= most * 3L -> 3
    else -> 4
}

/**
 * A [year] as holes in a board, one for every day, a column for every week and Monday at the top. Its first
 * day is [lead] holes down in the first column. [strengths] says for every day how strongly it is lit.
 */
internal class YearHoles(val year: Int, val lead: Int, val strengths: List<Int>) {
    /** The days on which something was read. */
    val readingDays: Int get() = strengths.count { it > 0 }

    /** So many columns the year takes: 53, and 54 for a leap year that begins on a Sunday. */
    val weeks: Int get() = (lead + strengths.size + 6) / 7

    /** The column of a day of the year, counted from 0, and how far down it is. */
    fun column(day: Int): Int = (lead + day) / 7
    fun row(day: Int): Int = (lead + day) % 7
}

internal fun holesOf(year: Int, days: Map<Long, DaySummary>): YearHoles {
    val start = LocalDate.of(year, 1, 1)
    val amounts = List(start.lengthOfYear()) { days[start.toEpochDay() + it]?.amount ?: 0 }
    val most = amounts.max()
    return YearHoles(year, start.dayOfWeek.value - 1, amounts.map { strengthOf(it, most) })
}
