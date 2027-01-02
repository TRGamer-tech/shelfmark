package ch.schmidtbit.shelfmark.data.remote

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import java.text.Normalizer

/** A book as an online catalogue describes it, before it becomes part of the library. */
data class RemoteBook(
    val title: String,
    val subtitle: String = "",
    val authors: List<String> = emptyList(),
    val isbn: String = "",
    val publisher: String = "",
    val year: String = "",
    val pageCount: Int = 0,
    val description: String = "",
    val coverUrl: String = "",
    val language: String = "",
    val format: BookFormat = BookFormat.UNKNOWN,
    val source: String = "",
    /** Meant for adults, says at least one catalogue, or the book itself ([AdultBooks]). */
    val adult: Boolean = false,
) {
    val authorLine: String get() = authors.joinToString(", ")

    fun toBook(): Book = Book(
        title = title,
        subtitle = subtitle,
        authors = authorLine,
        isbn = isbn,
        publisher = publisher,
        publishedYear = year,
        language = language,
        pageCount = pageCount,
        format = format,
        description = description,
        coverUrl = coverUrl,
    )

    /** Fills every blank field of this record with the value from [other]. */
    fun fillFrom(other: RemoteBook): RemoteBook = copy(
        title = title.ifBlank { other.title },
        subtitle = subtitle.ifBlank { other.subtitle },
        authors = authors.ifEmpty { other.authors },
        isbn = isbn.ifBlank { other.isbn },
        publisher = publisher.ifBlank { other.publisher },
        year = year.ifBlank { other.year },
        pageCount = if (pageCount > 0) pageCount else other.pageCount,
        description = description.ifBlank { other.description },
        coverUrl = coverUrl.ifBlank { other.coverUrl },
        language = language.ifBlank { other.language },
        format = if (format != BookFormat.UNKNOWN) format else other.format,
        adult = adult || other.adult,
    )

    /**
     * The same with what another edition of this book says: its binding and its pages are its own. Whoever has the audiobook
     * of a printed book has no 206 pages, and the printed one does not last 206 minutes.
     */
    fun fillFromEdition(other: RemoteBook): RemoteBook = when {
        isbn.isNotBlank() && isbn == other.isbn -> fillFrom(other)
        other.format == BookFormat.AUDIOBOOK || format == BookFormat.AUDIOBOOK -> fillFrom(other.copy(format = BookFormat.UNKNOWN, pageCount = 0))
        other.format == BookFormat.EBOOK -> fillFrom(other.copy(format = BookFormat.UNKNOWN))
        else -> fillFrom(other)
    }

    companion object {
        fun normalise(text: String): String = oneSign(text).lowercase().filter { it.isLetterOrDigit() }
    }
}

/** An umlaut or an accent can be written as one sign or as two, the letter and what stands over it. This makes them one, as everybody types them. */
internal fun oneSign(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

internal val YEAR_REGEX = Regex("""\b(1[0-9]{3}|20[0-9]{2})\b""")

internal fun extractYear(text: String): String = YEAR_REGEX.find(text)?.value.orEmpty()

/** Maps the free text binding descriptions catalogues use (English and German) to a format. */
internal fun parseFormat(text: String): BookFormat {
    val t = text.lowercase()
    return when {
        t.isBlank() -> BookFormat.UNKNOWN
        listOf("audio", "hörbuch", "hoerbuch", " cd", "mp3").any { it in t } -> BookFormat.AUDIOBOOK
        listOf("ebook", "e-book", "kindle", "epub", "electronic", "digital").any { it in t } -> BookFormat.EBOOK
        listOf("hardcover", "hardback", "hbk", "gebunden", "leinen", "hard cover", "library binding", "pappband", "fester einband", "festeinband", "geb.", "gb.", "pp.", "ln.").any { it in t } -> BookFormat.HARDCOVER
        listOf("paperback", "taschenbuch", "softcover", "broschiert", "kartoniert", "mass market", "pocket", "trade paper", "broschur", "kart.", "brosch", "pbk").any { it in t } -> BookFormat.PAPERBACK
        else -> BookFormat.UNKNOWN
    }
}

/** What begins like a tag: a letter stands right behind the sign. "I <3 this book" has none. */
private val TAG = Regex("<!--[\\s\\S]*?-->|</?[a-zA-Z][^<>]*>")

/** A sign that is written by its number or by its name. */
private val ENTITY = Regex("&(?:#(\\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|([a-zA-Z]{2,8}));")

private val NAMED_SIGNS = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "shy" to "", "hellip" to "\u2026", "ndash" to "\u2013", "mdash" to "\u2014",
    "lsquo" to "\u2018", "rsquo" to "\u2019", "sbquo" to "\u201A", "ldquo" to "\u201C", "rdquo" to "\u201D", "bdquo" to "\u201E", "laquo" to "\u00AB", "raquo" to "\u00BB",
    "szlig" to "\u00DF", "aelig" to "\u00E6", "AElig" to "\u00C6", "oslash" to "\u00F8", "Oslash" to "\u00D8", "euro" to "\u20AC", "copy" to "\u00A9", "reg" to "\u00AE", "trade" to "\u2122", "middot" to "\u00B7", "bull" to "\u2022",
)

/** What stands over or under a letter whose name ends like this: "uuml", "eacute". */
private val OVER_A_LETTER = mapOf("uml" to '\u0308', "acute" to '\u0301', "grave" to '\u0300', "circ" to '\u0302', "tilde" to '\u0303', "ring" to '\u030A', "cedil" to '\u0327', "caron" to '\u030C')

private fun signOf(entity: MatchResult): String {
    val (number, hex, name) = entity.destructured
    if (name.isEmpty()) {
        val code = if (number.isNotEmpty()) number.toInt() else hex.toInt(16)
        return if (code in 32..0x10FFFF && code !in 0xD800..0xDFFF) String(Character.toChars(code)) else " "
    }
    NAMED_SIGNS[name]?.let { return it }
    val over = OVER_A_LETTER[name.drop(1)] ?: return entity.value
    return oneSign("${name.first()}$over")
}

/** Blurbs and reviews sometimes arrive as HTML. Keeps the paragraphs, drops the markup, and leaves what only looks like it. */
internal fun stripHtml(text: String): String {
    if ('<' !in text && '&' !in text) return text.trim()
    return text
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n\n")
        .replace(TAG, "")
        .replace(ENTITY, ::signOf)
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}
