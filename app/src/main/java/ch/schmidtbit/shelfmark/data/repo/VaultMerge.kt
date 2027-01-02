package ch.schmidtbit.shelfmark.data.repo

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.data.share.VaultPrefs

/**
 * Brings together two versions of a library that both changed since they were last the
 * same: the one on this phone and the one on the server (changed on the website or on
 * another phone). [base] is what both started from.
 *
 * Each book, list, quote and so on is looked at by itself:
 *  - changed on one side only: that change counts,
 *  - new on one side: it is kept,
 *  - deleted on one side and untouched on the other: it is gone,
 *  - deleted on one side but changed on the other: it stays, a change is worth more than a deletion,
 *  - changed on both sides: a book keeps what either of them changed, and only where both changed the
 *    same thing the later change counts (see [both]). For everything else it is the server.
 *
 * A book counts as changed as well when something was added to it or changed in it: three quotes
 * photographed on the way are worth more than a deletion somewhere else.
 *
 * What belongs to a book (its quotes, notes, sessions, purchases and places on lists) goes
 * where the book goes. A side that deleted the book lost them along with it, without
 * anybody deciding about them one by one: when the book stays after all, because the other
 * side changed it, they stay as that other side has them. Gone is only what was deleted
 * where the book still stood.
 *
 * A place on a list is this book on this list, whichever way the book stands there
 * ([BookShelf.faceOut]). Whoever turned it since decides how it stands, the server when both
 * did. But turning is no word on whether it belongs there: a book that one side took off a list
 * stays off, though the other side turned it meanwhile. (Turning it on the shelf of its status
 * writes to its places on lists as well, without the reader having them in mind.)
 */
object VaultMerge {
    fun merge(base: BackupPayload?, local: BackupPayload, remote: BackupPayload): BackupPayload {
        val touched = if (base == null) emptySet() else added(base, local) + added(base, remote)
        val books = three(base?.books, local.books, remote.books, { it.id }, untouched = { was, now -> was == now && now.id !in touched }, both = ::both)
        val shelves = three(base?.shelves, local.shelves, remote.shelves, { it.id })
        val bookIds = books.mapTo(HashSet()) { it.id }
        val shelfIds = shelves.mapTo(HashSet()) { it.id }
        val booksHere = local.books.mapTo(HashSet()) { it.id }
        val booksThere = remote.books.mapTo(HashSet()) { it.id }
        val shelvesHere = local.shelves.mapTo(HashSet()) { it.id }
        val shelvesThere = remote.shelves.mapTo(HashSet()) { it.id }
        fun listOf(key: String): Long? = key.takeIf { it.startsWith("list_") }?.removePrefix("list_")?.toLongOrNull()
        return remote.copy(
            exportedAt = maxOf(local.exportedAt, remote.exportedAt),
            books = books.sortedBy(Book::id),
            shelves = shelves.sortedBy { it.id },
            // Whatever belonged to a book or a list that is gone goes with it.
            links = owned(base?.links, local.links, remote.links, { it.bookId to it.shelfId },
                { it.bookId in booksHere && it.shelfId in shelvesHere }, { it.bookId in booksThere && it.shelfId in shelvesThere }, untouched = { _, _ -> true })
                .filter { it.bookId in bookIds && it.shelfId in shelfIds }.sortedWith(compareBy({ it.bookId }, { it.shelfId })),
            quotes = owned(base?.quotes, local.quotes, remote.quotes, { it.id }, { it.bookId in booksHere }, { it.bookId in booksThere })
                .filter { it.bookId in bookIds }.sortedBy { it.id },
            sessions = owned(base?.sessions, local.sessions, remote.sessions, { it.id }, { it.bookId in booksHere }, { it.bookId in booksThere })
                .filter { it.bookId in bookIds }.sortedBy { it.id },
            notes = owned(base?.notes, local.notes, remote.notes, { it.id }, { it.bookId in booksHere }, { it.bookId in booksThere })
                .filter { it.bookId in bookIds }.sortedBy { it.id },
            goals = three(base?.goals, local.goals, remote.goals, { it.id }).sortedBy { it.id },
            purchases = owned(base?.purchases, local.purchases, remote.purchases, { it.id }, { it.bookId in booksHere }, { it.bookId in booksThere })
                .filter { it.bookId in bookIds }.sortedBy { it.id },
            // What decorates a list of the reader's own belongs to that list in the same way.
            ornaments = owned(base?.ornaments, local.ornaments, remote.ornaments, { it.id },
                { o -> listOf(o.shelfKey)?.let { it in shelvesHere } ?: true }, { o -> listOf(o.shelfKey)?.let { it in shelvesThere } ?: true })
                .filter { o -> !o.shelfKey.startsWith("list_") || listOf(o.shelfKey) in shelfIds }.sortedBy { it.id },
            prefs = prefs(base?.prefs, local.prefs, remote.prefs),
        )
    }

    /** The books that [now] has something of that [base] did not have like that: a quote, a note, a session, a purchase, a place on a list. */
    private fun added(base: BackupPayload, now: BackupPayload): Set<Long> {
        val books = HashSet<Long>()
        fun <T> of(before: List<T>, after: List<T>, book: (T) -> Long) {
            val known = before.toHashSet()
            after.filter { it !in known }.mapTo(books, book)
        }
        of(base.quotes, now.quotes) { it.bookId }
        of(base.notes, now.notes) { it.bookId }
        of(base.sessions, now.sessions) { it.bookId }
        of(base.purchases, now.purchases) { it.bookId }
        // Which way it stands there is no matter.
        of(base.links.map { it.bookId to it.shelfId }, now.links.map { it.bookId to it.shelfId }) { it.first }
        return books
    }

    /**
     * A book that both sides changed since it [was] the same: what only one of them changed is taken from there, and where both
     * changed the same thing it is as the later of the two has it. What makes sense only together stays together, or a book could
     * be read without a day it was finished on, and lent to nobody. Without a book to compare with the later one counts as a whole.
     */
    private fun both(was: Book?, mine: Book, theirs: Book): Book {
        val later = if (mine.updatedAt > theirs.updatedAt) mine else theirs
        if (was == null) return later
        fun side(of: (Book) -> Any?): Book = when {
            of(mine) == of(was) -> theirs
            of(theirs) == of(was) -> mine
            else -> later
        }
        fun <T> pick(of: (Book) -> T): T = of(side(of))
        val reading = side { listOf(it.status, it.startedOn, it.finishedOn, it.currentPage, it.readCount) }
        val cover = side { it.coverUrl to it.coverPath }
        val hands = side { listOf(it.ownership, it.borrowedFrom, it.lentTo, it.lentSince, it.loanId) }
        val series = side { it.series to it.seriesPosition }
        // Every field by its name, and none left out: VaultMergeTest counts them.
        return Book(
            id = was.id,
            title = pick { it.title }, subtitle = pick { it.subtitle }, authors = pick { it.authors }, isbn = pick { it.isbn },
            publisher = pick { it.publisher }, publishedYear = pick { it.publishedYear }, language = pick { it.language },
            pageCount = pick { it.pageCount }, format = pick { it.format }, description = pick { it.description },
            coverUrl = cover.coverUrl, coverPath = cover.coverPath,
            status = reading.status, startedOn = reading.startedOn, finishedOn = reading.finishedOn, currentPage = reading.currentPage, readCount = reading.readCount,
            ownership = hands.ownership, borrowedFrom = hands.borrowedFrom, lentTo = hands.lentTo, lentSince = hands.lentSince, loanId = hands.loanId,
            lendable = pick { it.lendable },
            rating = pick { it.rating }, spice = pick { it.spice }, review = pick { it.review }, favorite = pick { it.favorite }, faceOut = pick { it.faceOut },
            genres = pick { it.genres }, tags = pick { it.tags },
            series = series.series, seriesPosition = series.seriesPosition,
            addedAt = pick { it.addedAt }, updatedAt = later.updatedAt,
        )
    }

    /** Each setting by itself: one that only this device changed stays, every other one is the server's. Themes somebody made are looked at one by one, like lists. */
    private fun prefs(base: VaultPrefs?, local: VaultPrefs?, remote: VaultPrefs?): VaultPrefs? {
        if (remote == null) return local
        if (local == null || base == null) return remote
        fun <T> pick(of: (VaultPrefs) -> T): T = if (of(remote) == of(base)) of(local) else of(remote)
        val theme = pick { it.theme }
        val themes = three(base.customThemes, local.customThemes, remote.customThemes, { it.id })
        // The one that is chosen stays, though the other side threw it away.
        val chosen = if (themes.any { it.key == theme }) null else (remote.customThemes + local.customThemes).firstOrNull { it.key == theme }
        return VaultPrefs(
            profileName = pick { it.profileName },
            shareStatus = pick { it.shareStatus },
            shareRatings = pick { it.shareRatings },
            minutesPerPage = pick { it.minutesPerPage },
            theme = theme,
            customThemes = themes + listOfNotNull(chosen),
            viewMode = pick { it.viewMode },
            sort = pick { it.sort },
            motion = pick { it.motion },
            faceOutReading = pick { it.faceOutReading },
            festive = pick { it.festive },
            wallpaper = pick { it.wallpaper },
            wall = pick { it.wall },
        )
    }

    /**
     * [three] for what belongs to something else. [here] and [there] say whether the owner
     * of an entry still exists on this device and on the server. A side without the owner
     * has no say about the entry: it counts as not having touched it.
     */
    private fun <T : Any, K> owned(
        base: List<T>?, local: List<T>, remote: List<T>, key: (T) -> K, here: (T) -> Boolean, there: (T) -> Boolean, untouched: (T, T) -> Boolean = { a, b -> a == b },
    ): List<T> {
        val was = base.orEmpty()
        return three(base, local + was.filterNot(here), remote + was.filterNot(there), key, untouched)
    }

    /**
     * What becomes of each entry that three versions know. [untouched] says of an entry before and
     * now whether it was left alone, for one that the other side deleted; [both] decides about one
     * that both changed, from what it was before (null when nobody knows), mine and theirs.
     */
    private fun <T : Any, K> three(
        base: List<T>?, local: List<T>, remote: List<T>, key: (T) -> K, untouched: (T, T) -> Boolean = { a, b -> a == b }, both: (T?, T, T) -> T = { _, _, theirs -> theirs },
    ): List<T> {
        val was = base.orEmpty().associateBy(key)
        val mine = local.associateBy(key)
        val theirs = remote.associateBy(key)
        val out = ArrayList<T>()
        for (k in LinkedHashSet(theirs.keys + mine.keys)) {
            val b = was[k]
            val l = mine[k]
            val r = theirs[k]
            val kept: T? = when {
                l == null -> r?.takeIf { b == null || !untouched(b, it) }
                r == null -> l.takeIf { b == null || !untouched(b, it) }
                l == r -> l
                b == null -> both(null, l, r)
                l == b -> r
                r == b -> l
                else -> both(b, l, r)
            }
            if (kept != null) out += kept
        }
        return out
    }
}
