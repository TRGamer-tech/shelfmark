package ch.schmidtbit.shelfmark.data.repo

import androidx.room.withTransaction
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.importer.ImportPlan
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.Note
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.QuoteWithBook
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.model.linksToSettle
import ch.schmidtbit.shelfmark.data.model.outOnLoan
import ch.schmidtbit.shelfmark.data.model.ownedByHand
import ch.schmidtbit.shelfmark.data.model.tiedDown
import ch.schmidtbit.shelfmark.data.model.withStatus
import ch.schmidtbit.shelfmark.data.model.withStatusOf
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.Ids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * What was done to several books at once: to how many ([count]), and how many of those that were
 * meant were left alone. [undo] is the way back, or null where there is none.
 */
class Deed(val count: Int, val leftAlone: Int = 0, val undo: (suspend () -> Unit)? = null)

/** Everything about the user's own books, custom lists and quotes. */
class LibraryRepository(private val db: AppDatabase, private val covers: CoverStore) {
    val books: Flow<List<Book>> = db.books().observeAll()
    val shelves: Flow<List<Shelf>> = db.shelves().observeAll()
    val links: Flow<List<BookShelf>> = db.shelves().observeLinks()
    val quotes: Flow<List<QuoteWithBook>> = db.quotes().observeAll()

    /** How many quotes there are, without reading them. */
    val quoteCount: Flow<Int> = db.quotes().observeCount()

    /** Whether there is any book, without reading them. */
    val anyBook: Flow<Boolean> = db.books().observeAny()

    /** Whether any book is lent or borrowed, without reading the library. */
    val anyAway: Flow<Boolean> = db.books().observeAnyAway()
    val sessions: Flow<List<ReadingSession>> = db.sessions().observeAll()
    val goals: Flow<List<Goal>> = db.goals().observeAll()
    val purchases: Flow<List<Purchase>> = db.purchases().observeAll()
    val ornaments: Flow<List<Ornament>> = db.ornaments().observeAll()

    fun book(id: Long): Flow<Book?> = db.books().observe(id)
    /** The lists of the reader's own that a book is on, and how it stands on each. */
    fun linksOf(bookId: Long): Flow<List<BookShelf>> = db.shelves().observeLinksOf(bookId)
    fun quotesOf(bookId: Long): Flow<List<Quote>> = db.quotes().observeForBook(bookId)
    fun sessionsOf(bookId: Long): Flow<List<ReadingSession>> = db.sessions().observeForBook(bookId)
    fun notesOf(bookId: Long): Flow<List<Note>> = db.notes().observeForBook(bookId)
    fun purchasesOf(bookId: Long): Flow<List<Purchase>> = db.purchases().observeForBook(bookId)

    suspend fun getBook(id: Long): Book? = db.books().get(id)
    suspend fun allBooks(): List<Book> = db.books().all()
    suspend fun findByIsbn(isbn: String): Book? = if (isbn.isBlank()) null else db.books().findByIsbn(isbn)

    /** Adds a book with the lists of the reader's own it goes on, and returns its id. A list that is gone in the meantime is left out ([addBooks]). */
    suspend fun addBook(book: Book, shelfIds: Collection<Long> = emptyList()): Long = addBooks(listOf(book to shelfIds)).single()

    /**
     * Adds several books in one go, each with the lists of the reader's own it goes on, and
     * returns their ids in the same order. A list that is gone in the meantime is left out.
     */
    suspend fun addBooks(books: List<Pair<Book, Collection<Long>>>): List<Long> = db.withTransaction {
        val lists = db.shelves().all().mapTo(HashSet()) { it.id }
        val now = System.currentTimeMillis()
        books.map { (book, shelfIds) ->
            val id = db.books().insert(book.copy(id = Ids.next(), addedAt = now, updatedAt = now))
            shelfIds.filter { it in lists }.forEach { db.shelves().link(newLink(id, it)) }
            id
        }
    }

    suspend fun updateBook(book: Book): Boolean = modify(book.id) { book }

    /**
     * Applies [change] to the stored book in one transaction. Edits made in quick succession
     * (list, stars, spice) each start from the latest state, so none of them is lost. A change that
     * changes nothing is none: the book keeps its day, or it would win over what another device really did to it.
     * Returns false when the book is not there any more, because another device deleted it: then nothing was written.
     */
    suspend fun modify(bookId: Long, change: (Book) -> Book): Boolean {
        var replacedCover: String? = null
        val there = db.withTransaction {
            val current = db.books().get(bookId) ?: return@withTransaction false
            val updated = change(current).copy(id = current.id, updatedAt = current.updatedAt)
            if (updated == current) return@withTransaction true
            db.books().update(updated.copy(updatedAt = System.currentTimeMillis()))
            if (current.coverPath != updated.coverPath) replacedCover = current.coverPath
            true
        }
        replacedCover?.let(covers::delete)
        return there
    }

    /**
     * Gives a book the cover that was looked up for it, unless it has one by now. The reader did nothing to it, so the moment of their last
     * change stays: an older app on another device takes a book that was changed on two sides as a whole from the later one, and what
     * somebody wrote on it there without a connection would be gone for a picture.
     */
    suspend fun coverFound(bookId: Long, url: String) = db.withTransaction {
        val book = db.books().get(bookId) ?: return@withTransaction
        if (book.coverUrl.isBlank() && book.coverPath.isBlank()) db.books().update(book.copy(coverUrl = url))
    }

    /** Clears away the photos that no book has shown for a good while. [also] are names in use elsewhere, by the books on the cart. */
    suspend fun clearCovers(also: Collection<String> = emptyList()) {
        // No book at all: then the library may have been lost, and comes back from the account or out of a backup, which do not have every photo.
        if (db.books().count() == 0) return
        val shown = db.books().withPhoto().mapTo(also.toHashSet()) { it.coverPath }
        withContext(Dispatchers.IO) { covers.clear(shown) }
    }

    suspend fun setStatus(bookId: Long, status: ReadingStatus): Boolean = modify(bookId) { it.withStatus(status, Dates.today()) }

    suspend fun deleteBook(id: Long) {
        val book = db.books().get(id) ?: return
        db.books().delete(id)
        covers.delete(book.coverPath)
    }

    // ---- several books at once ----
    //
    // Each of these is one change: the books are written together, so the account gets them with one
    // sync. What it gives back knows the way back. That puts back what was changed and nothing else,
    // and only where that still stands: what happened to a book in the meantime stays.

    /** Moves the books to another built-in list, each as [setStatus] would. */
    suspend fun moveBooks(ids: Set<Long>, status: ReadingStatus): Deed {
        val today = Dates.today()
        return changeEach(ids, { it.withStatus(status, today) }, stands = { it.status == status }, back = { withStatusOf(it) })
    }

    /** Says whose the books are, each as on its page. One that is out on a loan between friends is left alone: there the loan says it. */
    suspend fun ownBooks(ids: Set<Long>, ownership: Ownership): Deed {
        val loans = db.social().loans()
        return changeEach(
            ids, { it.ownedByHand(ownership, loans) }, leave = { it.outOnLoan(loans) }, stands = { it.ownership == ownership },
            // It carries the loan again that it carried before, unless it has another one by now.
            back = { before -> copy(ownership = before.ownership, loanId = loanId.ifBlank { before.loanId }) },
        )
    }

    /** Makes all of the books favourites, or none of them. */
    suspend fun favourBooks(ids: Set<Long>, favourite: Boolean): Deed =
        changeEach(ids, { it.copy(favorite = favourite) }, stands = { it.favorite == favourite }, back = { copy(favorite = it.favorite) })

    /**
     * Changes each of the books by itself, all of them in one go. [leave] says which are left alone, and
     * one that stands as wanted already is not touched. On the way back each that still [stands] as it
     * was left gets what it had before.
     */
    private suspend fun changeEach(
        ids: Set<Long>, edit: (Book) -> Book, leave: (Book) -> Boolean = { false }, stands: (Book) -> Boolean, back: Book.(before: Book) -> Book,
    ): Deed = db.withTransaction {
        val (left, free) = db.books().all().filter { it.id in ids }.partition(leave)
        val touched = free.filter { edit(it) != it }
        touched.forEach { db.books().update(edit(it).copy(updatedAt = System.currentTimeMillis())) }
        Deed(free.size, left.size) {
            db.withTransaction {
                touched.forEach { before ->
                    val now = db.books().get(before.id)?.takeIf(stands) ?: return@forEach
                    db.books().update(now.back(before).copy(updatedAt = System.currentTimeMillis()))
                }
            }
        }
    }

    /**
     * Puts the books on lists of the reader's own and takes them off others: all of them on a list that
     * [wanted] says true about, and none on one it says false about. A list it does not name stays as
     * it is, also one that only some of the books are on. [made] are lists that are new with this.
     */
    suspend fun listBooks(ids: Set<Long>, wanted: Map<Long, Boolean>, made: List<Shelf> = emptyList()): Deed = db.withTransaction {
        val first = nextPosition()
        made.forEachIndexed { i, list -> db.shelves().insert(list.copy(position = first + i)) }
        val books = db.books().all().filter { it.id in ids }
        val lists = db.shelves().all().mapTo(HashSet()) { it.id }
        val links = db.shelves().allLinks().filter { it.bookId in ids }
        val there = links.mapTo(HashSet()) { it.bookId to it.shelfId }
        val added = wanted.filter { (list, on) -> on && list in lists }.keys.flatMap { list -> books.map { newLink(it.id, list) } }.filter { (it.bookId to it.shelfId) !in there }
        val removed = links.filter { wanted[it.shelfId] == false }
        added.forEach { db.shelves().link(it) }
        removed.forEach { db.shelves().unlink(it.bookId, it.shelfId) }
        Deed(books.size) {
            db.withTransaction {
                added.forEach { db.shelves().unlink(it.bookId, it.shelfId) }
                // A link comes back as it was, so that the book stands on the list as it stood there.
                val left = db.shelves().all().mapTo(HashSet()) { it.id }
                removed.filter { it.shelfId in left && db.books().get(it.bookId) != null }.forEach { db.shelves().link(it) }
                // A list that was made for this goes again, unless something stands on it by now.
                val used = db.shelves().allLinks().mapTo(HashSet()) { "list_${it.shelfId}" } + db.ornaments().all().map { it.shelfKey }
                made.filter { "list_${it.id}" !in used }.forEach { db.shelves().delete(it.id) }
            }
        }
    }

    /** Deletes the books, each as on its page: one that a loan is still about stays. There is no way back. */
    suspend fun deleteBooks(ids: Set<Long>): Deed {
        val (left, gone) = db.withTransaction {
            val loans = db.social().loans()
            db.books().all().filter { it.id in ids }.partition { it.tiedDown(loans) }.also { (_, gone) -> gone.forEach { db.books().delete(it.id) } }
        }
        gone.forEach { covers.delete(it.coverPath) }
        return Deed(gone.size, left.size)
    }

    private suspend fun nextPosition(): Int = (db.shelves().all().maxOfOrNull { it.position } ?: -1) + 1

    suspend fun createShelf(name: String): Long = db.shelves().insert(Shelf(id = Ids.next(), name = name.trim(), position = nextPosition()))

    suspend fun renameShelf(shelf: Shelf, name: String) = db.shelves().update(shelf.copy(name = name.trim()))

    /** Deletes a list, and with it what stood on it between the books. Those only know it by its name, so the database does not take them along. */
    suspend fun deleteShelf(id: Long) = db.withTransaction {
        db.ornaments().run { deleteAll(all().filter { it.shelfKey == "list_$id" }) }
        db.shelves().delete(id)
    }

    suspend fun setOnShelf(bookId: Long, shelfId: Long, member: Boolean) {
        if (member) db.shelves().link(newLink(bookId, shelfId)) else db.shelves().unlink(bookId, shelfId)
    }

    /** A book that is put on a list starts there with its spine, however it stands elsewhere. */
    private fun newLink(bookId: Long, shelfId: Long) = BookShelf(bookId, shelfId, faceOut = false)

    /**
     * Turns a book on one of its shelves and on no other: on the list [shelfId] of the reader's own,
     * or without one on the shelf of its status. [out]: from now on it shows its cover there. The
     * lists that have no say of their own yet went by the shelf of the status so far, so before that
     * one changes they get what they show, which [faceOutReading], the setting for books being read,
     * decides as well.
     */
    suspend fun turn(bookId: Long, shelfId: Long?, out: Boolean, faceOutReading: Boolean) = db.withTransaction {
        val book = db.books().get(bookId) ?: return@withTransaction
        val links = db.shelves().linksOf(bookId)
        if (shelfId != null) {
            db.shelves().updateLinks(links.filter { it.shelfId == shelfId }.map { it.copy(faceOut = out) })
        } else if (book.faceOut != out) {
            db.shelves().updateLinks(book.linksToSettle(links, faceOutReading))
            db.books().update(book.copy(faceOut = out, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun getQuote(id: Long): Quote? = db.quotes().get(id)

    // What is saved here may have been deleted on another device while it stood open on this one. Somebody has just
    // worked on it, so it is written down again. Only when its book is gone as well there is no place for it, and that is thrown.

    suspend fun saveQuote(quote: Quote): Long = db.withTransaction {
        when {
            quote.id == 0L -> db.quotes().insert(quote.copy(id = Ids.next()))
            db.quotes().get(quote.id) == null -> db.quotes().insert(quote)
            else -> quote.id.also { db.quotes().update(quote) }
        }
    }

    suspend fun deleteQuote(id: Long) = db.quotes().delete(id)

    /**
     * Logs a reading session and moves the book along with it: the bookmark advances,
     * an unstarted book counts as being read, and reaching the last page finishes it.
     */
    suspend fun logSession(session: ReadingSession) = db.withTransaction {
        db.sessions().insert(session.copy(id = Ids.next()))
        val book = db.books().get(session.bookId) ?: return@withTransaction
        val today = Dates.today()
        var updated = book
        if (book.status != ReadingStatus.READING && book.status != ReadingStatus.READ) {
            updated = updated.withStatus(ReadingStatus.READING, today)
        }
        updated = updated.copy(currentPage = maxOf(updated.currentPage, session.endPage))
        if (updated.pageCount > 0 && session.endPage >= updated.pageCount && updated.status == ReadingStatus.READING) {
            updated = updated.withStatus(ReadingStatus.READ, today)
        }
        db.books().update(updated.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteSession(id: Long) = db.sessions().delete(id)

    suspend fun saveNote(note: Note): Long = db.withTransaction {
        when {
            note.id == 0L -> db.notes().insert(note.copy(id = Ids.next()))
            db.notes().all().none { it.id == note.id } -> db.notes().insert(note)
            else -> note.id.also { db.notes().update(note) }
        }
    }

    suspend fun deleteNote(id: Long) = db.notes().delete(id)

    suspend fun saveGoal(goal: Goal): Long = db.withTransaction {
        when {
            goal.id == 0L -> db.goals().insert(goal.copy(id = Ids.next()))
            db.goals().all().none { it.id == goal.id } -> db.goals().insert(goal)
            else -> goal.id.also { db.goals().update(goal) }
        }
    }

    suspend fun deleteGoal(id: Long) = db.goals().delete(id)

    suspend fun savePurchase(purchase: Purchase): Long = db.withTransaction {
        when {
            purchase.id == 0L -> db.purchases().insert(purchase.copy(id = Ids.next()))
            db.purchases().all().none { it.id == purchase.id } -> db.purchases().insert(purchase)
            else -> purchase.id.also { db.purchases().update(purchase) }
        }
    }

    suspend fun deletePurchase(id: Long) = db.purchases().delete(id)

    suspend fun addOrnament(shelfKey: String, kind: OrnamentKind, position: Int): Long =
        db.ornaments().insert(Ornament(id = Ids.next(), shelfKey = shelfKey, kind = kind, position = position.coerceAtLeast(0)))

    suspend fun moveOrnament(ornament: Ornament, position: Int) = db.ornaments().update(ornament.copy(position = position.coerceAtLeast(0)))

    suspend fun deleteOrnament(id: Long) = db.ornaments().delete(id)

    /** Counts how many books of [plan] are new and how many are in the library already. */
    suspend fun previewImport(plan: ImportPlan): Pair<Int, Int> {
        val library = db.books().all()
        // Not on the thread that draws: a long list takes a moment even when each book is found at once.
        return withContext(Dispatchers.Default) {
            // A book the file lists twice is new once, and known the second time.
            val seen = CsvImporter.Index(library, alongside = plan.books.map { it.book })
            var fresh = 0
            plan.books.forEach { planned ->
                if (seen.find(planned.book) < 0) {
                    fresh++
                    seen.add(planned.book)
                }
            }
            fresh to (plan.books.size - fresh)
        }
    }

    /**
     * Adds the books of [plan]. A book that is already in the library is not duplicated,
     * it only gains what the file knows and the library does not. Returns (added, completed).
     */
    suspend fun importBooks(plan: ImportPlan): Pair<Int, Int> = db.withTransaction {
        val library = CsvImporter.Index(db.books().all(), alongside = plan.books.map { it.book })
        val lists = db.shelves().all().associate { it.name.lowercase() to it.id }.toMutableMap()
        val added = HashSet<Long>()
        val completed = HashSet<Long>()
        plan.books.forEach { planned ->
            val at = library.find(planned.book)
            val bookId = if (at < 0) {
                db.books().insert(planned.book.copy(id = Ids.next(), updatedAt = System.currentTimeMillis())).also {
                    library.add(planned.book.copy(id = it))
                    added += it
                }
            } else {
                val match = library[at]
                val filled = CsvImporter.fillGaps(match, planned.book)
                if (filled != match) {
                    // "Completed" are books that were here before, not ones this file just brought.
                    if (match.id !in added) completed += match.id
                    db.books().update(filled.copy(updatedAt = System.currentTimeMillis()))
                    // A file can name the same book twice. The second row goes on from here,
                    // not from the book as it was before the first one.
                    library.replace(at, filled)
                }
                match.id
            }
            planned.lists.forEach { name ->
                val listId = lists.getOrPut(name.lowercase()) { createShelf(name) }
                db.shelves().link(newLink(bookId, listId))
            }
        }
        added.size to completed.size
    }

    /** Books that have neither an online cover nor one of their own. */
    suspend fun booksWithoutCover(): List<Book> = db.books().all().filter { it.coverUrl.isBlank() && it.coverPath.isBlank() }
}
