package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.stringResource
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import ch.schmidtbit.shelfmark.ui.theme.Serif
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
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
 * In the festive season a string of lights hangs along its front edge.
 */
@Composable
fun ShelfBoard(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth()) {
        Board()
        if (LocalFestive.current != null) FairyLights(top = BoardHeight * BOARD_TOP, modifier = Modifier.matchParentSize())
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

@Composable
fun ShelfRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val back = LocalShelfColors.current.shelfBack
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, back)))
                .drawBehind {
                    // The corner where the back wall meets the board is the darkest place of a shelf.
                    val depth = 16.dp.toPx()
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.16f)), startY = size.height - depth, endY = size.height),
                        topLeft = Offset(0f, size.height - depth),
                        size = Size(size.width, depth),
                    )
                }
                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.Bottom,
            content = content,
        )
        ShelfBoard()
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

/** A shelf with nothing on it yet: the board is there, and a few words say what it is waiting for. */
@Composable
private fun EmptyShelf(hint: String, sectionKey: String) {
    ShelfRow {
        Box(Modifier.fillMaxWidth().height(96.dp).testTag("emptyShelf_$sectionKey"), contentAlignment = Alignment.Center) {
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/**
 * The same in the bookcase: an empty bay. The wall is a picture, so the words are on a slip
 * pinned to it, in the colour of a card and as readable as on one. Like everything in front
 * of the wall it throws a shadow, and it is narrow enough to leave the wall to be seen.
 */
@Composable
private fun EmptyBay(hint: String, sectionKey: String, look: BookcaseLook) {
    Bay(seed = sectionKey.hashCode(), look = look, under = false, last = true) {
        Box(Modifier.fillMaxWidth().height(96.dp).testTag("emptyShelf_$sectionKey"), contentAlignment = Alignment.Center) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .drawBehind { castShadow(size.width, size.height, 8.dp.toPx(), standing = false) }
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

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

@Composable
private fun ShelfHeading(section: ShelfSection, decorate: Boolean = false) {
    val title = section.title ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (section.onOpen != null) Modifier.clickable(onClick = section.onOpen) else Modifier)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 2.dp)
            .testTag("shelf_${section.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (decorate && section.onDecorate != null) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = section.onDecorate, modifier = Modifier.testTag("decorate_${section.key}")) {
                Icon(Icons.Rounded.LocalFlorist, contentDescription = stringResource(R.string.ornament_title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Books standing face out on shelf boards, one group of shelves per section. */
@Composable
fun CoverShelf(
    sections: List<ShelfSection>,
    onClick: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = (maxWidth / 112.dp).toInt().coerceIn(3, 8)
        val prepared = remember(sections, columns) { sections.map { it to it.items.chunked(columns) } }
        LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize().testTag("coverShelf")) {
            if (header != null) item(key = "header") { header() }
            prepared.forEach { (section, rows) ->
                if (section.title != null) item(key = "heading_${section.key}") { ShelfHeading(section) }
                if (rows.isEmpty() && section.emptyHint != null) item(key = "empty_${section.key}") { EmptyShelf(section.emptyHint, section.key) }
                items(rows.size, key = { "${section.key}_${rows[it].first().key}" }) { index ->
                    val row = rows[index]
                    ShelfRow {
                        row.forEachIndexed { column, item ->
                            Box(Modifier.weight(1f).settleIn(index * 2 + column)) {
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
                                )
                                item.ribbon?.let { Ribbon(it, Modifier.align(Alignment.TopEnd).padding(end = 8.dp)) }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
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
 * Books standing spine out, the way they do on a real shelf, except those turned to show their
 * cover. A long press on a book that [ShelfItem.canTurn] hands it to [onTurn].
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
    BoxWithConstraints(modifier.fillMaxSize()) {
        val available = maxWidth.value - 32f
        val prepared = remember(sections, available) {
            sections.map { section ->
                val things = thingsOf(section)
                Triple(section, things, packRows(things.map { it.width }, available, gap = 2f))
            }
        }
        LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize().testTag("spineShelf")) {
            if (header != null) item(key = "header") { header() }
            prepared.forEach { (section, things, rows) ->
                if (section.title != null) item(key = "heading_${section.key}") { ShelfHeading(section, decorate = true) }
                if (rows.isEmpty() && section.emptyHint != null) item(key = "empty_${section.key}") { EmptyBay(section.emptyHint, section.key, look) }
                items(rows.size, key = { "${section.key}_row$it" }) { index ->
                    val row = rows[index]
                    val lean = remember(section.key, index, things, available) { leanOf(section.key, index, row.map { things[it] }, available) }
                    Bay(seed = section.key.hashCode() * 31 + index, look = look, under = index > 0, last = index == rows.lastIndex) {
                        for (i in row) {
                            val place = Modifier.settleIn(index * 3 + (i - row.first))
                            when (val thing = things[i]) {
                                is ShelfThing.Spine ->
                                    if (lean != null && i == row.last) {
                                        // The last book of a shelf that is not full leans on its neighbour.
                                        Box(place.padding(start = lean.offset.dp)) {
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
                                        Spine(thing.item, look, place.press(thing.item))
                                    }
                                is ShelfThing.Cover -> FaceOut(thing.item, place, Modifier.press(thing.item))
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
    }
}

/** The pages of a closed book, seen past its cover: cream on a light shelf, a little dimmer on a dark one. */
private val PagesLight = Color(0xFFEFE6D2)
private val PagesDark = Color(0xFFCFC4AC)

/** How much of the pages shows along the right and the bottom of a book face out, in dp. */
internal const val PAGE_BLOCK_DP = 3f

/**
 * A book that shows its cover between the spines: its picture or the drawn cover, as tall as
 * its spine would be, with the ribbon of its list, and away when it is away. It is a closed
 * book: its pages show along the right and the bottom, and it throws its shadow as the spines
 * do. [press] is how it is taken out and turned.
 */
@Composable
private fun FaceOut(item: ShelfItem, place: Modifier, press: Modifier) {
    val pages = if (LocalShelfColors.current.dark) PagesDark else PagesLight
    val shape = coverShape()
    Box(place.size(faceOutWidth(item.title, item.format).dp, spineHeight(item.title, item.format).dp).testTag("faceOut_${item.key}")) {
        Box(
            Modifier
                .fillMaxSize()
                .then(press)
                .awayLook(item.away != null, shape, backing = MaterialTheme.colorScheme.background)
                .drawBehind {
                    castShadow(size.width, size.height, 3.dp.toPx())
                    contactShadow(0f, size.width, size.height)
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
 * with a fine weave and bands at head and tail, leather with raised ribs and a gold title,
 * a flat paperback with a glossy strip and a publisher's block, or a jacket with the title on a
 * lighter label. Every spine is round, a little faded at the top where the sun reaches it, and
 * throws its shadows. A book that leans by [lean] degrees stands on its corner.
 */
@Composable
private fun Spine(item: ShelfItem, look: BookcaseLook, modifier: Modifier = Modifier, lean: Float = 0f) {
    val style = remember(item.title) { spineStyleOf(item.title) }
    val paint = remember(item.title, style) { spineLook(bookColor(item.title), style) }
    val width = spineWidth(item.pageCount).dp
    val height = spineHeight(item.title, item.format).dp
    val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
    Box(
        modifier
            .awayLook(item.away != null, shape, backing = MaterialTheme.colorScheme.background)
            .width(width)
            .height(height)
            .drawBehind {
                castShadow(size.width, size.height, 3.dp.toPx())
                if (lean == 0f) {
                    contactShadow(0f, size.width, size.height)
                } else {
                    // Back into the board's own direction: the book leans, the board does not.
                    rotate(lean, pivot = Offset(0f, size.height)) { footShadow(Offset(0f, size.height), size.width * 0.45f) }
                }
            }
            .clip(shape)
            // Lighter in the middle, darker at the edges: the spine is rounded.
            .background(Brush.horizontalGradient(listOf(lerpDark(paint.colour, 0.28f), spineMiddle(paint.colour), lerpDark(paint.colour, 0.22f))))
            .drawBehind { material(style, paint, look.weave) }
            .semantics {
                contentDescription = item.title
                item.away?.let { stateDescription = it }
            },
    ) {
        Text(
            text = item.title,
            color = paint.ink,
            fontFamily = Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            maxLines = if (width >= 44.dp) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(vertical = 20.dp)
                .vertical()
                .then(paint.label?.let { Modifier.label(it) } ?: Modifier),
        )
        item.ribbon?.let {
            Box(Modifier.align(Alignment.TopCenter).size(width = 8.dp, height = 16.dp).clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)).background(it))
        }
    }
}

/**
 * The label of a jacket behind its title, across the spine. Inside [vertical], so "height" is
 * across the spine here and "width" along it.
 */
private fun Modifier.label(colour: Color): Modifier = this
    .fillMaxHeight()
    .padding(vertical = 3.dp)
    .background(colour, RoundedCornerShape(2.dp))
    .padding(horizontal = 6.dp)
    .wrapContentHeight()

/** What a spine is made of, drawn over its colour and under its title. */
private fun DrawScope.material(style: SpineStyle, paint: SpineLook, weave: Brush) {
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
            val left = 2.dp.toPx()
            val strip = 4.dp.toPx()
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent), startX = left, endX = left + strip),
                Offset(left, 0f),
                Size(strip, h),
            )
            // Where the publisher's sign would be: a plain block, nothing on it.
            val blockWidth = maxOf(w * 0.5f, 10.dp.toPx()).coerceAtMost(w - 6.dp.toPx())
            val blockHeight = 9.dp.toPx()
            drawRoundRect(
                paint.ink.copy(alpha = 0.85f),
                Offset((w - blockWidth) / 2f, h - 8.dp.toPx() - blockHeight),
                Size(blockWidth, blockHeight),
                CornerRadius(2.dp.toPx()),
            )
        }
        SpineStyle.JACKET -> Unit
    }
    // The top of a spine fades in the sun: a little lighter over the top part.
    val faded = h * 0.08f
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent), endY = faded), size = Size(w, faded))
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
