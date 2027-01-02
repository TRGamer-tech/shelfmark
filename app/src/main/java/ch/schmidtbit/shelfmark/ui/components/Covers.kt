package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.schmidtbit.shelfmark.ui.theme.Sans
import ch.schmidtbit.shelfmark.ui.theme.Serif
import coil3.compose.AsyncImage
import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.absoluteValue

/** Cloth and leather tones for books that have no cover picture. */
internal val BookColors = listOf(
    Color(0xFF1F4D46), Color(0xFF7B2D26), Color(0xFF2F3E5C), Color(0xFF8A6529),
    Color(0xFF4A3B52), Color(0xFF3F5D3A), Color(0xFFA6522F), Color(0xFF22475E),
    Color(0xFF6B4226), Color(0xFF5C2A44), Color(0xFF39524F), Color(0xFF8C7A3B),
)

/**
 * One of so [many] places for a title, always the same. The smallest of all numbers has no counterpart without its sign, and there
 * are words whose hash it is: so it is counted in longer numbers, which is what the website comes to as well.
 */
internal fun placeOf(seed: String, many: Int): Int = (seed.hashCode().toLong().absoluteValue % many).toInt()

/** Stable colour for a book, derived from its title so it never changes between launches. */
fun bookColor(seed: String): Color = BookColors[placeOf(seed, BookColors.size)]

fun contentColorOn(background: Color): Color =
    if (background.luminance() > 0.45f) Color(0xFF211D17) else Color(0xFFF8F1E1)

/**
 * A book's front. Shows the cover picture when there is one and it loads, otherwise
 * a drawn cloth cover with title and author, so every book looks like a book.
 */
@Composable
fun BookCover(
    title: String,
    authors: String,
    model: Any?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 4.dp,
    elevation: Dp = 3.dp,
    /** For covers the size of a thumbnail: a drawn cover then shows one letter instead of small print. */
    tiny: Boolean = false,
    /** Drawn as a book that is away (see Away.kt). What a screen reader hears of it is the caller's to say. */
    away: Boolean = false,
    /** Width to height of a cover. Null where the caller gives the cover its size. */
    ratio: Float? = 2f / 3f,
    /** In front of the painted wall: the page's colour, laid under the dashes of a cover that is away (see Away.kt). */
    backing: Color = Color.Unspecified,
    /** How bright the room is that the bookcase stands in (see [roomLight]). */
    room: Float = 1f,
    /** A ribbon hangs over its upper corner, or the mark of a chosen book is there: the title of a drawn cover begins below it. */
    ribbon: Boolean = false,
) {
    val shape = coverShape(cornerRadius)
    Box(
        modifier
            .awayLook(away, shape, backing)
            .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier)
            .then(if (elevation > 0.dp) Modifier.shadow(elevation, shape) else Modifier)
            .clip(shape),
    ) {
        GeneratedCover(title, authors, Modifier.fillMaxSize(), tiny, ribbon)
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // The crease where the cover meets the spine.
        Box(
            Modifier
                .fillMaxHeight()
                .width(7.dp)
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent))),
        )
        if (room < 1f) Box(Modifier.fillMaxSize().background(Night.copy(alpha = 1f - room)))
    }
}

/** The outline of a cover: nearly square at the spine, rounder at the fore-edge. */
fun coverShape(cornerRadius: Dp = 4.dp): Shape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = cornerRadius, bottomEnd = cornerRadius)

/**
 * A cover of cloth with its title printed on it. It is a picture and says nothing: whoever shows one prints the title
 * beside it or gives the picture its name, and a screen reader would read it twice.
 */
@Composable
fun GeneratedCover(title: String, authors: String, modifier: Modifier = Modifier, tiny: Boolean = false, ribbon: Boolean = false) {
    val base = remember(title) { bookColor(title) }
    val ink = remember(base) { contentColorOn(base) }
    if (tiny) {
        Box(modifier.clearAndSetSemantics { }.background(Brush.verticalGradient(listOf(base, lerpDark(base, 0.22f)))), contentAlignment = Alignment.Center) {
            Text(remember(title) { initialOf(title) }, color = ink.copy(alpha = 0.9f), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        return
    }
    val measurer = rememberTextMeasurer(cacheSize = 4)
    Spacer(
        modifier
            .clearAndSetSemantics { }
            .drawWithCache {
                val print = CoverPrint(this, measurer, title, authors, ink, ribbon)
                val cloth = Brush.verticalGradient(listOf(base, lerpDark(base, 0.22f)))
                onDrawBehind {
                    drawRect(cloth)
                    print.draw(this)
                }
            },
    )
}

/**
 * What a cover the size of a thumbnail shows of its [title]: the first letter or figure, not the mark before it. Where
 * there is none it is the first sign, and all of that: a heart can be made of two.
 */
internal fun initialOf(title: String): String {
    val first = title.codePoints().filter { Character.isLetterOrDigit(it) }.findFirst()
    if (first.isPresent) return String(Character.toChars(first.asInt)).uppercase()
    val text = title.trim()
    return text.take(BreakIterator.getCharacterInstance().apply { setText(text) }.next().coerceAtLeast(0))
}

/** Covers from this width on have their print in full size. On smaller ones it is closer, down to a width of [SMALL_COVER]. */
private const val LARGE_COVER = 90f
private const val SMALL_COVER = 52f

/** The title of a large cover and of a small one, and how small it may get so that its longest word fits, all in sp. */
private const val LARGE_TITLE = 12f
private const val SMALL_TITLE = 9.5f
private const val SMALLEST_TITLE = 7f

/** On a cover, which stays as large as it is, the reader's letter size counts up to this. */
private const val LARGEST_LETTERS = 1.3f

/** What is printed on a cover of cloth: a frame, the title with a short line under it, and the authors at its foot. */
private class CoverPrint(scope: CacheDrawScope, private val measurer: TextMeasurer, title: String, authors: String, private val ink: Color, ribbon: Boolean) {
    private val density = Density(scope.density, scope.fontScale.coerceAtMost(LARGEST_LETTERS))
    private val dp = scope.density
    private val w = scope.size.width / dp
    private val h = scope.size.height / dp

    /** 0 on a small cover, 1 on a large one. */
    private val grown = ((w - SMALL_COVER) / (LARGE_COVER - SMALL_COVER)).coerceIn(0f, 1f)
    private fun between(small: Float, large: Float) = small + (large - small) * grown
    private val left = between(8f, 14f)
    /** The room for the words, in whole pixels, as text is laid out. */
    private val across = ((w - left - between(6f, 10f)) * dp).toInt().coerceAtLeast(1)
    private val room = across / dp
    private val top = if (ribbon) between(22f, 26f) else between(14f, 12f)

    /** As many lines as there is room for above the lower edge of the frame, but no more than four. */
    private fun lines(size: Float) = ((h - top - between(4f, 6f) - 7f) / (size * 7f / 6f * density.fontScale)).toInt().coerceIn(1, 4)

    private fun measure(text: String, style: TextStyle, lines: Int) = measurer.measure(
        AnnotatedString(text), style, overflow = TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints.fixedWidth(across), density = density,
    )

    private fun titled(size: Float) = TextStyle(ink, size.sp, FontWeight.Bold, fontFamily = Serif, textAlign = TextAlign.Center, lineHeight = (size * 7f / 6f).sp)

    private val title: TextLayoutResult = run {
        val largest = between(SMALL_TITLE, LARGE_TITLE)
        val whole = measure(title, titled(largest), lines(largest))
        // Nearly every title fits as it is.
        if (!whole.breaksAWord()) whole
        else {
            val words = HashMap<String, Float>()
            fun wide(word: String, size: Float) = words.getOrPut(word) { measurer.measure(AnnotatedString(word), titled(largest), density = density).size.width / dp } * size / largest
            // A width is not quite proportional to the size of the type: a hair of room is left for that, and it is looked at once more.
            val (text, size) = coverTitle(title, room - 0.7f, largest, ::wide)
            generateSequence(size) { it - 0.5f }.map { measure(text, titled(it), lines(it)) to it }.first { (print, at) -> at < SMALLEST_TITLE || !print.breaksAWord() }.first
        }
    }
    /** Whether one of the lines ends in the middle of a word, without a hyphen. */
    private fun TextLayoutResult.breaksAWord(): Boolean {
        val text = layoutInput.text
        return (0 until lineCount - 1).any { line -> partsAWord(text, getLineEnd(line)) }
    }

    private val line = top + this.title.size.height / dp + 4f
    private val authors: TextLayoutResult? = if (authors.isBlank()) null
    else measure(authors, TextStyle(ink.copy(alpha = 0.85f), between(7.5f, 9f).sp, fontFamily = Sans, textAlign = TextAlign.Center, lineHeight = between(9f, 11f).sp), 2).takeIf { line + 4f + it.size.height / dp + between(6f, 10f) <= h }

    fun draw(scope: DrawScope) = with(scope) {
        val from = Offset(between(7f, 9f) * dp, between(4f, 6f) * dp)
        drawRoundRect(ink, from + Offset(dp / 2f, dp / 2f), Size(size.width - from.x - between(4f, 6f) * dp - dp, size.height - 2 * from.y - dp), CornerRadius(1.5f * dp), Stroke(dp), alpha = 0.35f)
        drawText(title, topLeft = Offset(left * dp, top * dp))
        drawRect(ink, Offset((left + room / 2f - between(6f, 9f)) * dp, line * dp), Size(between(12f, 18f) * dp, dp), alpha = 0.5f)
        if (authors != null) drawText(authors, topLeft = Offset(left * dp, size.height - between(6f, 10f) * dp - authors.size.height))
    }
}

/** Whether [text] is in the middle of a word at [at]. Between the signs of a script that has no spaces a line may end anywhere. */
internal fun partsAWord(text: CharSequence, at: Int): Boolean =
    at in 1 until text.length && text[at - 1].isLetterOrDigit() && text[at].isLetterOrDigit() &&
        !Character.codePointBefore(text, at).standsAlone() && !Character.codePointAt(text, at).standsAlone()

/** Whether this is a sign of Chinese, Japanese, Thai or one of its neighbours, who write no spaces between their words. */
private fun Int.standsAlone(): Boolean = Character.isIdeographic(this) || Character.UnicodeScript.of(this) in Spaceless

private val Spaceless = setOf(
    Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.THAI,
    Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
)

/** A [word] in the pieces it has already: a line may also end after a hyphen that is there, and around each sign of a script without spaces. */
private fun piecesOf(word: String): List<String> {
    val pieces = mutableListOf<StringBuilder>()
    var goesOn = false
    word.codePoints().forEach { sign ->
        if (!goesOn || sign.standsAlone()) pieces += StringBuilder()
        pieces.last().appendCodePoint(sign)
        goesOn = sign != '-'.code && !sign.standsAlone()
    }
    return pieces.map { it.toString() }
}

/**
 * How a [title] is printed where only so much [room] is free: the text, in which a word may be parted, and its size. The type gets smaller from [largest]
 * down until the longest word fits. Where one does not even at the smallest, it is parted with a hyphen, and the type begins anew at its largest. [wide]
 * says how much a word takes at a size. The website does the same.
 */
internal fun coverTitle(title: String, room: Float, largest: Float, wide: (String, Float) -> Float): Pair<String, Float> {
    val sizes = generateSequence(largest) { it - 0.5f }.takeWhile { it >= SMALLEST_TITLE }.toList()
    // The words, each in the pieces it has already.
    val words = title.trim().split(Regex("\\s+")).map(::piecesOf)
    sizes.firstOrNull { size -> words.flatten().all { wide(it, size) <= room } }?.let { return title.trim() to it }
    // One hyphen in a word is better than two, also when the type has to be smaller for it.
    for (hyphens in 1..3) for (size in sizes) {
        val parted = words.map { word -> word.map { piece -> partedWord(piece, hyphens) { wide(it, size) <= room } } }
        if (parted.flatten().none { it == null }) return parted.joinToString(" ") { it.joinToString("") } to size
    }
    // Nothing helps: as many letters as there is room for.
    return words.joinToString(" ") { word -> word.joinToString("") { cutToFit(it) { piece -> wide(piece, SMALLEST_TITLE) <= room } } } to SMALLEST_TITLE
}

private fun cutToFit(word: String, fits: (String) -> Boolean): String {
    val pieces = mutableListOf<String>()
    var rest = word
    while (rest.length > 2 && !fits(rest)) {
        val most = (rest.length - 1 downTo 1).firstOrNull { fits(rest.take(it) + "-") } ?: 1
        pieces += rest.take(most) + "-"
        rest = rest.drop(most)
    }
    return (pieces + rest).joinToString("\n")
}

/** [word] parted with so many [hyphens] at the most, so that every piece [fits], as near to its middle as its syllables allow, or null where that cannot be done. */
private fun partedWord(word: String, hyphens: Int, fits: (String) -> Boolean): String? {
    if (fits(word)) return word
    if (hyphens == 0) return null
    val middle = word.length / 2f
    for (at in syllables(word).sortedBy { abs(it - middle) }) {
        val first = word.take(at) + "-"
        // What is left over of the hyphens goes to the end of the word.
        val second = if (fits(first)) partedWord(word.drop(at), hyphens - 1, fits) else null
        if (second != null) return first + "\n" + second
    }
    return null
}

private const val VOWELS = "aeiouyäöüàâáéèêëíîïóôúûæœ"
private val OneSound = listOf(
    "schl", "schm", "schn", "schr", "schw", "sch", "spr", "str", "bl", "br", "ch", "ck", "cl", "cr", "dr", "fl", "fr", "gl", "gr", "kl", "kr", "pf", "ph", "pl", "pr", "sh", "th", "tr",
)

/** Where a word may be parted: before the last consonant in front of a vowel, or before those that are spoken together. At least two letters stay on each side. */
internal fun syllables(word: String): List<Int> {
    val low = word.lowercase()
    return (2 until low.length).mapNotNull { vowel ->
        if (low[vowel] !in VOWELS || low[vowel - 1] in VOWELS || !low[vowel - 1].isLetter()) return@mapNotNull null
        val sound = OneSound.firstOrNull { low.startsWith(it, vowel - it.length) }?.length ?: 1
        (vowel - sound).takeIf { it >= 2 && low.length - it >= 2 && low[it - 1].isLetter() }
    }.distinct()
}

internal fun lerpDark(color: Color, amount: Float): Color = Color(
    red = color.red * (1 - amount),
    green = color.green * (1 - amount),
    blue = color.blue * (1 - amount),
    alpha = color.alpha,
)

internal fun lerpLight(color: Color, amount: Float): Color = Color(
    red = color.red + (1 - color.red) * amount,
    green = color.green + (1 - color.green) * amount,
    blue = color.blue + (1 - color.blue) * amount,
    alpha = color.alpha,
)
