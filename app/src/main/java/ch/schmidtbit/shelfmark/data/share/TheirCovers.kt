package ch.schmidtbit.shelfmark.data.share

import ch.schmidtbit.shelfmark.BuildConfig
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.server.ServerConfig

/**
 * The pictures on the shelves of other people, and on the loans with them. Their address is whatever a friend wrote into the
 * form of a book. A phone that fetches a picture tells the server it lies on that somebody is looking, when, and from where.
 * So one of somebody else's is fetched only from places where no friend can watch for that: the catalogues covers are found
 * in, the shops and sites whose addresses stand in the lists of other apps, and the storage of Shelfmark. For any other
 * address the drawn cover stands there. One's own books show whatever the reader chose.
 *
 * The places are the same as on the website, line by line (web/src/lib/theirCovers.ts), and both sides are held against the
 * same addresses (web/test/fixtures/their-covers.json).
 */
object TheirCovers {
    private val PLACES = listOf(
        // Open Library sends whoever asks for a picture it does not have on to any address behind "default=". Only "false" is none.
        """^https?://covers\.openlibrary\.org/b/[a-z]+/[\w-]+\.jpg(\?default=false)?$""",
        // Google Books, in every country, and the servers its older addresses name.
        """^https?://(bks\d+\.)?books\.google\.(com|[a-z]{2}|com?\.[a-z]{2})/books(/[a-z/]*)?\?[^#\s]*$""",
        """^https?://books\.googleusercontent\.com/books/[a-z/]+\?[^#\s]*$""",
        // Apple Books.
        """^https?://[\w-]+\.mzstatic\.com/\S*$""",
        // The German National Library.
        """^https?://portal\.dnb\.de/opac/mvb/cover(\.htm)?\?isbn=[\dX-]+(&size=[a-z])?$""",
        // What the lists of other apps and sites have in them: Goodreads, Amazon, LibraryThing, Hardcover, StoryGraph.
        """^https?://[\w-]+\.gr-assets\.com/\S*$""",
        """^https?://[\w-]+\.(media|ssl-images)-amazon\.com/\S*$""",
        """^https?://(pics\.cdn|covers)\.librarything\.com/\S*$""",
        """^https?://assets\.hardcover\.app/\S*$""",
        """^https?://cdn\.thestorygraph\.com/\S*$""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** A photo in the storage: the folder of an account, and a file in it. */
    private val PHOTO = Regex("""^[\w-]+/[\w-]+\.\w+$""")

    /** The address of a cover on a book of somebody else, or nothing where it is to be drawn. [server] is where the photos of readers lie. */
    fun of(address: String, server: String = BuildConfig.SERVER_URL): String {
        val url = address.trim()
        if (url.isEmpty()) return url
        val folder = "${server.trim().trimEnd('/')}/storage/v1/object/public/${ServerConfig.COVERS}/"
        val ours = server.isNotBlank() && url.startsWith(folder) && PHOTO.matches(url.removePrefix(folder))
        return if (ours || PLACES.any { it.matches(url) }) url else ""
    }
}

/** What the cover of a friend's book shows, null for a drawn one. */
val FriendBook.picture: String? get() = TheirCovers.of(coverUrl).ifBlank { null }

/** What the cover of a book in a loan shows, as the other side named it. */
val Loan.picture: String? get() = TheirCovers.of(coverUrl).ifBlank { null }
