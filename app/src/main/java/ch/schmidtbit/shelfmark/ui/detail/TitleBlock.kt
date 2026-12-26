package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.isAudio
import ch.schmidtbit.shelfmark.ui.awayWords
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.contentColorOn
import ch.schmidtbit.shelfmark.ui.components.coverShape
import ch.schmidtbit.shelfmark.ui.components.formatDuration
import ch.schmidtbit.shelfmark.ui.components.lerpDark
import ch.schmidtbit.shelfmark.ui.coverModel
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.paper.Corners
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.PaperMenuItem
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PrintedDots
import ch.schmidtbit.shelfmark.ui.paper.PrintedSign
import ch.schmidtbit.shelfmark.ui.paper.Shade
import ch.schmidtbit.shelfmark.ui.paper.ShadowPicture
import ch.schmidtbit.shelfmark.ui.paper.Shades
import ch.schmidtbit.shelfmark.ui.paper.inks

// What stands first on the page of a book, as on a title page: a plate with its cover, what it is called and who
// wrote it, where and when it came out, and three signs to press.

/** The plate, and from there to the words. */
private const val PLATE_WIDE = 98f
private const val PLATE_HIGH = 147f
private val PLATE_TO_WORDS = 14.dp

/** From the upper edge of the plate to the lower edge of the signs beside it. */
private val BLOCK_HIGH = 149.dp

/** A title is as large as this, and gets smaller until it takes three lines. Below the smallest it takes as many as it needs, up to the most. */
private const val TITLE_LARGEST = 40
private const val TITLE_SMALLEST = 24
private const val TITLE_LINES = 3
private const val TITLE_MOST_LINES = 7

/** Down to this a title gets still smaller, where otherwise a word of it would be broken in two. */
private const val WORD_SMALLEST = 16

private val AuthorInk = Color(0xFF5A3A20)
private val PlateShade = Shades(Color(40, 22, 5), Shade(0.8f, 1.6f, 1f, 0.42f), Shade(2f, 4f, 3.5f, 0.26f))

@Composable
internal fun TitleBlock(book: Book, onFavourite: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val inks = inks()
    // On its own page a book that is away looks as it does on the shelf, and says why in words,
    // which is also what a screen reader hears.
    val away = awayWords(LocalResources.current, book)
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(PLATE_TO_WORDS)) {
        Plate(book, away != null)
        Column(Modifier.weight(1f).heightIn(min = BLOCK_HIGH), verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.padding(top = 2.dp)) {
                FittingText(
                    book.title, { size -> Print(size, size, weight = 600, spacing = 0.2f) }, TITLE_LARGEST, TITLE_SMALLEST, TITLE_LINES, TITLE_MOST_LINES,
                    Modifier.semantics { heading() }.testTag("bookTitle"), inks.ink,
                )
                if (book.subtitle.isNotBlank()) Text(book.subtitle, Modifier.padding(top = 3.dp), color = inks.soft, style = Print(15f, 18f))
                if (book.authors.isNotBlank()) Text(book.authors, Modifier.padding(top = 4.dp), color = AuthorInk, style = Print(18f, 22f, italic = true))
                val imprint = imprintOf(book)
                if (imprint.isNotEmpty() || away != null) Spacer(Modifier.padding(top = 9.dp, bottom = 8.dp).size(44.dp, 1.dp).background(Color(80, 55, 30).copy(alpha = 0.5f)))
                imprint.forEach { Text(it, color = inks.soft, style = Print(13.5f, 17f)) }
                if (away != null) Text(away, Modifier.testTag("bookAway"), color = inks.red, style = Print(13.5f, 17f, weight = 600))
            }
            Row(Modifier.offset(x = (-2).dp).padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val on = book.favorite
                PrintedSign(
                    if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(R.string.book_favorite), onFavourite,
                    Modifier.testTag("favourite").semantics { toggleableState = ToggleableState(on) }, tint = if (on) HeartRed else inks.soft,
                )
                PrintedSign(Icons.Rounded.Edit, stringResource(R.string.action_edit), onEdit, Modifier.testTag("editBook"))
                PrintedDots(Icons.Rounded.MoreVert, stringResource(R.string.action_more), tag = "bookMenu") { close ->
                    PaperMenuItem({ Text(stringResource(R.string.book_delete)) }, { close(); onDelete() }, Modifier.testTag("bookMenuDelete"), { Icon(Icons.Rounded.Delete, contentDescription = null) })
                }
            }
        }
    }
}

private val HeartRed = Color(0xFFC0352A)

/** Who published a book and when, and how long it is in which binding. What nobody knows is left out. */
@Composable
private fun imprintOf(book: Book): List<String> {
    val length = book.pageCount.takeIf { it > 0 }?.let { if (book.isAudio) formatDuration(it) else pluralStringResource(R.plurals.pages_count, it, it) }
    val format = if (book.format == BookFormat.UNKNOWN) null else stringResource(book.format.labelRes())
    return listOf(
        listOf(book.publisher, book.publishedYear).filter { it.isNotBlank() }.joinToString(" · "),
        listOfNotNull(length, format).joinToString(", "),
    ).filter { it.isNotBlank() }
}

/**
 * The cover as a plate in the book. A photograph stands on the page as it is; without one there is the cover drawn on cloth, as on the shelf. A book that
 * is [away] is only the outline of itself, and throws no shadow.
 */
@Composable
internal fun Plate(book: Book, away: Boolean) {
    val model = book.coverModel()
    val shadow = if (away) Modifier else Modifier.drawWithCache {
        val picture = ShadowPicture.of(PlateShade, Corners(2f), PLATE_WIDE, PLATE_HIGH, density)
        val line = 0.6.dp.toPx()
        onDrawBehind {
            drawIntoCanvas { picture.draw(it.nativeCanvas, size.width, size.height) }
            drawRoundRect(Color.Black, Offset(-line, -line), Size(size.width + 2 * line, size.height + 2 * line), CornerRadius(2.dp.toPx()), alpha = 0.35f)
        }
    }
    Box(Modifier.size(PLATE_WIDE.dp, PLATE_HIGH.dp).then(shadow).testTag("bookCover")) {
        if (model == null && !away) ClothPlate(book.title, book.authors)
        else BookCover(book.title, book.authors, model, Modifier.fillMaxSize(), cornerRadius = 2.5.dp, elevation = 0.dp, away = away, ratio = null)
    }
}

/** The cover drawn on cloth, larger than on the shelf: a frame, the title in it and the author at its foot. */
@Composable
private fun ClothPlate(title: String, authors: String) {
    val cloth = remember(title) { bookColor(title) }
    val ink = remember(cloth) { contentColorOn(cloth) }
    Box(
        Modifier.fillMaxSize().clip(coverShape(2.5.dp)).background(
            Brush.linearGradient(0f to lerpDark(cloth, 0.34f), 0.03f to lerpDark(cloth, 0.34f), 0.06f to cloth, 0.60f to lerpDark(cloth, 0.10f), 1f to lerpDark(cloth, 0.21f)),
        ),
    ) {
        Box(Modifier.fillMaxSize().padding(start = 11.dp, top = 8.dp, end = 7.dp, bottom = 8.dp).border(1.dp, ink.copy(alpha = 0.5f)))
        // What is printed on a cover does not grow with the letters of the page.
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
            FittingText(title, { size -> Cover(size, size * 1.12f) }, 19, 10, 4, 5, Modifier.padding(start = 16.dp, end = 12.dp, top = 21.dp).fillMaxWidth(), ink, TextAlign.Center)
            if (authors.isNotBlank()) Text(
                authors, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 12.dp, bottom = 16.dp).fillMaxWidth(),
                color = ink.copy(alpha = 0.92f), style = Label(9f, 11f, spacing = 0f), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** [text] as large as it may be: from [largest] down to [smallest] until it takes no more than [lines]; after that it takes up to [most] of them. No word is broken as long as that can be helped. */
@Composable
internal fun FittingText(
    text: String, style: (Float) -> TextStyle, largest: Int, smallest: Int, lines: Int, most: Int, modifier: Modifier = Modifier, colour: Color = Color.Unspecified, align: TextAlign = TextAlign.Start,
) {
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer(cacheSize = 2)
        val size = remember(text, width, density, largest, smallest) {
            // With large letters the smallest is meant as it is seen: otherwise a title would fill the whole page.
            val low = smallest / density.fontScale.coerceAtLeast(1f)
            fun fits(size: Float, inLines: Int): Boolean {
                val laid = measurer.measure(text, style(size), constraints = Constraints(maxWidth = width), density = density)
                return laid.lineCount <= inLines && laid.multiParagraph.intrinsics.minIntrinsicWidth <= width
            }
            generateSequence(largest.toFloat()) { it - 1f }.takeWhile { it >= low }.firstOrNull { fits(it, lines) }
                ?: generateSequence(low) { it - 1f }.takeWhile { it >= minOf(low, WORD_SMALLEST / density.fontScale.coerceAtLeast(1f)) }.firstOrNull { fits(it, most) }
                ?: low
        }
        Text(text, Modifier.fillMaxWidth(), color = colour, style = style(size), textAlign = align, maxLines = most, overflow = TextOverflow.Ellipsis)
    }
}
