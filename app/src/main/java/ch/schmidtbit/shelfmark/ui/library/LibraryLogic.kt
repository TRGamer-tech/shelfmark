package ch.schmidtbit.shelfmark.ui.library

import androidx.compose.ui.state.ToggleableState
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.repo.SortOrder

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

/** The filter that shows the shelf with this [key] by itself. */
private fun filterOf(key: String): LibraryFilter =
    listIdOf(key)?.let { LibraryFilter.OnShelf(it) } ?: LibraryFilter.Status(ReadingStatus.valueOf(key))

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

    fun matchesQuery(book: Book, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return q.split(' ').filter { it.isNotBlank() }.all { word ->
            book.title.contains(word, ignoreCase = true) ||
                book.subtitle.contains(word, ignoreCase = true) ||
                book.authors.contains(word, ignoreCase = true) ||
                book.isbn.contains(word)
        }
    }

    fun sort(books: List<Book>, order: SortOrder): List<Book> = when (order) {
        SortOrder.ADDED -> books.sortedWith(compareByDescending<Book> { it.addedAt }.thenByDescending { it.id })
        SortOrder.TITLE -> books.sortedBy { sortKey(it.title) }
        SortOrder.AUTHOR -> books.sortedWith(compareBy<Book> { authorKey(it.authors) }.thenBy { sortKey(it.title) })
        SortOrder.RATING -> books.sortedWith(compareByDescending<Book> { it.rating }.thenBy { sortKey(it.title) })
    }

    fun apply(books: List<Book>, links: List<BookShelf>, filter: LibraryFilter, query: String, order: SortOrder): List<Book> {
        val members = if (filter is LibraryFilter.OnShelf) links.filter { it.shelfId == filter.shelfId }.map { it.bookId }.toSet() else emptySet()
        return sort(books.filter { matches(it, filter, members) && matchesQuery(it, query) }, order)
    }

    /** Leading articles are ignored when sorting, in English and German. */
    internal fun sortKey(title: String): String {
        val lower = title.trim().lowercase()
        val article = listOf("the ", "a ", "an ", "der ", "die ", "das ", "ein ", "eine ").firstOrNull { lower.startsWith(it) }
        return if (article != null) lower.removePrefix(article) else lower
    }

    /** Sorts by surname: "Frank Herbert" files under H. */
    internal fun authorKey(authors: String): String {
        val first = authors.substringBefore(',').trim()
        if (first.isEmpty()) return "￿"
        return (first.substringAfterLast(' ') + " " + first).lowercase()
    }
}
