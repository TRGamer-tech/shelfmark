package ch.schmidtbit.shelfmark.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.coroutines.resume

/** Answers whether an address really serves a picture (and not a "no cover" page). */
fun interface ImageProbe {
    suspend fun isImage(url: String): Boolean

    /** Which picture Open Library has for an ISBN, by the number it has there. Null when it has none, or does not say. */
    suspend fun pictureOf(isbn: String): Int? = null
}

class OkHttpImageProbe(private val client: OkHttpClient) : ImageProbe {
    override suspend fun isImage(url: String): Boolean = suspendCancellableCoroutine { cont ->
        val call = client.newCall(Request.Builder().url(url).header("User-Agent", OkHttpFetcher.USER_AGENT).build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resume(false)
            }

            override fun onResponse(call: Call, response: Response) {
                val ok = response.use {
                    // Placeholders for "no cover" are tiny, a real cover is at least a few kilobytes.
                    it.isSuccessful && it.header("Content-Type").orEmpty().startsWith("image") &&
                        (it.header("Content-Length")?.toLongOrNull()?.let { size -> size > 1_500 } ?: true)
                }
                if (cont.isActive) cont.resume(ok)
            }
        })
    }

    override suspend fun pictureOf(isbn: String): Int? =
        OkHttpFetcher(client, retries = 0).get("https://covers.openlibrary.org/b/isbn/$isbn.json")?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }.asObject()?.int("id")
}

/**
 * Collects cover pictures for a book from every place that might have one:
 * what the catalogues returned, cover services that answer by ISBN, and a title search.
 */
class CoverFinder(private val lookup: BookLookup, private val probe: ImageProbe) {

    /**
     * All covers found, best guesses first, without duplicates. For a book that is meant for adults there are none unless [adults] are wanted.
     * [onMore] gets what is there before the slowest place has answered.
     */
    suspend fun candidates(title: String, authors: String, isbn: String, lang: String = "en", adults: Boolean = false, onMore: suspend (List<String>) -> Unit = {}): List<String> = coroutineScope {
        val known = async { known(isbn, lang, adults) }
        val other = async { ofTheTitle(title, authors, lang, adults) }
        // What the number brings comes first, and before it is there nobody knows who the book is meant for.
        val first = known.await() ?: return@coroutineScope emptyList<String>().also { other.cancel() }
        if (first.isNotEmpty() && !other.isCompleted) onMore(first)
        (first + other.await()).distinct()
    }

    /**
     * The first of them, for a book nobody looks at right now. What its number brings is enough; only when that is nothing are the
     * catalogues asked for the title as well, which takes them longer than all the rest.
     */
    suspend fun best(title: String, authors: String, isbn: String, lang: String = "en", adults: Boolean = false): String? {
        val known = known(isbn, lang, adults) ?: return null
        return known.firstOrNull() ?: ofTheTitle(title, authors, lang, adults).firstOrNull()
    }

    /**
     * What the ISBN leads to. Null when it leads to a book for adults, and nobody wants those. The first address is the one that
     * is taken without asking, so it is one that lasts: [BY_ISBN] comes last, for whoever picks a cover by hand.
     */
    private suspend fun known(isbn: String, lang: String, adults: Boolean): List<String>? = coroutineScope {
        if (isbn.isBlank()) return@coroutineScope emptyList()
        val addresses = isbnAddresses(isbn).map { url -> async { url.takeIf { safely { probe.isImage(it) } == true } } }
        val book = safely { withTimeoutOrNull(10_000) { lookup.byIsbn(isbn, lang) } }
        if (book?.adult == true && !adults) return@coroutineScope null.also { addresses.forEach { it.cancel() } }
        val (limited, exact) = addresses.awaitAll().filterNotNull().partition { BY_ISBN in it }
        // Where the catalogue did not answer in time, or named another picture, this one still has a number of its own.
        val lasting = book?.coverUrl?.takeIf { BY_ID in it }
            ?: if (limited.isEmpty()) null else safely { probe.pictureOf(isbn) }?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org$BY_ID$it-L.jpg" }
        (listOfNotNull(lasting) + exact + listOfNotNull(book?.coverUrl) + limited).filter { it.isNotBlank() }.distinct()
    }

    private suspend fun ofTheTitle(title: String, authors: String, lang: String, adults: Boolean): List<String> {
        if (title.isBlank()) return emptyList()
        val query = (title + " " + authors.substringBefore(',')).trim()
        val wanted = RemoteBook.normalise(title)
        return safely { withTimeoutOrNull(12_000) { lookup.find(query, 12, lang, partial = false, adults) } }?.books.orEmpty()
            // Only books that are plausibly the same one, a cover of a different book is worse than none.
            .filter { it.coverUrl.isNotBlank() && RemoteBook.normalise(it.title).let { t -> t == wanted || t.startsWith(wanted) || wanted.startsWith(t) } }
            .map { it.coverUrl }
    }

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        /**
         * Open Library answers only a hundred addresses like this one in five minutes, and then no more: a shelf of covers
         * found by ISBN stays without them. Those by the number of the picture have no such limit.
         */
        private const val BY_ISBN = "covers.openlibrary.org/b/isbn/"
        private const val BY_ID = "/b/id/"

        /** Cover services that answer directly by ISBN, and say "not found" honestly when they have none. */
        fun isbnAddresses(isbn: String): List<String> = listOf(
            "https://covers.openlibrary.org/b/isbn/$isbn-L.jpg?default=false",
            "https://portal.dnb.de/opac/mvb/cover?isbn=$isbn",
        )
    }
}
