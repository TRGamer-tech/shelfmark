package ch.schmidtbit.shelfmark.data.remote

import ch.schmidtbit.shelfmark.data.model.BookFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.text.Normalizer
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One online catalogue. */
interface BookSource {
    val name: String

    /** False for catalogues that are too slow or too literal to be asked on every keystroke. */
    val suggests: Boolean get() = true
    /** [partial] is true while the user is still typing, so the last word may be incomplete. */
    suspend fun search(query: String, limit: Int, lang: String, partial: Boolean = false): List<RemoteBook>
    suspend fun byIsbn(isbn: String, lang: String): RemoteBook?
}

/**
 * What a search brought. Books for adults are only among them if they are wanted, otherwise [hidden] says how many were left out. There may be [more]
 * than were asked for, which fit less well.
 */
data class Found(val books: List<RemoteBook>, val hidden: Int = 0, val more: List<RemoteBook> = emptyList())

/**
 * Asks every catalogue at once and merges the answers, so a book missing from one
 * (or a catalogue that is down) does not leave the user empty handed.
 * Throws [IOException] only when every catalogue failed.
 *
 * Once the first catalogue has found something the others get [graceMs] more to add
 * their part. That keeps a scan quick even when one catalogue is having a slow day.
 *
 * Taking the answers apart is work, up to half a second of it on a phone for one search. It is done on threads of its
 * own ([work]), and the page goes on turning and typing meanwhile.
 */
class BookLookup(
    private val sources: List<BookSource>,
    private val timeoutMs: Long = 12_000,
    /** Extra time for the others after the first hit, when one book is looked up by ISBN. */
    private val graceMs: Long = 3_500,
    private val work: CoroutineContext = Dispatchers.Default,
) {
    /** The books for everybody that fit [query]. */
    suspend fun search(query: String, limit: Int = 20, lang: String = "en", partial: Boolean = false): List<RemoteBook> =
        find(query, limit, lang, partial, adults = false).books

    /**
     * With [adults] the books that are meant for them are among the others ([AdultBooks]). The quick catalogues answer in a third of a second, the slow ones in two
     * or more: [onMore] gets what is there so far each time another one brought something, and need not wait for the last.
     */
    suspend fun find(query: String, limit: Int, lang: String, partial: Boolean, adults: Boolean, onMore: suspend (Found) -> Unit = {}): Found {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Found(emptyList())
        val asked = if (partial) sources.filter { it.suggests } else sources
        // Suggestions have to feel instant. A search the user asked for may take its time to be complete.
        val grace = if (partial) graceMs / 2 else graceMs * 2
        suspend fun together(perSource: List<List<RemoteBook>?>) = withContext(work) {
            val found = rank(trimmed, sameForAll(merge(perSource.map { it.orEmpty() })))
            val books = if (adults) found else found.filterNot { it.adult }
            Found(books.take(limit), hidden = found.size - books.size, more = books.drop(limit))
        }
        return together(askAll(asked, grace, { it.isNullOrEmpty() }, onMore = { onMore(together(it)) }) { it.search(trimmed, limit, lang, partial) })
    }

    /** One book, whoever it is meant for: [RemoteBook.adult] says so, and whoever asks has to look at it. */
    suspend fun byIsbn(isbn: String, lang: String = "en"): RemoteBook? {
        val found = askAll(sources, graceMs, { it == null }) { it.byIsbn(isbn, lang) }.filterNotNull()
        if (found.isEmpty()) return null
        // The first catalogue that knows the book sets the base, the others fill the gaps. What only knows another edition of it comes last, and says nothing about binding,
        // pages and year.
        val (mine, others) = found.partition { it.isbn == isbn }
        val known = mine + others.map { it.copy(publisher = "", year = "", pageCount = 0, format = BookFormat.UNKNOWN) }
        val merged = known.drop(1).fold(known.first()) { acc, other -> acc.fillFrom(other) }
        // The number is the one on the book in the hand, whatever else the catalogues know it by.
        return merged.copy(title = known.firstOrNull { saysWhichVolume(merged.title, it.title) }?.title ?: merged.title, isbn = isbn)
    }

    /** "Die Tribute von Panem 2. Gefährliche Liebe" says more than "Die Tribute von Panem": all three volumes are called that. */
    private fun saysWhichVolume(title: String, other: String): Boolean = other.length > title.length && other.startsWith(title, ignoreCase = true) && VOLUME.containsMatchIn(other.substring(title.length))

    /** Asks all of them at once. [onMore] is told what there is so far after each answer with something in it, but for the last one. */
    private suspend fun <T> askAll(
        asked: List<BookSource>, grace: Long, isEmpty: (T?) -> Boolean, onMore: suspend (List<T?>) -> Unit = {}, block: suspend (BookSource) -> T,
    ): List<T?> = coroutineScope {
        val outcomes = java.util.concurrent.atomic.AtomicReferenceArray<Result<T>?>(asked.size)
        val finished = Channel<Int>(asked.size.coerceAtLeast(1))
        val jobs = asked.mapIndexed { index, source ->
            launch(work) {
                val outcome = try {
                    Result.success(withTimeout(timeoutMs) { block(source) })
                } catch (e: CancellationException) {
                    // A timeout of one catalogue must not cancel the others.
                    if (e is kotlinx.coroutines.TimeoutCancellationException) Result.failure(IOException("timeout")) else throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                outcomes.set(index, outcome)
                finished.send(index)
            }
        }
        var open = asked.size
        var deadline: Long? = null
        while (open > 0) {
            val wait = deadline?.let { it - System.nanoTime() / 1_000_000 }
            val index = if (wait == null) finished.receive() else withTimeoutOrNull(wait.coerceAtLeast(0)) { finished.receive() } ?: break
            open--
            val value = outcomes.get(index)?.getOrNull()
            if (deadline == null && outcomes.get(index)?.isSuccess == true && !isEmpty(value)) {
                deadline = System.nanoTime() / 1_000_000 + grace
            }
            if (open > 0 && !isEmpty(value)) onMore((0 until asked.size).map { outcomes.get(it)?.getOrNull() })
        }
        jobs.forEach { it.cancel() }
        val done = (0 until asked.size).map { outcomes.get(it) }
        if (done.isNotEmpty() && done.all { it == null || it.isFailure } && done.any { it != null }) {
            throw IOException("All catalogues failed", done.firstNotNullOfOrNull { it?.exceptionOrNull() })
        }
        done.map { it?.getOrNull() }
    }

    companion object {
        /** How a title goes on that says which volume it is: " 2. Gefährliche Liebe", ", Bd. 2". */
        private val VOLUME = Regex("""^[\s.,:;(\[-]*(?:(?:bd|band|vol|volume|teil|buch|book|part|no|nr)\b\.?\s*)?#?\d""", RegexOption.IGNORE_CASE)

        /** Whether a book is for adults when this is what its editions say. One odd edition among many says nothing about the others. */
        private fun enough(marks: List<Boolean>) = marks.any { it } && marks.count { it } * 4 >= marks.size

        /** What makes two records the same book: title and first author, however they are spelled. */
        private fun keyOf(book: RemoteBook) = RemoteBook.normalise(book.title) + "|" + RemoteBook.normalise(book.authors.firstOrNull().orEmpty())

        /**
         * The hits that are [found] by now for somebody who looks at those that were [shown] before: these keep their places, with what is known of them now,
         * and what is new stands below them. One that is not among the finds any more turned out to be for adults, and goes.
         */
        fun below(shown: List<RemoteBook>, found: Found, limit: Int): List<RemoteBook> {
            val now = (found.books + found.more).associateByTo(LinkedHashMap(), ::keyOf)
            val kept = shown.mapNotNull { now.remove(keyOf(it)) }
            return kept + now.values.take((limit - kept.size).coerceAtLeast(0))
        }

        /**
         * Round-robin over the catalogues. Records with the same title and first author
         * are treated as the same book and merged, so the list shows each book once.
         */
        fun merge(perSource: List<List<RemoteBook>>): List<RemoteBook> {
            val merged = LinkedHashMap<String, RemoteBook>()
            val marks = HashMap<String, List<Boolean>>()
            val longest = perSource.maxOfOrNull { it.size } ?: 0
            for (i in 0 until longest) {
                for (list in perSource) {
                    val book = list.getOrNull(i) ?: continue
                    val key = keyOf(book)
                    merged[key] = merged[key]?.fillFromEdition(book) ?: book
                    marks[key] = marks[key].orEmpty() + book.adult
                }
            }
            return merged.map { (key, book) -> book.copy(adult = enough(marks.getValue(key))) }
        }

        /**
         * The catalogues do not know every edition equally well. A book is for adults as well when others of its author
         * whose title begins the same are, "Fifty Shades of Grey - Die Trilogie" for instance, and when most of what was
         * found of the author is. Where an author is missing, the title has to be long enough to stand for itself.
         */
        fun sameForAll(books: List<RemoteBook>): List<RemoteBook> {
            class Work(val book: RemoteBook, val title: String, val author: String)
            val works = books.map { Work(it, RemoteBook.normalise(it.title), signature(it.authors.firstOrNull().orEmpty())) }
            if (works.none { it.book.adult }) return books
            fun begins(one: String, other: String, letters: Int) = other.length >= letters && one.startsWith(other)
            fun same(one: Work, other: Work) =
                if (one.author.isEmpty() || other.author.isEmpty()) begins(one.title, other.title, 12) || begins(other.title, one.title, 12)
                else one.author == other.author && (begins(one.title, other.title, 5) || begins(other.title, one.title, 5))
            return works.map { work ->
                if (work.book.adult) return@map work.book
                val theirs = if (work.author.isEmpty()) emptyList() else works.filter { it.author == work.author }
                val adults = theirs.count { it.book.adult }
                val most = adults >= 2 && adults * 2 >= theirs.size
                if (most || enough(works.filter { same(work, it) }.map { it.book.adult })) work.book.copy(adult = true) else work.book
            }
        }

        /** An author as every catalogue writes them: "Anaïs Nin", "Anais Nin" and "Nin, Anaïs" are the same. */
        internal fun signature(author: String): String {
            val plain = Normalizer.normalize(author, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()
            val words = Regex("[\\p{L}\\d]+").findAll(plain).map { it.value }.toList()
            // Initials are written together or apart: "E.L. James", "E. L. James", "EL James".
            val (initials, names) = words.partition { it.length <= 2 }
            return (listOf(initials.joinToString("")) + names.sorted()).joinToString(" ").trim()
        }

        /**
         * Puts the books that best fit what was typed first. Library catalogues like to
         * answer "der vorleser" with study guides about it, the novel itself should win.
         */
        fun rank(query: String, books: List<RemoteBook>): List<RemoteBook> {
            val words = searchWords(query).map { RemoteBook.normalise(it) }.filter { it.isNotEmpty() }
            if (words.isEmpty()) return books
            fun score(book: RemoteBook): Double {
                val title = RemoteBook.normalise(book.title)
                val people = RemoteBook.normalise(book.authorLine)
                val inTitle = words.count { it in title }
                val inPeople = words.count { it !in title && it in people }
                var points = (inTitle + inPeople).toDouble() / words.size * 10
                // Every query word accounted for by the title alone, and little else in the title.
                val titleWords = words.filter { it in title }.sumOf { it.length }
                if (title.isNotEmpty()) points += 4.0 * titleWords / title.length.coerceAtLeast(titleWords)
                if (book.coverUrl.isNotBlank()) points += 1.0
                if (book.isbn.isNotBlank()) points += 0.5
                if (book.authors.isNotEmpty()) points += 0.5
                return points
            }
            return books.withIndex().sortedWith(compareByDescending<IndexedValue<RemoteBook>> { score(it.value) }.thenBy { it.index }).map { it.value }
        }
    }
}
