package ch.schmidtbit.shelfmark.ui.lists

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import kotlin.math.ceil

// The lists are drawers of a card catalogue (tools/render/reference/PAGES.md, "Lists"). Which drawer is
// where, which of the pictures of a row it is on and what stands in the box on top is worked out here. The
// website counts the same, and both are held against tools/render/reference/furniture-cases.json.

/** The drawers of the library itself, two in a row. What is being read stands in the box on top. */
internal val LibraryDrawers = listOf(ReadingStatus.NONE, ReadingStatus.READ, ReadingStatus.WISHLIST, ReadingStatus.ABANDONED)

/** So many drawers a row holds, and so many rows the library's own take. */
internal const val DRAWERS_IN_A_ROW = 2
internal const val LIBRARY_ROWS = 2

/** So many books being read have a tab of their own in the box. */
internal const val TABS_MOST = 3

/** The pictures of the rows that follow another one, whose cups throw their shadow on them. */
private val FollowingRows = intArrayOf(1, 3, 4, 5)

/**
 * Which picture of two drawers a [row] of the catalogue is, counted from the crown. The first row has the shadow
 * of the crown over it (0) and the first one below the strip that of nothing (2). The others take turns.
 */
internal fun rowPiece(row: Int): Int = when (row) {
    0 -> 0
    LIBRARY_ROWS -> 2
    else -> FollowingRows[(row - if (row < LIBRARY_ROWS) 1 else 2) % FollowingRows.size]
}

/**
 * How many rows there are below the strip: enough for [own] lists, and as many more with blank drawers as it takes
 * to fill the [room] that is left on the screen, when a row is [high].
 */
internal fun ownRows(own: Int, room: Float, high: Float): Int =
    maxOf(ceil(own / DRAWERS_IN_A_ROW.toFloat()).toInt(), ceil(room / high).toInt(), 1)

/** The books in the box, the one the reader had in hand last on the card in front. It is the one the shelf goes on with, too. */
internal fun inTheBox(books: List<Book>): List<Book> =
    books.filter { it.status == ReadingStatus.READING }.sortedByDescending { it.updatedAt }.take(TABS_MOST)
