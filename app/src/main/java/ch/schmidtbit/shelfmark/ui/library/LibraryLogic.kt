package ch.schmidtbit.shelfmark.ui.library

import androidx.compose.ui.state.ToggleableState
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.util.Isbn
import ch.schmidtbit.shelfmark.util.SortKeys
import java.text.Normalizer

/** Which slice of the library is on screen. */
sealed interface LibraryFilter {
    data object All : LibraryFilter
    data class Status(val status: ReadingStatus) : LibraryFilter
    data class OnShelf(val shelfId: Long) : LibraryFilter
    /** My books that are currently with someone else. */
    data object LentOut : LibraryFilter
    /** Books I have on loan from someone. */
    data object Borrowed : LibraryFilter
}

/** A shelf that can be decorated, with its [name] and how many [books] stand on it. */
data class DecoratedShelf(val key: String, val name: String, val books: Int)

/** What is shown as a word: on the card of the shelf, and to find it again after Android has ended the app in the background. For a shelf it is the key of that shelf. */
internal val LibraryFilter.key: String
    get() = when (this) {
        LibraryFilter.All -> "ALL"
        is LibraryFilter.Status -> status.name
        is LibraryFilter.OnShelf -> listKey(shelfId)
        LibraryFilter.LentOut -> "LENT"
        LibraryFilter.Borrowed -> "BORROWED"
    }

/** The other way round. A word nobody knows is everything. */
internal fun filterOf(key: String?): LibraryFilter =
    listOf(LibraryFilter.LentOut, LibraryFilter.Borrowed).firstOrNull { it.key == key }
        ?: key?.let(::listIdOf)?.let { LibraryFilter.OnShelf(it) }
        ?: ReadingStatus.entries.firstOrNull { it.name == key }?.let { LibraryFilter.Status(it) }
        ?: LibraryFilter.All

/** The key of the shelf of a list of one's own, as its ornaments know it. */
internal fun listKey(shelfId: Long): String = LIST + shelfId

/** The list of one's own whose shelf has this [key], or null for any other shelf. */
internal fun listIdOf(key: String): Long? = if (key.startsWith(LIST)) key.removePrefix(LIST).toLongOrNull() else null

private const val LIST = "list_"

/** All shelves that can be decorated, from the top of the bookcase to its foot, [names] being those of the built-in ones. */
internal fun LibraryState.toDecorate(names: Map<ReadingStatus, String>): List<DecoratedShelf> {
    val here = all.mapTo(HashSet()) { it.id }
    return StatusOrder.mapNotNull { status -> count(status).takeIf { it > 0 }?.let { DecoratedShelf(status.name, names.getValue(status), it) } } +
        shelves.map { shelf -> DecoratedShelf(listKey(shelf.id), shelf.name, links.count { it.shelfId == shelf.id && it.bookId in here }) }
}

/** Whether the shelf with this [key] is on the screen, among all of them or by itself. */
internal fun LibraryState.shows(key: String): Boolean = query.isBlank() && (filter == LibraryFilter.All || filter == filterOf(key))

/** The chosen books that are still in the library. One that is gone meanwhile, deleted on another device say, is not chosen any more. */
internal fun LibraryState.chosenBooks(chosen: Set<Long>): List<Book> = all.filter { it.id in chosen }

/** What all of these books have in common, or null where they differ. */
internal fun <T : Any> List<Book>.shared(of: (Book) -> T): T? = mapTo(HashSet(), of).singleOrNull()

/** Whether all of the [books] are on the list [shelfId] of the reader's own, only some of them, or none. */
internal fun LibraryState.onList(shelfId: Long, books: List<Book>): ToggleableState {
    val members = links.filter { it.shelfId == shelfId }.mapTo(HashSet()) { it.bookId }
    return when (books.count { it.id in members }) {
        0 -> ToggleableState.Off
        books.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
}

/**
 * What a tap makes of the box of a list that is [now] so and was [before] so. A half box gets all of
 * the books, then none of them, and then it is half again and changes nothing.
 */
internal fun nextTick(before: ToggleableState, now: ToggleableState): ToggleableState = when {
    now == ToggleableState.On -> ToggleableState.Off
    now == ToggleableState.Off && before == ToggleableState.Indeterminate -> ToggleableState.Indeterminate
    else -> ToggleableState.On
}

object LibraryLogic {
    fun matches(book: Book, filter: LibraryFilter, shelfMembers: Set<Long>): Boolean = when (filter) {
        LibraryFilter.All -> true
        is LibraryFilter.Status -> book.status == filter.status
        is LibraryFilter.OnShelf -> book.id in shelfMembers
        LibraryFilter.LentOut -> book.lentTo.isNotBlank()
        LibraryFilter.Borrowed -> book.ownership == Ownership.BORROWED
    }
}

/**
 * Puts the books of the library in order, over and over while it is open. What a book is sorted by (see [SortKeys]) and the words it is found by are worked out
 * once, and again only when the book has changed. One that has not changed also stays the very same object, though it was read anew: whoever compares two lists of
 * them is done at once.
 */
internal class BookOrder {
    /** A book with what is known of it. */
    class Known(val book: Book) {
        val title by lazy(LazyThreadSafetyMode.PUBLICATION) { SortKeys.ofTitle(book.title) }
        val author by lazy(LazyThreadSafetyMode.PUBLICATION) { SortKeys.ofAuthor(book.authors) }

        /** Each on a line of its own, so that nothing is found from the end of one into the next. */
        val words = soughtFor("${book.title}\n${book.subtitle}\n${book.authors}\n${book.isbn}")
    }

    /** All books as they were read, and what the shelf takes of them. */
    class Sorted(val all: List<Book>, private val inOrder: List<Known>) {
        /** The books that [filter] and the words of [query] let through, in the order they stand in. */
        fun pick(links: List<BookShelf>, filter: LibraryFilter, query: String): List<Book> {
            val words = soughtFor(query).split(' ').filter { it.isNotBlank() }
            // A whole ISBN finds its book with its hyphens and in the old form of ten digits as well.
            val isbn = if (NUMBER.matches(query)) Isbn.to13(query) else null
            val members = if (filter is LibraryFilter.OnShelf) links.filter { it.shelfId == filter.shelfId }.mapTo(HashSet()) { it.bookId } else emptySet()
            return inOrder.mapNotNull { known -> known.book.takeIf { LibraryLogic.matches(it, filter, members) && if (isbn != null) it.isbn == isbn else words.all { word -> word in known.words } } }
        }
    }

    private var known = emptyMap<Long, Known>()

    private companion object {
        private val MARKS = Regex("\\p{M}+")

        /** Nothing but a number, as it is printed on a book or typed from it. */
        private val NUMBER = Regex("[0-9Xx\\s-]+")

        /**
         * A text as it is compared with what is looked for: in small letters and without the marks above and below them, so that "marquez" finds "García Márquez".
         * Catalogues write a letter with its mark as one sign or as two, which comes to the same here. The website searches like that, too.
         */
        fun soughtFor(text: String): String {
            val small = text.lowercase()
            return if (small.all { it.code < 128 }) small else Normalizer.normalize(small, Normalizer.Form.NFD).replace(MARKS, "")
        }
    }

    fun sort(books: List<Book>, order: SortOrder): Sorted {
        val now = books.map { book -> known[book.id]?.takeIf { it.book == book } ?: Known(book) }
        known = now.associateBy { it.book.id }
        val sorted = when (order) {
            SortOrder.ADDED -> now.sortedWith(compareByDescending<Known> { it.book.addedAt }.thenByDescending { it.book.id })
            SortOrder.TITLE -> now.sortedBy { it.title }
            SortOrder.AUTHOR -> now.sortedWith(compareBy<Known> { it.author }.thenBy { it.title })
            SortOrder.RATING -> now.sortedWith(compareByDescending<Known> { it.book.rating }.thenBy { it.title })
        }
        return Sorted(now.map { it.book }, sorted)
    }
}
