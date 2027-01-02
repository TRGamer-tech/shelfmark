package ch.schmidtbit.shelfmark.ui.stats

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.finishedOnce
import ch.schmidtbit.shelfmark.ui.components.SpineLook
import ch.schmidtbit.shelfmark.ui.components.SpineStyle
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.spineLook
import ch.schmidtbit.shelfmark.ui.components.spineStyleOf
import ch.schmidtbit.shelfmark.ui.paper.Chance
import java.time.LocalDate

// The books of a year lie in the case of the statistics, every one of them on the board of the month it
// was finished in (tools/render/reference/PAGES.md, "Statistics"). Which books lie where, which picture
// each of them is and how a pile that is too high is pressed together is worked out here. The website
// counts the same, and both are held against tools/render/reference/furniture-cases.json.

/** So many books of a month are drawn at the most, the ones finished first. A tag of paper says how many more there are. */
internal const val PILE_MOST = 14

/** A pile is at most this high, in dp. */
internal const val PILE_HIGH_DP = 92f

/** Nobody puts books down exactly on top of each other: one lies up to this far to the left or to the right, in dp. */
internal const val PILE_ASKEW_DP = 2.2f

/** So many pictures of a lying book there are in cloth, from thin to thick, and as many again in leather. */
internal const val LYING_SIZES = 6

/**
 * The books finished in [year] by month, January first, and in every month the one finished first at the
 * beginning. They are the books the statistics count (see StatsCalculator), so that as many lie in the case
 * as the ledger below it says.
 */
internal fun finishedByMonth(books: List<Book>, year: Int): List<List<Book>> {
    val months = List(12) { ArrayList<Book>() }
    val first = LocalDate.of(year, 1, 1)
    val last = first.withDayOfYear(first.lengthOfYear())
    books.filter { it.finishedOn != null && it.finishedOnce && it.finishedOn in first.toEpochDay()..last.toEpochDay() }
        // Two that were finished on the same day lie the same way round on every device.
        .sortedWith(compareBy<Book> { it.finishedOn }.thenBy { it.id })
        .forEach { months[LocalDate.ofEpochDay(it.finishedOn!!).monthValue - 1] += it }
    return months
}

/** From so many pages on a lying book is the next thicker one. */
private val ThickerFrom = intArrayOf(150, 250, 400, 550, 750)

/** A book nobody knows the pages of is as thick as most novels. */
private const val THICK_UNKNOWN = 2

/**
 * Which picture of a lying book is that of one with this [title] and so many [pages]: 0 to 5 are bound in
 * cloth, 6 to 11 in leather, each from thin to thick. Lying down, a paperback and a jacket pass for cloth.
 */
internal fun lyingPiece(title: String, pages: Int): Int {
    val thick = if (pages <= 0) THICK_UNKNOWN else ThickerFrom.count { pages >= it }
    return if (spineStyleOf(title) == SpineStyle.LEATHER) LYING_SIZES + thick else thick
}

/**
 * How far to the side the book with this [id] lies, in dp: always the same. It is the second number of its
 * chance that counts: the first one is close to nought for every short id, and then all the books of a small
 * library would lie just as far to the left.
 */
internal fun askew(id: Long): Float {
    val chance = Chance(id.toString())
    chance.next()
    return (2 * chance.next() - 1) * PILE_ASKEW_DP
}

/**
 * A book in a pile. [piece] is its picture and [look] how that is coloured and what ink its title has, which
 * is how its spine looks on the shelf. It lies [aside] of the middle of its pile, its foot is [foot] above the
 * board and its spine [high], all in dp.
 */
internal data class LyingBook(val book: Book, val piece: Int, val look: SpineLook, val aside: Float, val foot: Float, val high: Float)

/** The pile of a month: all its [books], those that are drawn, from the board up, and how much of its height every one of them keeps. */
internal class MonthPile(val books: List<Book>, val lying: List<LyingBook>, val pressed: Float) {
    /** So many books are not drawn. */
    val more: Int get() = books.size - lying.size

    /** How high the pile is, in dp. */
    val high: Float get() = lying.lastOrNull()?.let { it.foot + it.high } ?: 0f
}

/**
 * Lays the [books] of a month on each other, the first of them on the board. [thick] says how thick the spine
 * of a picture is, in dp. A pile that would be higher than [PILE_HIGH_DP] is pressed together: every book of it
 * gets flatter by the same share, so that all their titles can still be seen.
 */
internal fun pileOf(books: List<Book>, thick: (piece: Int) -> Float): MonthPile {
    val pieces = books.take(PILE_MOST).map { lyingPiece(it.title, it.pageCount) }
    val natural = pieces.sumOf { thick(it).toDouble() }.toFloat()
    val pressed = if (natural > PILE_HIGH_DP) PILE_HIGH_DP / natural else 1f
    var foot = 0f
    val lying = pieces.mapIndexed { i, piece ->
        val book = books[i]
        val high = thick(piece) * pressed
        LyingBook(book, piece, spineLook(bookColor(book.title), spineStyleOf(book.title)), askew(book.id), foot, high).also { foot += high }
    }
    return MonthPile(books, lying, pressed)
}

/** The title of a lying book, bold Playfair in the middle of its spine: it takes up so much of its length at the most ... */
private const val TITLE_ROOM = 0.61f

/** ... and is set in letters of so much of its thickness, but no larger than this, in dp. */
private const val TITLE_HIGH = 0.554f
private const val TITLE_MOST_DP = 7.3f

/** A title that does not fit in letters of this size is cut short. */
private const val TITLE_LEAST_DP = 3.4f

/** On a book too thick for that its letters are drawn taller, as on the backs of old folios: so much of the thickness, whatever their size. */
private const val TITLE_TALL = 0.497f

/** The words on a lying book, how large they are set, in dp, and how much taller than wide they are drawn. */
internal data class LyingTitle(val text: String, val size: Float, val stretch: Float)

/** Sets the [title] of a book whose spine is [thick] and [long], in dp. [measure] says how wide words are in letters of a size. */
internal fun lyingTitle(title: String, thick: Float, long: Float, measure: (text: String, size: Float) -> Float): LyingTitle {
    val room = long * TITLE_ROOM
    val wanted = minOf(TITLE_MOST_DP, thick * TITLE_HIGH)
    // In a pile that is pressed flat the letters are smaller than the least there is anywhere else.
    val least = minOf(TITLE_LEAST_DP, wanted)
    val size = minOf(wanted, room / measure(title, 1f)).coerceAtLeast(least)
    val text = if (measure(title, size) <= room + 0.01f) title else shortened(title) { measure(it, size) <= room }
    return LyingTitle(text, size, thick * TITLE_TALL / wanted)
}

/** As much of the beginning of [text] with an ellipsis as [fits]. */
private fun shortened(text: String, fits: (String) -> Boolean): String {
    fun cut(end: Int) = text.substring(0, if (end > 0 && text[end - 1].isHighSurrogate()) end - 1 else end).trimEnd() + "\u2026"
    var end = text.length
    while (end > 1 && !fits(cut(end))) end--
    return cut(end)
}
