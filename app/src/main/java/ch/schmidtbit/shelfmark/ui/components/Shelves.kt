package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.ui.theme.Sans
import ch.schmidtbit.shelfmark.ui.theme.Serif
import ch.schmidtbit.shelfmark.util.FestivePhase
import kotlin.math.absoluteValue

/** Anything that can stand on a shelf: one of my books or a friend's. */
data class ShelfItem(
    val key: Long,
    val title: String,
    val authors: String,
    val cover: Any?,
    val pageCount: Int = 0,
    val format: BookFormat = BookFormat.UNKNOWN,
    /** Small coloured ribbon, e.g. for "currently reading" or "available to borrow". */
    val ribbon: Color? = null,
    /** Why the book is away, in words ("Lent to Bo"), or null for a book that is here. */
    val away: String? = null,
    /** Stands with its cover to the front in the spine view (see Book.standsFaceOut). */
    val faceOut: Boolean = false,
    /** A long press turns it, from its spine to its cover or back. */
    val canTurn: Boolean = false,
)

/** How deep the board is, and how much of that is its top, the rest is its front edge. */
private val BoardHeight = 15.dp
private const val BOARD_TOP = 0.42f

/**
 * The wooden board a row of books stands on, with the shadow it throws on the wall below.
 * At Christmas a string of lights hangs along its front edge.
 */
@Composable
fun ShelfBoard(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth()) {
        Board()
        if (festivePhase() == FestivePhase.CHRISTMAS) FairyLights(top = BoardHeight * BOARD_TOP, modifier = Modifier.matchParentSize())
    }
}

@Composable
private fun Board() {
    val c = LocalShelfColors.current
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(BoardHeight)
                .drawBehind {
                    val top = size.height * BOARD_TOP
                    drawRect(Brush.verticalGradient(listOf(c.woodLight, c.wood), endY = top), size = Size(size.width, top))
                    drawRect(
                        Brush.verticalGradient(listOf(c.wood, c.woodDark), startY = top, endY = size.height),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, size.height - top),
                    )
                    drawLine(Color.White.copy(alpha = 0.28f), Offset(0f, top), Offset(size.width, top), strokeWidth = 1.dp.toPx())
                    // Grain: a few long, uneven lines in the front edge of the board.
                    val grain = c.woodDark.copy(alpha = 0.22f)
                    var x = -size.width * 0.1f
                    var n = 0
                    while (x < size.width) {
                        val length = size.width * (0.18f + 0.11f * (n % 4))
                        val y = top + (size.height - top) * (0.25f + 0.22f * (n % 3))
                        // Kept inside the board: nothing is clipped here, and a short board has close ends.
                        drawLine(grain, Offset(x.coerceAtLeast(0f), y), Offset((x + length).coerceAtMost(size.width), y + 0.6.dp.toPx()), strokeWidth = 0.8.dp.toPx())
                        x += length * 0.72f
                        n++
                    }
                },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(9.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent))),
        )
    }
}


/** A run of books under one heading, e.g. everything on the "Reading" list. */
data class ShelfSection(
    val key: String,
    val items: List<ShelfItem>,
    /** Heading above the shelf, or null for a shelf without one. */
    val title: String? = null,
    /** Opens just this list when the heading is tapped. */
    val onOpen: (() -> Unit)? = null,
    /** Ornaments on this shelf, each standing after the given number of books. Only the spine view shows them. */
    val ornaments: List<Pair<Int, OrnamentKind>> = emptyList(),
    /** Opens the dialog for choosing ornaments. */
    val onDecorate: (() -> Unit)? = null,
    /** Shown on the bare board when the shelf has nothing on it. Without it an empty shelf is not drawn at all. */
    val emptyHint: String? = null,
)

/** What stands on a shelf in the spine view: a book by its spine, a book face out, or an ornament. */
internal sealed interface ShelfThing {
    val width: Float

    data class Spine(val item: ShelfItem) : ShelfThing {
        override val width get() = spineWidth(item.pageCount)
    }

    /** A book that shows its cover. It stands upright and holds its neighbours up as an ornament does. */
    data class Cover(val item: ShelfItem) : ShelfThing {
        override val width get() = faceOutWidth(item.title, item.format)
    }

    data class Deco(val kind: OrnamentKind) : ShelfThing {
        override val width get() = ornamentSize(kind).first
    }
}

/** The books and ornaments of a section in the order they stand, each book by its spine or by its cover. */
internal fun thingsOf(section: ShelfSection): List<ShelfThing> =
    arrange(section.items.size, section.ornaments).map { (isBook, index) ->
        if (!isBook) ShelfThing.Deco(section.ornaments[index].second)
        else section.items[index].let { if (it.faceOut) ShelfThing.Cover(it) else ShelfThing.Spine(it) }
    }

/** Puts every ornament behind the book it follows. Ornaments beyond the last book end up at the end. */
internal fun arrange(itemCount: Int, ornaments: List<Pair<Int, OrnamentKind>>): List<Pair<Boolean, Int>> {
    val out = ArrayList<Pair<Boolean, Int>>()
    val sorted = ornaments.withIndex().sortedBy { it.value.first }
    var next = 0
    for (i in 0..itemCount) {
        while (next < sorted.size && (sorted[next].value.first <= i || i == itemCount)) {
            out += false to sorted[next].index
            next++
        }
        if (i < itemCount) out += true to i
    }
    return out
}

/** How tall a book on a shelf is, by its spine or by its cover. Null for an ornament. */
internal fun ShelfThing.bookHeight(): Float? = when (this) {
    is ShelfThing.Spine -> spineHeight(item.title, item.format)
    is ShelfThing.Cover -> spineHeight(item.title, item.format)
    is ShelfThing.Deco -> null
}

/** The crease where [right] touches the book [left] of it: as high as the lower of the two. Zero where an ornament stands on either side. */
internal fun creaseBetween(left: ShelfThing?, right: ShelfThing): Float {
    val one = left?.bookHeight() ?: return 0f
    val other = right.bookHeight() ?: return 0f
    return minOf(one, other)
}

/** Where two books touch, a crease line this wide and this dark. */
internal const val CREASE_DP = 2f
internal const val CREASE_ALPHA = 0.30f

/** From the edge of the screen to the first cover of a row in the covers view. */
internal const val COVER_INSET_DP = CASE_INSIDE_DP + 10f

/** From the edge of the screen to the words of a heading: inside the compartment, with room for the label under them. */
internal const val HEADING_START_DP = CASE_INSIDE_DP + 6f + PLATE_ACROSS_DP
private const val HEADING_END_DP = CASE_INSIDE_DP + 4f

/**
 * A row of what stands in a compartment, on its board. [top]: the row is the first of its
 * compartment, below the underside of the board above.
 */
@Composable
private fun StandingRow(top: Boolean, inset: Float, spacing: Dp, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = inset.dp, end = inset.dp, top = ((if (top) UNDERSIDE_DP else 0f) + HEADROOM_DP).dp, bottom = STAND_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.Bottom,
        content = content,
    )
}

/**
 * A shelf with nothing on it yet: the board is there, and a few words say what it is waiting
 * for, on a label of paper, where they can be read.
 */
@Composable
private fun EmptyShelf(hint: String, sectionKey: String, top: Boolean, belowCrown: Boolean = false) {
    Compartment(seed = sectionKey.hashCode(), top = top, board = true, belowCrown = belowCrown) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = ROW_INSET_DP.dp, end = ROW_INSET_DP.dp, top = ((if (top) UNDERSIDE_DP else 0f) + HEADROOM_DP).dp, bottom = STAND_DP.dp)
                .height(96.dp)
                .testTag("emptyShelf_$sectionKey"),
            contentAlignment = Alignment.Center,
        ) {
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = quietInk(), textAlign = TextAlign.Center, modifier = Modifier.paperLabel())
        }
    }
}

/**
 * The top of the first compartment of a section: its name on a label of paper at the top left,
 * on the wall inside the compartment, and the button for ornaments at the top right. [closed]:
 * nothing follows it, so a board closes the compartment right below.
 */
@Composable
private fun ShelfHeading(section: ShelfSection, decorate: Boolean = false, closed: Boolean = false, belowCrown: Boolean = false) {
    val title = section.title ?: return
    Compartment(seed = section.key.hashCode() * 31 - 1, top = true, board = closed, belowCrown = belowCrown) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (section.onOpen != null) Modifier.clickable(onClick = section.onOpen) else Modifier)
                .padding(start = HEADING_START_DP.dp, end = HEADING_END_DP.dp, top = (UNDERSIDE_DP + 12f).dp, bottom = if (closed) (BOARD_DP + 12f).dp else 2.dp)
                .testTag("shelf_${section.key}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name of the shelf, how many are on it and where it leads, on one label on the wall.
            Row(Modifier.paperLabel(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    section.items.size.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                )
                if (section.onOpen != null) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = quietInk())
                }
            }
            if (decorate && section.onDecorate != null) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = section.onDecorate, modifier = Modifier.testTag("decorate_${section.key}")) {
                    Icon(Icons.Rounded.LocalFlorist, contentDescription = stringResource(R.string.ornament_title), tint = quietInk(), modifier = Modifier.paperLabel())
                }
            }
        }
    }
}

/** A section that has something to show in the bookcase: a heading, books, or the words of an empty shelf. */
private fun shows(section: ShelfSection, rows: Int): Boolean = section.title != null || rows > 0 || section.emptyHint != null

/**
 * Books standing face out on the boards of a bookcase, one group of compartments per section,
 * from its crown to its plinth.
 */
@Composable
fun CoverShelf(
    sections: List<ShelfSection>,
    onClick: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
) {
    // In front of the painted wall the dashes of a cover that is away lie on a strip of the page.
    val backing = if (LocalOnWall.current) MaterialTheme.colorScheme.background else Color.Unspecified
    val perspective = remember { Perspective() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = (maxWidth / 112.dp).toInt().coerceIn(3, 8)
        val prepared = remember(sections, columns) { sections.map { it to it.items.chunked(columns) }.filter { (section, rows) -> shows(section, rows.size) } }
        CompositionLocalProvider(LocalPerspective provides perspective) {
            LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize().eyeOf(perspective).testTag("coverShelf")) {
                if (header != null) item(key = "header") { header() }
                if (prepared.isNotEmpty()) item(key = "crown") { BookcaseCrown() }
                prepared.forEachIndexed { at, (section, rows) ->
                    val titled = section.title != null
                    // The first piece of the bookcase is under its crown.
                    val first = at == 0
                    if (titled) item(key = "heading_${section.key}") { ShelfHeading(section, closed = rows.isEmpty() && section.emptyHint == null, belowCrown = first) }
                    if (rows.isEmpty() && section.emptyHint != null) item(key = "empty_${section.key}") { EmptyShelf(section.emptyHint, section.key, top = !titled, belowCrown = first && !titled) }
                    items(rows.size, key = { "${section.key}_${rows[it].first().key}" }) { index ->
                        val row = rows[index]
                        val top = index > 0 || !titled
                        Compartment(seed = section.key.hashCode() * 31 + index, top = top, board = true, belowCrown = first && index == 0 && !titled) {
                            StandingRow(top, COVER_INSET_DP, 12.dp) {
                                row.forEachIndexed { column, item ->
                                    Box(Modifier.weight(1f).settleIn(index * 2 + column).topEdge()) {
                                        BookCover(
                                            title = item.title,
                                            authors = item.authors,
                                            model = item.cover,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .bookPress { onClick(item) }
                                                .semantics {
                                                    contentDescription = item.title
                                                    // There is no room for the words next to a cover, so they are only heard.
                                                    item.away?.let { stateDescription = it }
                                                },
                                            away = item.away != null,
                                            backing = backing,
                                        )
                                        item.ribbon?.let { Ribbon(it, Modifier.align(Alignment.TopEnd).padding(end = 8.dp)) }
                                    }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                if (prepared.isNotEmpty()) item(key = "plinth") { BookcasePlinth() }
            }
        }
    }
}

@Composable
private fun Ribbon(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(10.dp)
            .height(22.dp)
            .clip(RoundedCornerShape(bottomStart = 5.dp, bottomEnd = 5.dp))
            .background(color),
    )
}

/** Width of a spine in dp. Thick books get thick spines. */
internal fun spineWidth(pageCount: Int): Float =
    if (pageCount <= 0) 34f else 24f + pageCount.coerceIn(60, 1000) / 1000f * 36f

/** Height of a spine in dp, varied a little per title so the row looks like a real shelf. */
internal fun spineHeight(title: String, format: BookFormat): Float =
    146f + (title.hashCode().absoluteValue % 5) * 6f + if (format == BookFormat.HARDCOVER) 12f else 0f

/** Width in dp of a book that stands face out: its cover, as tall as its spine would be. */
internal fun faceOutWidth(title: String, format: BookFormat): Float = spineHeight(title, format) * 2f / 3f

/** Breaks a run of widths into rows that each fit [maxWidth]. Returns index ranges. */
internal fun packRows(widths: List<Float>, maxWidth: Float, gap: Float): List<IntRange> {
    val rows = mutableListOf<IntRange>()
    var start = 0
    var used = 0f
    widths.forEachIndexed { i, w ->
        val needed = if (i == start) w else used + gap + w
        if (i > start && needed > maxWidth) {
            rows += start until i
            start = i
            used = w
        } else {
            used = needed
        }
    }
    if (widths.isNotEmpty()) rows += start until widths.size
    return rows
}

/** How the last book of a row leans: by how many degrees, and how far its foot stands from the neighbour. */
internal data class Lean(val angle: Float, val offset: Float)

/**
 * Decides whether the last book of a row leans. It does whenever the shelf is not full and
 * there is a neighbour to lean on, as on a real shelf, where the last book never stands by
 * itself. (An ornament behind it holds the row up, a bookend for instance, and so does a
 * book that stands face out.) A book face out never leans itself. The angle differs from
 * shelf to shelf. The foot of the book stands just far enough out that its edge touches the
 * neighbour.
 */
internal fun leanOf(sectionKey: String, rowIndex: Int, row: List<ShelfThing>, available: Float): Lean? {
    val last = row.lastOrNull() as? ShelfThing.Spine ?: return null
    val neighbour = row.getOrNull(row.size - 2) as? ShelfThing.Spine ?: return null
    val mood = ((sectionKey.hashCode() * 31 + rowIndex) and 0x7fffffff)
    val angle = 5f + (mood % 5)
    val radians = Math.toRadians(angle.toDouble())
    val height = spineHeight(last.item.title, last.item.format)
    val neighbourHeight = spineHeight(neighbour.item.title, neighbour.item.format)
    // Against a taller neighbour the top corner touches, against a shorter one the edge rests on its corner.
    val offset = minOf(height * Math.sin(radians), neighbourHeight * Math.tan(radians)).toFloat()
    val used = row.sumOf { it.width.toDouble() }.toFloat() + 2f * (row.size - 1)
    return if (available - used >= offset + 2f) Lean(angle, offset) else null
}

/**
 * Books standing spine out in a bookcase, the way they do on a real shelf, except those turned
 * to show their cover. A long press on a book that [ShelfItem.canTurn] hands it to [onTurn].
 */
@Composable
fun SpineShelf(
    sections: List<ShelfSection>,
    onClick: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
    onTurn: (ShelfItem) -> Unit = {},
) {
    val turnOut = stringResource(R.string.book_face_out)
    val turnBack = stringResource(R.string.book_face_out_back)
    // A long press is something a screen reader cannot do by touch: it is offered by name instead.
    fun Modifier.press(item: ShelfItem): Modifier {
        if (!item.canTurn) return bookPress { onClick(item) }
        val label = if (item.faceOut) turnBack else turnOut
        return bookPress(onLongClick = { onTurn(item) }, onLongClickLabel = label) { onClick(item) }
            .semantics { customActions = listOf(CustomAccessibilityAction(label) { onTurn(item); true }) }
    }
    val look = rememberBookcase()
    val perspective = remember { Perspective() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val available = rowRoom(maxWidth.value)
        val prepared = remember(sections, available) {
            sections.map { section ->
                val things = thingsOf(section)
                Triple(section, things, packRows(things.map { it.width }, available, gap = 2f))
            }.filter { (section, _, rows) -> shows(section, rows.size) }
        }
        CompositionLocalProvider(LocalPerspective provides perspective) {
            LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize().eyeOf(perspective).testTag("spineShelf")) {
                if (header != null) item(key = "header") { header() }
                if (prepared.isNotEmpty()) item(key = "crown") { BookcaseCrown() }
                prepared.forEachIndexed { at, (section, things, rows) ->
                    val titled = section.title != null
                    // The first piece of the bookcase is under its crown.
                    val first = at == 0
                    if (titled) item(key = "heading_${section.key}") { ShelfHeading(section, decorate = true, closed = rows.isEmpty() && section.emptyHint == null, belowCrown = first) }
                    if (rows.isEmpty() && section.emptyHint != null) item(key = "empty_${section.key}") { EmptyShelf(section.emptyHint, section.key, top = !titled, belowCrown = first && !titled) }
                    items(rows.size, key = { "${section.key}_row$it" }) { index ->
                        val row = rows[index]
                        val lean = remember(section.key, index, things, available) { leanOf(section.key, index, row.map { things[it] }, available) }
                        val top = index > 0 || !titled
                        Compartment(seed = section.key.hashCode() * 31 + index, top = top, board = true, belowCrown = first && index == 0 && !titled) {
                            StandingRow(top, ROW_INSET_DP, 2.dp) {
                                for (i in row) {
                                    val place = Modifier.settleIn(index * 3 + (i - row.first))
                                    val leaning = lean != null && i == row.last
                                    // The last book of a shelf that is not full leans on its neighbour and touches it only at its corner.
                                    val crease = if (leaning) 0f else creaseBetween(if (i > row.first) things[i - 1] else null, things[i])
                                    when (val thing = things[i]) {
                                        is ShelfThing.Spine ->
                                            if (leaning) {
                                                Box(place.padding(start = lean!!.offset.dp)) {
                                                    Spine(
                                                        thing.item,
                                                        look,
                                                        Modifier
                                                            .graphicsLayer {
                                                                rotationZ = -lean.angle
                                                                transformOrigin = TransformOrigin(0f, 1f)
                                                            }
                                                            .press(thing.item)
                                                            .testTag("leaning"),
                                                        lean = lean.angle,
                                                    )
                                                }
                                            } else {
                                                Spine(thing.item, look, place.press(thing.item), crease = crease)
                                            }
                                        is ShelfThing.Cover -> FaceOut(thing.item, place, Modifier.press(thing.item), crease)
                                        is ShelfThing.Deco -> {
                                            val name = stringResource(thing.kind.labelRes())
                                            OrnamentView(thing.kind, place.ornamentShadows(thing.kind).semantics { contentDescription = name })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (prepared.isNotEmpty()) item(key = "plinth") { BookcasePlinth() }
            }
        }
    }
}

/** The crease where a book touches the one left of it: [height] high from its foot, in the gap between the two. */
private fun DrawScope.crease(height: Float) {
    if (height <= 0f) return
    val wide = CREASE_DP.dp.toPx()
    val high = height.dp.toPx().coerceAtMost(size.height)
    drawRect(Color.Black.copy(alpha = CREASE_ALPHA), Offset(-wide, size.height - high), Size(wide, high))
}

/** The pages of a closed book, seen past its cover or from above: cream, a little dimmer on a dark shelf or wall. */
internal val PagesLight = Color(0xFFEFE6D2)
internal val PagesDark = Color(0xFFCFC4AC)

/**
 * The top of a book standing on a board below the eye, seen from above, [depth] deep, over its
 * own top edge: the page edges in [pages] between the two boards of its cover in [cover], with
 * fine lines between the leaves, a little darker at the back. It reaches down behind the round
 * corners of a spine, so that no gap shows there.
 */
private fun DrawScope.bookTop(depth: Float, cover: Color, pages: Color) {
    if (depth <= 0f) return
    val w = size.width
    val board = 1.dp.toPx()
    val under = 3.dp.toPx()
    drawRect(cover, Offset(0f, -depth), Size(w, depth + under))
    drawRect(pages, Offset(board, -depth), Size(w - 2 * board, depth + under))
    val leaves = if (w >= 40.dp.toPx()) 3 else 2
    val thin = 0.5.dp.toPx()
    for (i in 1..leaves) {
        drawRect(Leaves.copy(alpha = 0.22f), Offset(board + (w - 2 * board) * i / (leaves + 1), -depth), Size(thin, depth + under))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.12f), Color.Transparent), startY = -depth, endY = 0f), Offset(0f, -depth), Size(w, depth))
}

/**
 * The top edge of a book that shows its cover, seen from above when its board is below the eye:
 * a strip of page cream as wide as the book, as deep as [bookTopDp] says. It needs [LocalTilt].
 */
@Composable
internal fun Modifier.topEdge(): Modifier {
    val tilt = LocalTilt.current
    val pages = if (LocalWall.current.dark) PagesDark else PagesLight
    return drawBehind {
        val depth = bookTopDp(tilt()).dp.toPx()
        if (depth > 0f) {
            drawRect(pages, Offset(0f, -depth), Size(size.width, depth + 1.dp.toPx()))
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.12f), Color.Transparent), startY = -depth, endY = 0f), Offset(0f, -depth), Size(size.width, depth))
        }
        shelfShadow(0f, size.width, size.height, tilt())
    }
}

/** How much of the pages shows along the right and the bottom of a book face out, in dp. */
internal const val PAGE_BLOCK_DP = 3f

/**
 * A book that shows its cover between the spines: its picture or the drawn cover, as tall as
 * its spine would be, with the ribbon of its list, and away when it is away. It is a closed
 * book: its pages show along the right and the bottom, and it throws its shadow as the spines
 * do. [press] is how it is taken out and turned; [crease] is how high it touches the book left of it.
 */
@Composable
private fun FaceOut(item: ShelfItem, place: Modifier, press: Modifier, crease: Float = 0f) {
    val pages = if (LocalShelfColors.current.dark) PagesDark else PagesLight
    val tilt = LocalTilt.current
    val wallPages = if (LocalWall.current.dark) PagesDark else PagesLight
    val shape = coverShape()
    Box(place.size(faceOutWidth(item.title, item.format).dp, spineHeight(item.title, item.format).dp).testTag("faceOut_${item.key}")) {
        Box(
            Modifier
                .fillMaxSize()
                .then(press)
                .awayLook(item.away != null, shape, backing = MaterialTheme.colorScheme.background)
                .drawBehind {
                    val seen = tilt()
                    crease(crease)
                    castShadow(size.width, size.height, 3.dp.toPx())
                    shelfShadow(0f, size.width, size.height, seen)
                    // Its top edge, the pages from above, as wide as the cover and its page block.
                    val depth = bookTopDp(seen).dp.toPx()
                    if (depth > 0f) drawRect(wallPages, Offset(0f, -depth), Size(size.width, depth + 1.dp.toPx()))
                    pageBlock(pages)
                }
                .drawWithContent {
                    drawContent()
                    coverLight(shape)
                }
                .semantics {
                    contentDescription = item.title
                    item.away?.let { stateDescription = it }
                },
        ) {
            BookCover(
                title = item.title,
                authors = item.authors,
                model = item.cover,
                modifier = Modifier.padding(end = PAGE_BLOCK_DP.dp, bottom = PAGE_BLOCK_DP.dp).fillMaxSize(),
                elevation = 0.dp,
                ratio = null,
            )
        }
        item.ribbon?.let { Ribbon(it, Modifier.align(Alignment.TopEnd).padding(end = (8 + PAGE_BLOCK_DP).dp)) }
    }
}

/** The fine lines between the leaves of a page block: a dark brown, as the edges of paper are. */
private val Leaves = Color(0xFF463219)

/**
 * The pages of a closed book face out: as large as the book, behind its cover and
 * [PAGE_BLOCK_DP] further right and down, so that they show along the right and at the foot,
 * rounded where the cover is. Two fine lines run along each, between the leaves.
 */
private fun DrawScope.pageBlock(pages: Color) {
    val block = PAGE_BLOCK_DP.dp.toPx()
    val w = size.width
    val h = size.height
    val round = CornerRadius(2.dp.toPx())
    val outline = Path().apply { addRoundRect(RoundRect(block, block, w, h, topRightCornerRadius = round, bottomRightCornerRadius = round)) }
    drawPath(outline, pages)
    val thin = 0.5.dp.toPx()
    clipPath(outline) {
        // Two and a half and one and a quarter dp in from the edge, the outer one fainter.
        listOf(2.5f to 0.30f, 1.25f to 0.22f).forEach { (from, alpha) ->
            val colour = Leaves.copy(alpha = alpha)
            drawRect(colour, Offset(w - from.dp.toPx(), block), Size(thin, h - block))
            drawRect(colour, Offset(block, h - from.dp.toPx()), Size(w - block, thin))
        }
    }
}

/**
 * The light on the cover of a book face out, which takes all but the last [PAGE_BLOCK_DP] at
 * the right and the bottom: a faint gloss where the lamp catches its upper left, and the
 * board of the cover a dp thicker at the spine, where it is hinged.
 */
private fun DrawScope.coverLight(shape: Shape) {
    val block = PAGE_BLOCK_DP.dp.toPx()
    val cover = Size(size.width - block, size.height - block)
    clipPath(Path().apply { addOutline(shape.createOutline(cover, layoutDirection, this@coverLight)) }) {
        // Across the cover at 45 degrees, from its upper left corner to its lower right one.
        val half = (cover.width + cover.height) / 4f
        val centre = Offset(cover.width / 2f, cover.height / 2f)
        drawRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.06f), 0.3f to Color.White.copy(alpha = 0.06f), 0.5f to Color.Transparent,
                start = centre - Offset(half, half), end = centre + Offset(half, half),
            ),
            size = cover,
        )
        drawRect(Color.Black.copy(alpha = 0.30f), size = Size(1.dp.toPx(), cover.height))
    }
}

/**
 * A book standing spine out. Its material follows from its title (see [spineStyleOf]): cloth
 * with a fine weave and bands at head and tail, leather with raised ribs and a stamped gold
 * title, a flat paperback with a glossy strip and a publisher's block, or a glossy jacket with
 * printed bands. Every title stands right on its spine, never on a box of its own, and the
 * author's surname stands at the foot where there is room for it. Every spine is round, has a
 * darker cap at its head (a paperback is flat), is a little faded at the top where the sun
 * reaches it, and throws its shadows. A book that leans by [lean] degrees stands on its corner;
 * [crease] is how high it touches the book left of it.
 */
@Composable
private fun Spine(item: ShelfItem, look: BookcaseLook, modifier: Modifier = Modifier, lean: Float = 0f, crease: Float = 0f) {
    val style = remember(item.title) { spineStyleOf(item.title) }
    val paint = remember(item.title, style) { spineLook(bookColor(item.title), style) }
    val width = spineWidth(item.pageCount)
    val height = spineHeight(item.title, item.format)
    val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
    // How its board is seen, asked while drawing: as the shelves scroll only this drawing follows.
    val tilt = LocalTilt.current
    val pages = if (LocalWall.current.dark) PagesDark else PagesLight
    Box(
        modifier
            .awayLook(item.away != null, shape, backing = MaterialTheme.colorScheme.background)
            .width(width.dp)
            .height(height.dp)
            .drawBehind {
                val seen = tilt()
                crease(crease)
                castShadow(size.width, size.height, 3.dp.toPx())
                if (lean == 0f) {
                    shelfShadow(0f, size.width, size.height, seen)
                } else {
                    // Back into the board's own direction: the book leans, the board does not.
                    rotate(lean, pivot = Offset(0f, size.height)) { footShadow(Offset(0f, size.height), size.width * 0.45f, seen) }
                }
                // Below the eye its top shows, leaning with it where it leans.
                bookTop(bookTopDp(seen).dp.toPx(), paint.colour, pages)
            }
            .clip(shape)
            .background(paint.colour)
            .drawBehind { spineSurface(style, paint, look.weave) }
            .semantics {
                contentDescription = item.title
                item.away?.let { stateDescription = it }
            },
    ) {
        SpineWords(item, style, paint, width, height)
        item.ribbon?.let {
            Box(Modifier.align(Alignment.TopCenter).size(width = 8.dp, height = 16.dp).clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)).background(it))
        }
    }
}

/** The title of a spine keeps this far from its head and from its foot, and this far from the surname. */
internal const val TITLE_INSET_DP = 20f
private const val NAME_GAP_DP = 5f

/** The size of a title on a spine, and of the surname: this much of it. */
private const val TITLE_SP = 11f
internal const val NAME_SIZE = 0.7f

/** A spine has to be this wide for the surname at its foot. */
internal const val NAME_MIN_WIDTH_DP = 18f

/** The printed bands of a jacket: where each begins and how long it is, in parts of the spine's height. */
internal const val JACKET_HEAD_FROM = 0.06f
internal const val JACKET_HEAD = 0.12f
internal const val JACKET_TAIL_FROM = 0.85f
internal const val JACKET_TAIL = 0.10f

/** The cap at the head of a spine: this high in its middle, a shallow curve, and this dark. */
internal const val HEAD_CAP_DP = 4f
private const val HEAD_CAP_ALPHA = 0.28f

/**
 * Where the surname ends, along a spine of [style] that is [height] dp tall: just above its
 * tail band, above the lower ribs, above the publisher's block, or above the printed band.
 */
internal fun surnameFoot(style: SpineStyle, height: Float): Float = when (style) {
    SpineStyle.CLOTH -> height - 12f - 3f
    SpineStyle.LEATHER -> height - 14.5f - 3f
    SpineStyle.PAPERBACK -> height - 17f - 3f
    SpineStyle.JACKET -> height * JACKET_TAIL_FROM - 3f
}

/**
 * Where the words go along a spine, in dp from its head: the title within [titleLength] from
 * [TITLE_INSET_DP], and the surname, [nameLength] long, from [nameAt], or nowhere.
 */
internal data class SpineWordsPlace(val titleLength: Float, val nameAt: Float?, val nameLength: Float)

/** The title and the surname of a spine with ink [ink]: stamped into leather, sitting in everything else. */
private fun spineTextStyles(ink: Color, style: SpineStyle, density: Density): Pair<TextStyle, TextStyle> {
    // A shadow below the letters, as the title reads: one dp, dark and sharp on leather, soft elsewhere.
    val shadow = with(density) {
        if (style == SpineStyle.LEATHER) Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1.dp.toPx()), 0f)
        else Shadow(Color.Black.copy(alpha = 0.25f), Offset(0f, 1.dp.toPx()), 1.dp.toPx())
    }
    val title = TextStyle(color = ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = TITLE_SP.sp, lineHeight = 13.sp, shadow = shadow)
    val name = TextStyle(
        color = ink.copy(alpha = 0.85f), fontFamily = Sans, fontWeight = FontWeight.Bold,
        fontSize = (TITLE_SP * NAME_SIZE).sp, lineHeight = (13f * NAME_SIZE).sp, letterSpacing = 0.2.sp, shadow = shadow,
    )
    return title to name
}

/**
 * Decides where the words of a spine go. The surname stands at the foot only where the spine
 * is wide enough and the title still fits above it in full; otherwise it is left out and the
 * title has the whole spine, as it always had.
 */
internal fun placeWords(
    measurer: TextMeasurer, density: Density, title: String, surname: String?, styles: Pair<TextStyle, TextStyle>,
    lines: Int, style: SpineStyle, width: Float, height: Float,
): SpineWordsPlace {
    val plain = SpineWordsPlace(height - 2 * TITLE_INSET_DP, null, 0f)
    if (surname == null || width < NAME_MIN_WIDTH_DP) return plain
    with(density) {
        val name = measurer.measure(surname, styles.second, maxLines = 1, softWrap = false)
        val nameLength = name.size.width.toDp().value + 1f
        val nameAt = surnameFoot(style, height) - nameLength
        val titleLength = nameAt - NAME_GAP_DP - TITLE_INSET_DP
        if (titleLength <= 0f || name.size.height > width.dp.toPx()) return plain
        val laid = measurer.measure(
            title, styles.first, overflow = TextOverflow.Ellipsis, maxLines = lines,
            constraints = Constraints(maxWidth = titleLength.dp.roundToPx().coerceAtLeast(0), maxHeight = width.dp.roundToPx()),
        )
        val cut = laid.hasVisualOverflow || (laid.lineCount > 0 && laid.isLineEllipsized(laid.lineCount - 1))
        return if (cut) plain else SpineWordsPlace(titleLength, nameAt, nameLength)
    }
}

/** The title down the spine, and the surname at its foot where it has room. Only the title is heard: it is the book's name. */
@Composable
private fun BoxScope.SpineWords(item: ShelfItem, style: SpineStyle, paint: SpineLook, width: Float, height: Float) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val styles = remember(paint.ink, style, density) { spineTextStyles(paint.ink, style, density) }
    val lines = if (width >= 44f) 2 else 1
    val surname = remember(item.authors) { surnameOf(item.authors) }
    val place = remember(item.title, surname, styles, lines, width, height, density) {
        placeWords(measurer, density, item.title, surname, styles, lines, style, width, height)
    }
    Box(
        Modifier.align(Alignment.TopCenter).padding(top = TITLE_INSET_DP.dp).fillMaxWidth().height(place.titleLength.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(item.title, style = styles.first, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.vertical())
    }
    if (surname != null && place.nameAt != null) {
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = place.nameAt.dp).fillMaxWidth().height(place.nameLength.dp).testTag("surname"),
            contentAlignment = Alignment.Center,
        ) {
            Text(surname, style = styles.second, maxLines = 1, softWrap = false, modifier = Modifier.vertical().clearAndSetSemantics { })
        }
    }
}

/** How a spine is round: dark at its left edge, a highlight at 30 % of its width, darker still at its right edge. */
private val RoundStops = arrayOf(
    0f to Color.Black.copy(alpha = 0.30f),
    0.14f to Color.Black.copy(alpha = 0f),
    0.15f to Color.White.copy(alpha = 0f),
    0.30f to Color.White.copy(alpha = SPINE_HIGHLIGHT),
    0.50f to Color.White.copy(alpha = 0f),
    0.51f to Color.Black.copy(alpha = 0f),
    1f to Color.Black.copy(alpha = 0.35f),
)

/** What a spine is made of, drawn over its colour and under its title: its material, its roundness, its gloss and its head. */
private fun DrawScope.spineSurface(style: SpineStyle, paint: SpineLook, weave: Brush) {
    val w = size.width
    val h = size.height
    fun band(top: Float, height: Float, alpha: Float) = drawRect(paint.ink.copy(alpha = alpha), Offset(0f, top.dp.toPx()), Size(w, height.dp.toPx()))
    when (style) {
        SpineStyle.CLOTH -> {
            drawRect(weave)
            band(9f, 2f, 0.45f)
            band(13f, 1f, 0.30f)
            band(h.toDp().value - 12f, 2f, 0.45f)
        }
        SpineStyle.LEATHER -> {
            // Raised ribs: the light catches their upper side, the lower one is in shade.
            val one = 1.dp.toPx()
            listOf(6.5.dp.toPx(), 12.5.dp.toPx(), h - 14.5.dp.toPx(), h - 8.5.dp.toPx()).forEach { y ->
                drawRect(Color.White.copy(alpha = 0.26f), Offset(0f, y), Size(w, one))
                drawRect(Color.Black.copy(alpha = 0.32f), Offset(0f, y + one), Size(w, one))
            }
        }
        SpineStyle.PAPERBACK -> {
            // Where the publisher's sign would be: a small printed outline below the surname, not a
            // filled patch, so it never reads as a light box on the spine.
            val blockWidth = maxOf(w * 0.5f, 10.dp.toPx()).coerceAtMost(w - 6.dp.toPx())
            val blockHeight = 7.dp.toPx()
            val stroke = 1.dp.toPx()
            drawRoundRect(
                paint.ink.copy(alpha = 0.5f),
                Offset((w - blockWidth) / 2f + stroke / 2f, h - 8.dp.toPx() - blockHeight + stroke / 2f),
                Size(blockWidth - stroke, blockHeight - stroke),
                CornerRadius(2.dp.toPx()),
                style = Stroke(stroke),
            )
        }
        SpineStyle.JACKET -> {
            // The printed bands of the jacket, at its head and its foot.
            val printed = paint.band ?: paint.colour
            drawRect(printed, Offset(0f, h * JACKET_HEAD_FROM), Size(w, h * JACKET_HEAD))
            drawRect(printed, Offset(0f, h * JACKET_TAIL_FROM), Size(w, h * JACKET_TAIL))
        }
    }
    // Round: shaded towards both edges, with a fine lighter line at the very left one.
    drawRect(Brush.horizontalGradient(*RoundStops, startX = 0f, endX = w))
    drawRect(Color.White.copy(alpha = 0.20f), size = Size(1.dp.toPx(), h))
    when (style) {
        SpineStyle.PAPERBACK -> {
            val left = 2.dp.toPx()
            val strip = 4.dp.toPx()
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent), startX = left, endX = left + strip),
                Offset(left, 0f),
                Size(strip, h),
            )
        }
        SpineStyle.JACKET -> {
            // A jacket is glossy: a soft strip of light at a quarter of its width.
            val strip = w * 0.22f
            val left = w * 0.25f - strip / 2f
            drawRect(
                Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0f)), startX = left, endX = left + strip),
                Offset(left, 0f),
                Size(strip, h),
            )
        }
        else -> Unit
    }
    // The head, a darker cap with a shallow curve, and on cloth and leather the head band under it. A paperback is flat.
    if (style != SpineStyle.PAPERBACK) head(band = style == SpineStyle.CLOTH || style == SpineStyle.LEATHER)
    // The top of a spine fades in the sun: a little lighter over the top part.
    val faded = h * 0.08f
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent), endY = faded), size = Size(w, faded))
}

/** The cap at the head of a spine, [HEAD_CAP_DP] deep in its middle; with [band], the light line of the head band under it. */
private fun DrawScope.head(band: Boolean) {
    val w = size.width
    val cap = HEAD_CAP_DP.dp.toPx()
    val edge = cap * 0.55f
    // A quadratic curve through the middle at its control point's height halfway: there it is [cap] deep.
    val dip = 2f * cap - edge
    val outline = Path().apply {
        moveTo(0f, 0f)
        lineTo(w, 0f)
        lineTo(w, edge)
        quadraticTo(w / 2f, dip, 0f, edge)
        close()
    }
    drawPath(outline, Color.Black.copy(alpha = HEAD_CAP_ALPHA))
    if (band) {
        val line = 1.dp.toPx()
        val under = Path().apply {
            moveTo(0f, edge + line / 2f)
            quadraticTo(w / 2f, dip + line / 2f, w, edge + line / 2f)
        }
        drawPath(under, Color.White.copy(alpha = 0.22f), style = Stroke(line))
    }
}

/** Lays the content out rotated by 90 degrees so text runs down the spine. */
private fun Modifier.vertical(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(
        Constraints(
            minWidth = constraints.minHeight,
            maxWidth = constraints.maxHeight,
            minHeight = constraints.minWidth,
            maxHeight = constraints.maxWidth,
        ),
    )
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer(
            x = -(placeable.width / 2 - placeable.height / 2),
            y = -(placeable.height / 2 - placeable.width / 2),
        ) { rotationZ = 90f }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
