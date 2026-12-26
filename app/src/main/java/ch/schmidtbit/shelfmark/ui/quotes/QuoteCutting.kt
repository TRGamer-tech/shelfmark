package ch.schmidtbit.shelfmark.ui.quotes

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.QuoteWithBook
import ch.schmidtbit.shelfmark.ui.paper.Cut
import ch.schmidtbit.shelfmark.ui.paper.Marked
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperMenuItem
import ch.schmidtbit.shelfmark.ui.paper.Pencil
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PrintedDots
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.StickyFlag
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.highlighterOf
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.ui.paper.tiltOf

// A quote as it lies on the desk: cut out of the page it stood on, with a scrap of the lines above and below
// it, marked with a pen, and a flag in the same colour stuck to its edge (PAGES.md, "Quotes").

/** The margins of the page a cutting is from. The lines around the passage reach a hair further. */
private const val INSIDE_LEFT = 24f
private const val INSIDE_RIGHT = 26f
private const val FURTHER = 2f

/** How much is left of the line above and of the one below, and which part of that line it is, all in dp. */
private const val SCRAP_ABOVE = 6f
private const val SCRAP_BELOW = 12f
private const val ABOVE_FROM = 14f
private const val BELOW_FROM = 1f

/** So much of what is above the middle of the first line grows with the letters: the scrap, the running head and half of the line. */
private const val TO_FIRST_LINE = SCRAP_ABOVE + 13f + 12.5f

/** The type of a passage: justified and with hyphens, as in a book, in the [language] of the book. */
internal fun passageStyle(language: String): TextStyle =
    // Android only parts words at the end of a line when it looks at the whole passage. Filled one line after the other they would have gaps instead.
    Print(18f, 25f, weight = 400).copy(textAlign = TextAlign.Justify, hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, localeList = LocaleList(language))

/** The cutting itself, with its flag [flagged] below its upper edge. [onOpenBook] is there where the page can lead to the book. */
@Composable
internal fun QuoteCutting(item: QuoteWithBook, flagged: Dp, modifier: Modifier, onEdit: () -> Unit, onOpenBook: (() -> Unit)?, onShare: () -> Unit, onDelete: () -> Unit) {
    val quote = item.quote
    val seed = remember(quote.id) { seedOf(quote.id) }
    val language = appLanguage()
    val around = linesAround(language)
    val (marker, flag) = highlighterOf(seed)
    // The flag lies over the paper and its light, and is turned with both.
    Box(Modifier.graphicsLayer { rotationZ = tiltOf(seed) }) {
        Slip(modifier, Paper.BOOK, cut = Cut(seed)) {
            Column(Modifier.fillMaxWidth()) {
                Scrap(around.above, seed, above = true)
                Column(Modifier.padding(start = INSIDE_LEFT.dp, end = INSIDE_RIGHT.dp)) {
                    RunningHead(item)
                    Marked(quote.text, marker, Modifier.fillMaxWidth(), id = seed, style = remember(item.bookLanguage, language) { passageStyle(languageOf(item.bookLanguage, language)) })
                    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        PencilNote(quote.note, Modifier.weight(1f))
                        PrintedDots(Icons.Rounded.MoreHoriz, stringResource(R.string.action_more), Modifier.offset(x = 8.dp).padding(start = 6.dp), drawn = 20.dp, tag = "quoteMenu") { close ->
                            @Composable
                            fun entry(@StringRes label: Int, icon: ImageVector, tag: String, onClick: () -> Unit) =
                                PaperMenuItem({ Text(stringResource(label)) }, { close(); onClick() }, Modifier.testTag(tag), { Icon(icon, contentDescription = null) })
                            entry(R.string.action_edit, Icons.Rounded.Edit, "quoteEdit", onEdit)
                            if (onOpenBook != null) entry(R.string.loan_open_book, Icons.AutoMirrored.Rounded.MenuBook, "quoteOpenBook", onOpenBook)
                            entry(R.string.action_share, Icons.Rounded.Share, "quoteShare", onShare)
                            entry(R.string.action_delete, Icons.Rounded.Delete, "quoteDelete", onDelete)
                        }
                    }
                }
                Scrap(around.below, seed, above = false, Modifier.under(5.dp))
            }
        }
        // It is stuck beside the first line, and that is further down with larger letters.
        StickyFlag(flag, Modifier.align(Alignment.TopEnd).offset(x = FLAG_OUT.dp, y = flagged + (TO_FIRST_LINE * (LocalDensity.current.fontScale - 1f)).dp))
    }
}

/** What the reader wrote beside a passage, in pencil and a little uphill. */
@Composable
internal fun PencilNote(note: String, modifier: Modifier = Modifier) {
    Text(
        note, modifier.graphicsLayer { rotationZ = -1.6f; transformOrigin = TransformOrigin(0f, 0.5f) },
        // Under a lamp the pencil has to be as dark as it can be to be read.
        color = inks().lead.copy(alpha = if (byNight()) 1f else 0.88f), style = Pencil(21f, 22f),
    )
}

/** Moves what is here [by] so much up under what stands above it, without leaving a gap below. */
private fun Modifier.under(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
}

/** The head of the page: its number at the outer edge, and which book it is from. A screen reader hears it as it would be said. */
@Composable
private fun RunningHead(item: QuoteWithBook) {
    val soft = inks().soft
    val page = item.quote.page
    val book = listOf(item.bookTitle, item.bookAuthors).filter { it.isNotBlank() }.joinToString(" · ")
    val said = listOfNotNull(book.takeIf { it.isNotBlank() }, if (page > 0) stringResource(R.string.quote_page, page) else null).joinToString(" · ")
    val number: @Composable RowScope.() -> Unit = { if (page > 0) Text(page.toString(), Modifier.alignByBaseline(), color = soft, style = Print(13f, 13f)) }
    Row(
        Modifier.fillMaxWidth().padding(top = 11.dp, bottom = 9.dp).clearAndSetSemantics { text = AnnotatedString(said) },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (numberAtLeft(page)) number()
        Row(Modifier.weight(1f).alignByBaseline(), horizontalArrangement = Arrangement.Center) {
            Text(book.uppercase(), Modifier.saidAs(book).fitted(), color = soft, style = Print(10.5f, 13f, spacing = 1.7f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        if (!numberAtLeft(page)) number()
    }
}

/**
 * What the scissors left of the line above a passage, or of the one below it: they went right through its letters. Nobody can read it, and a
 * screen reader does not hear of it. The edge the paper was cut along goes through it too, so it is put together once and kept.
 */
@Composable
private fun Scrap(words: String, seed: Int, above: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val ink = inks().ink
    // The lines around are as large as the passage.
    val letters = LocalDensity.current.fontScale
    val high = (if (above) SCRAP_ABOVE else SCRAP_BELOW) * letters
    val from = (if (above) ABOVE_FROM else BELOW_FROM) * letters
    Spacer(
        modifier.fillMaxWidth().height(high.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
            val line = measurer.measure(words, Print(18f, 25f, weight = 400).copy(color = ink), softWrap = false, maxLines = 1)
            // The edge at the top is the same however long the cutting is, and so is the one at the bottom, seen from there.
            val far = 1000f
            val (_, edge) = Cut(seed).points(size.width / density, far)
            val down = if (above) 0f else high - far
            val paper = Path().apply {
                edge.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * density, (p.y + down) * density) else lineTo(p.x * density, (p.y + down) * density) }
                close()
            }
            val left = (INSIDE_LEFT - FURTHER).dp.toPx()
            val right = size.width - (INSIDE_RIGHT - FURTHER).dp.toPx()
            onDrawBehind {
                clipRect(left, 0f, right, size.height) { clipPath(paper) { drawText(line, topLeft = Offset(left, -from.dp.toPx()), alpha = 0.86f, color = Color.Unspecified) } }
            }
        },
    )
}
