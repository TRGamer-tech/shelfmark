package ch.schmidtbit.shelfmark.util

import android.icu.text.CollationKey
import android.icu.text.Collator
import android.icu.util.ULocale
import java.util.concurrent.atomic.AtomicInteger

/** What something is sorted by. Two of them are compared at once, while to work one out takes its time: so that is done once for each thing and not for each comparison. */
typealias SortKey = CollationKey

/**
 * How titles and names are sorted, the same on every shelf and list: as in the catalogue of a library. Ä stands with A and É with E and not behind Z,
 * capitals do not count, and figures come before letters, one after the other, so 10 before 9. A title goes by its first word that is no article, an
 * author by the surname. German and English, the languages of the app, sort alike in all of that.
 */
object SortKeys {
    private val Articles = listOf("the ", "a ", "an ", "der ", "die ", "das ", "ein ", "eine ")

    /** Behind everything there is, in every script. */
    private const val LAST = "\uFFFF"

    // Frozen it can be asked on several threads at once.
    private val catalogue: Collator by lazy { Collator.getInstance(ULocale.GERMAN).freeze() }

    /** How many were worked out so far, for the tests. */
    internal val made = AtomicInteger()

    /** What a [title] is sorted by. Leading articles do not count, in English and in German. */
    fun ofTitle(title: String): SortKey {
        val whole = title.trim()
        return of(whole.drop(Articles.firstOrNull { whole.startsWith(it, ignoreCase = true) }?.length ?: 0))
    }

    /** What a book by these [authors] is sorted by: the surname of the first, "Frank Herbert" files under H. A book without one comes last. */
    fun ofAuthor(authors: String): SortKey {
        val first = authors.substringBefore(',').trim()
        return of(if (first.isEmpty()) LAST else first.substringAfterLast(' ') + " " + first)
    }

    /** What any other name is sorted by, that of a list or of a friend. */
    fun of(text: String): SortKey {
        made.incrementAndGet()
        return catalogue.getCollationKey(text)
    }
}
