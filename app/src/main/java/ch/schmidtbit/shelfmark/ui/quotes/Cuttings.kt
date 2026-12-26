package ch.schmidtbit.shelfmark.ui.quotes

import java.util.Locale
import kotlin.math.absoluteValue

// Quotes are cuttings from the pages of books (tools/render/reference/PAGES.md, "Quotes"): how such a
// cutting lies on the desk, on which side of its running head the page number stands, and what the
// scissors left of the lines around the passage. How it is cut and marked is in ui/paper. The website
// does the same, and both are held against tools/render/reference/paper-cases.json.

/**
 * How a cutting lies on a screen 360 wide, in dp: what is free at its [left] and at its [right], and how far below its
 * upper edge the [flag] is stuck to it. A wider screen makes the cutting wider, not what is free beside it.
 */
internal data class Cutting(val left: Int, val right: Int, val flag: Int)

/** So much is free at its left at least, and so far the flag stands out at its right. */
private const val LEFT = 14
internal const val FLAG_OUT = 17

/** Chance for a quote begins with its id as it is written, as on the website. */
internal fun seedOf(id: Long): Int = id.toString().hashCode()

/** How the quote with this [id] lies: always the same way. 34 to 42 are free beside it, and there is always room for the flag. */
internal fun cuttingOf(id: Long): Cutting {
    val hash = seedOf(id).toLong().absoluteValue
    val free = 34 + 2 * (hash % 5)
    val left = LEFT + hash / 5 % (free - LEFT - FLAG_OUT + 1)
    return Cutting(left.toInt(), (free - left).toInt(), (34 + 6 * (hash / 7 % 5)).toInt())
}

/** Whether the number of a [page] stands at the left of its running head: at the outer edge. In every book the odd pages are the right-hand ones. */
internal fun numberAtLeft(page: Int): Boolean = page % 2 == 0

/** What stood above a passage and what below it. The scissors went through the middle of both: nobody can read them, and nobody has to. */
internal data class LinesAround(val above: String, val below: String)

private fun around(above: String) = LinesAround(above, above.split(" ").asReversed().joinToString(" "))

private val German = around("wegen dieser Sache noch am selben Abend und ohne ein weiteres Wort darüber nachgedacht hatte er")
private val English = around("though the evening had been long and nobody spoke of it again until the lamp went out")

/** The lines around a passage, in the [language] of the app. */
internal fun linesAround(language: String): LinesAround = if (language == "de") German else English

/** The two languages everybody writes out in a field for the language of a book. */
private val WrittenOut = mapOf("german" to "de", "deutsch" to "de", "english" to "en", "englisch" to "en")

/** Libraries write some languages by their English name ("ger"), others by their own ("deu"). Java only knows the second kind. */
private val ByEnglishName = mapOf(
    "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs", "dut" to "nl", "fre" to "fr", "geo" to "ka", "ger" to "de",
    "gre" to "el", "ice" to "is", "mac" to "mk", "mao" to "mi", "may" to "ms", "per" to "fa", "rum" to "ro", "slo" to "sk", "tib" to "bo", "wel" to "cy",
)

private val ByOwnName: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { code -> runCatching { Locale.forLanguageTag(code).isO3Language }.getOrDefault("") }
}

private val LanguageCode = Regex("[a-z]{2,3}(-[a-z0-9]{2,8})*")

/**
 * The language a book is in, as Android wants it for its hyphens: catalogues write "ger" or "deu" for "de". Where a book
 * does not say, or says it in words nobody foresaw, it is taken to be in [otherwise].
 */
internal fun languageOf(said: String, otherwise: String): String {
    val word = said.trim().lowercase(Locale.ROOT)
    WrittenOut[word]?.let { return it }
    if (!LanguageCode.matches(word)) return otherwise
    val code = word.substringBefore('-')
    return ByEnglishName[code] ?: ByOwnName[code] ?: Locale.forLanguageTag(code).language.ifEmpty { otherwise }
}
