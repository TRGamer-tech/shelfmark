package ch.schmidtbit.shelfmark.ui.components

import android.graphics.Matrix
import android.os.Looper
import android.util.LruCache
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.paper.BrassLabel
import ch.schmidtbit.shelfmark.ui.paper.Knob
import ch.schmidtbit.shelfmark.ui.paper.Pieces
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.tiltOf
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.ui.theme.Sans
import ch.schmidtbit.shelfmark.ui.theme.Serif
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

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
    /** What the ribbon means, in words ("Can be borrowed"): a screen reader sees no colour. Null where the shelf says it already. */
    val says: String? = null,
    /** Why the book is away, in words ("Lent to Bo"), or null for a book that is here. */
    val away: String? = null,
    /** Stands with its cover to the front in the spine view (see Book.standsFaceOut). */
    val faceOut: Boolean = false,
    /** A long press turns it, from its spine to its cover or back. */
    val canTurn: Boolean = false,
)

/** What a screen reader says of [item]: its title, and then what its ribbon means and why it is away. There is no room for these words next to a book, so they are only heard. */
private fun Modifier.saying(item: ShelfItem): Modifier = semantics {
    contentDescription = item.title
    listOfNotNull(item.says, item.away).takeIf { it.isNotEmpty() }?.let { stateDescription = it.joinToString(", ") }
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
    /** Opens the view to decorate this shelf. */
    val onDecorate: (() -> Unit)? = null,
    /** Shown on the bare board when the shelf has nothing on it. Without it an empty shelf is not drawn at all. */
    val emptyHint: String? = null,
    /** A list of the reader's own: its label is written by hand, those of the shelves that are always there are typed. */
    val own: Boolean = false,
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

/** How high this is, in dp. */
private val ShelfThing.height: Float get() = bookHeight() ?: ornamentSize((this as ShelfThing.Deco).kind).second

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

/** The gap between two things of a row in the spine view, and between two covers. */
internal const val ROW_SPACING_DP = 2f
private const val COVER_SPACING_DP = 12f

/** Where two books touch, the gap between them is a crease this dark. */
internal const val CREASE_ALPHA = 0.42f

/** How thick a book is, for one that shows its front: as wide as its spine. */
private fun thickness(pageCount: Int): Float = spineWidth(pageCount)

/**
 * What stands in a row of the spine view, as light sees it: the same places the row itself gives
 * them, down to the rounding to whole pixels at [density] pixels to the dp. The last one may
 * [lean]. The bookcase is [width] wide.
 */
internal fun litRow(things: List<ShelfThing>, lean: Lean?, width: Float, density: Float): LitRow {
    fun whole(dp: Float) = (dp * density).roundToInt() / density
    var x = whole(ROW_INSET_DP)
    val items = things.mapIndexed { i, thing ->
        if (i > 0) x += whole(ROW_SPACING_DP)
        val leaning = lean.takeIf { i == things.lastIndex }
        if (leaning != null) x += whole(leaning.offset)
        val w = whole(thing.width)
        val standing = when (thing) {
            is ShelfThing.Spine -> Standing(
                x, w, whole(thing.bookHeight()!!), spine = SpineFace(thing.item.title, thing.item.authors, spineStyleOf(thing.item.title)),
                lean = leaning?.angle ?: 0f, away = thing.item.away != null,
            )
            is ShelfThing.Cover -> Standing(x, w, whole(thing.bookHeight()!!), away = thing.item.away != null, deep = thickness(thing.item.pageCount))
            is ShelfThing.Deco -> Standing(x, w, whole(ornamentSize(thing.kind).second), kind = thing.kind)
        }
        x += w
        standing
    }
    return LitRow(items, width)
}

/** How wide a cover is in the covers view, where [columns] of them stand in a bookcase [width] wide. */
private fun coverWidth(columns: Int, width: Float): Float = (width - 2 * COVER_INSET_DP - (columns - 1) * COVER_SPACING_DP) / columns

/** The same for a row of the covers view: [items] in [columns] of the bookcase. */
internal fun litCovers(items: List<ShelfItem>, columns: Int, width: Float): LitRow {
    val cover = coverWidth(columns, width)
    return LitRow(
        items.mapIndexed { i, item -> Standing(COVER_INSET_DP + i * (cover + COVER_SPACING_DP), cover, cover * 1.5f, away = item.away != null, deep = thickness(item.pageCount)) },
        width,
    )
}

/** The same for [kinds] in the middle of a bookcase, [spacing] apart. */
internal fun litStillLife(kinds: List<OrnamentKind>, spacing: Float, width: Float): LitRow {
    var x = (width - kinds.sumOf { ornamentSize(it).first.toDouble() }.toFloat() - spacing * (kinds.size - 1)) / 2f
    return LitRow(kinds.map { kind -> ornamentSize(kind).let { (w, h) -> Standing(x, w, h, kind = kind).also { x += w + spacing } } }, width)
}

/** How high a compartment is, in pixels at [density] to the dp, before it is measured: its heading, when it has one, and the [tallest] of its row, or the words of an empty shelf. */
private fun roughHeight(titled: Boolean, tallest: Float?, density: Float): Int {
    fun whole(dp: Float) = (dp * density).roundToInt()
    val free = if (tallest == null) (if (titled) HEADROOM_DP else UNDER_BOARD_DP + HEADROOM_DP) else roomAbove(titled)
    return (if (titled) whole(HEADING_DP) else 0) + whole(free) + whole(tallest ?: EMPTY_DP) + whole(STAND_DP)
}

/** From the edge of the screen to the first cover of a row in the covers view. */
internal const val COVER_INSET_DP = 36f

/** The heading of a shelf is so high, and so far from its corners are the label at its left and the knob at its right. */
internal const val HEADING_DP = 68f
private const val LABEL_LEFT_DP = 16f
private const val LABEL_TOP_DP = 4f
private const val KNOB_RIGHT_DP = 14f
private const val KNOB_TOP_DP = 2f

/** The label of a long name ends so far before the edge of the screen, or before where a knob is. */
private const val BESIDE_KNOB_DP = 80f
private const val BESIDE_NOTHING_DP = 16f

/**
 * From a heading to the tallest book under it: seen from above the top of a book
 * reaches higher than its front, and the label must not lie on its pages.
 */
internal const val UNDER_LABEL_DP = 32f

/** How much is free above the tallest thing of a row: under a board, or under a heading. */
internal fun roomAbove(titled: Boolean): Float = if (titled) UNDER_LABEL_DP else UNDER_BOARD_DP + HEADROOM_DP

/** The room an empty shelf has for its words. */
private const val EMPTY_DP = 96f

/** A row of what stands in a compartment, on its board, with [free] dp above the tallest. */
@Composable
private fun StandingRow(free: Float, inset: Float, spacing: Dp, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = inset.dp, end = inset.dp, top = free.dp, bottom = STAND_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.Bottom,
        content = content,
    )
}

/** What a shelf with nothing on it yet is waiting for, in a few words on a slip that is pinned up where the books will stand. */
@Composable
private fun EmptyShelf(hint: String, sectionKey: String, first: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = ROW_INSET_DP.dp, end = ROW_INSET_DP.dp, top = ((if (first) UNDER_BOARD_DP else 0f) + HEADROOM_DP).dp, bottom = STAND_DP.dp)
            .heightIn(min = EMPTY_DP.dp)
            .testTag("emptyShelf_$sectionKey"),
        contentAlignment = Alignment.Center,
    ) {
        Slip(Modifier.widthIn(max = 290.dp), tilt = tiltOf(sectionKey), tack = Tacked.MIDDLE, padding = PaddingValues(start = 18.dp, top = 14.dp, end = 18.dp, bottom = 12.dp)) {
            Text(hint, color = inks().soft, style = Print(15.5f, 19f), textAlign = TextAlign.Center)
        }
    }
}

/**
 * The top of the first compartment of a section: its name on a label in a frame of brass at the top
 * left, on the wall inside the compartment, and the knob that decorates it at the top right. [closed]:
 * nothing follows it, so a board closes the compartment right below. [still]: a tap does nothing here.
 */
@Composable
private fun ShelfHeading(section: ShelfSection, title: String, decorate: Boolean = false, closed: Boolean = false, still: Boolean = false) {
    val onDecorate = section.onDecorate.takeIf { decorate }
    Box(Modifier.fillMaxWidth().height((HEADING_DP + if (closed) BOARD_FRONT_DP + 12f else 0f).dp)) {
        BrassLabel(
            title,
            Modifier.padding(start = LABEL_LEFT_DP.dp, top = LABEL_TOP_DP.dp, end = (if (onDecorate != null) BESIDE_KNOB_DP else BESIDE_NOTHING_DP).dp).testTag("shelf_${section.key}"),
            count = section.items.size,
            own = section.own,
            enabled = !still,
            onClick = section.onOpen,
        )
        if (onDecorate != null) {
            Knob(
                onDecorate,
                Modifier.align(Alignment.TopEnd).padding(top = KNOB_TOP_DP.dp, end = KNOB_RIGHT_DP.dp).testTag("decorate_${section.key}"),
                enabled = !still,
                // It is not broken while books are being chosen, only not what this is about.
                fades = false,
            ) { Icon(Icons.Rounded.LocalFlorist, contentDescription = "$title: ${stringResource(R.string.ornament_title)}") }
        }
    }
}

/** A section that has something to show in the bookcase: a heading, books, or the words of an empty shelf. */
private fun shows(section: ShelfSection, rows: Int): Boolean = section.title != null || rows > 0 || section.emptyHint != null

/**
 * A compartment of the bookcase as it is planned: of [section], the row of it with this [index],
 * and with the heading of the section when it is its first. [number] counts it from the crown.
 */
private class Planned<R>(val section: ShelfSection, val index: Int, val number: Int, private val standing: Standings<R>?) {
    val row: R? get() = standing?.row
    val tallest: Float? get() = standing?.tallest
    val lit: LitRow? by lazy(LazyThreadSafetyMode.NONE) { standing?.lit?.invoke() }
    val heading: String? get() = section.title.takeIf { index == 0 }
    val key: String get() = if (heading != null) "heading_${section.key}" else "${section.key}_row$index"
}

/** What stands in a [row], how high the [tallest] of it is, in dp, and how light sees it: that is worked out once the row is shown, and most rows of a large library never are. */
private class Standings<R>(val row: R, val tallest: Float, val lit: () -> LitRow)

/** The compartments of a bookcase: the rows of each section, one under the other, a heading together with the first row under it. */
private fun <R> plan(sections: List<Pair<ShelfSection, List<Standings<R>>>>): List<Planned<R>> {
    var number = 0
    return sections.filter { (section, rows) -> shows(section, rows.size) }.flatMap { (section, rows) ->
        if (rows.isEmpty()) listOf(Planned<R>(section, 0, number++, null))
        else rows.mapIndexed { i, row -> Planned(section, i, number++, row) }
    }
}

/**
 * Where on the shelves to look: at the place behind so many [books] of the section with this [key].
 * Each look has another [number], so that the same place can be looked at again.
 */
data class LookAt(val key: String, val books: Int, val number: Int)

/**
 * The compartment among these that [look] is about, or -1. [books] says how many stand in a row, and
 * [startsWithThing] whether an ornament stands first in it, which belongs behind the last book of the row before.
 */
private fun <R> List<Planned<R>>.at(look: LookAt?, books: (R) -> Int, startsWithThing: (R) -> Boolean = { false }): Int {
    var before = 0
    var found = -1
    forEachIndexed { i, planned ->
        if (planned.section.key != look?.key) return@forEachIndexed
        val there = found < 0 || before < look.books || (before == look.books && planned.row?.let(startsWithThing) == true)
        if (there) found = i
        before += planned.row?.let(books) ?: 0
    }
    return found
}

/** Scrolls until the item with this [index] is where nothing covers it, if it is not there already. */
private suspend fun LazyListState.show(index: Int, motion: Boolean) {
    // What covers the shelf may have come this very moment.
    withFrameNanos { }
    val free = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val seen = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (seen != null && seen.offset >= 0 && seen.offset + seen.size <= free) return
    if (motion) animateScrollToItem(index) else scrollToItem(index)
}

/** So many compartments above the first one in sight are ready before they come, and so many from there on down: about two more than there are on the screen. */
private const val READY_ABOVE = 2
private const val READY_BELOW = 7

/**
 * A list with a bookcase in it, from its crown to its plinth, each of its compartments an item.
 * [content] is a row of it, and [keys] are the books of a row by their place. With each new [lookAt]
 * the compartment [goal] is scrolled into the free part.
 *
 * It runs on behind what lies over its upper end, so high as [above] says, and over its lower one,
 * so high as [covered] says. Neither moves the eye: seen from there everything stays as it is.
 * [picked] are the books that are chosen, where they can be. With another [shown] it begins at its top again.
 * [prepare] makes what a row needs that takes long: it is called on another thread, before the row comes into sight.
 */
@Composable
private fun <R> Bookcase(
    planned: List<Planned<R>>,
    tag: String,
    contentPadding: PaddingValues,
    header: (@Composable () -> Unit)?,
    decorate: Boolean,
    lookAt: LookAt?,
    goal: Int,
    above: Dp,
    covered: Dp,
    picked: Picked?,
    shown: Any?,
    keys: (R) -> List<Long?>,
    prepare: (R) -> Unit = {},
    content: @Composable (Planned<R>, R) -> Unit,
) {
    val density = LocalDensity.current.density
    val perspective = LocalWallScroll.current?.perspective ?: remember { Perspective() }
    val stack = remember(planned, density) { Stack(planned.map { roughHeight(it.heading != null, it.tallest, density) }) }
    val list = rememberLazyListState()
    val motion = LocalMotion.current
    BeginsAnew(list, shown)
    // Above the compartments are the header and the crown.
    val first = (if (header != null) 1 else 0) + 1
    LaunchedEffect(lookAt, goal) { if (goal >= 0) list.show(goal + first, motion) }
    val room = roomLight()
    val open = LocalWall.current.open
    val ahead by rememberUpdatedState(prepare)
    LaunchedEffect(planned, stack, density, room, open) {
        snapshotFlow { list.firstVisibleItemIndex to list.layoutInfo.viewportSize.width }.distinctUntilChanged().collectLatest { (at, width) ->
            if (width <= 0) return@collectLatest
            // What is near has its words and its shades before it comes into sight: the frame with which it does would wait for both.
            val inSight = at - first
            val near = planned.subList((inSight - READY_ABOVE).coerceIn(0, planned.size), (inSight + READY_BELOW).coerceIn(0, planned.size))
            val seen = near.map { it.lit to stack.high(it.number) }
            withContext(Dispatchers.Default) {
                near.forEach {
                    ensureActive()
                    it.row?.let(ahead)
                }
                seen.forEach { (row, high) ->
                    ensureActive()
                    SoftShades.of(row, width / density - 2 * BOARD_INSET_DP, high / density - BOARD_FRONT_DP, room, open)
                }
            }
        }
    }
    CompositionLocalProvider(LocalPerspective provides perspective) {
        RunsOn(list, above, covered, Modifier.eyeOf(perspective)) { place ->
            LazyColumn(state = list, contentPadding = runsOn(contentPadding, above, covered), modifier = Modifier.testTag(tag).then(place)) {
                if (header != null) item(key = "header") { header() }
                if (planned.isNotEmpty()) item(key = "crown") { BookcaseCrown() }
                items(planned.size, key = { planned[it].key }) { at ->
                    val here = planned[at]
                    val section = here.section
                    val title = here.heading
                    val row = here.row
                    Compartment(
                        here.number,
                        stack = stack,
                        row = here.lit,
                        boardAbove = at > 0,
                        pulled = remember(here, picked) { if (row == null || picked == null) null else Pulled(keys(row), picked) },
                        heading = if (title == null && row != null) null else {
                            {
                                // Words hang above all light: the heading, and what an empty shelf is waiting for.
                                Column {
                                    if (title != null) ShelfHeading(section, title, decorate, closed = row == null && section.emptyHint == null, still = picked?.choosing == true)
                                    if (row == null && section.emptyHint != null) EmptyShelf(section.emptyHint, section.key, first = title == null)
                                }
                            }
                        },
                    ) { if (row != null) content(here, row) }
                }
                if (planned.isNotEmpty()) item(key = "plinth") { BookcasePlinth(stack, planned.size) }
            }
        }
    }
}

/**
 * Books standing face out on the boards of a bookcase, one group of compartments per section,
 * from its crown to its plinth. A long press on a book hands it to [onHold], which is called
 * [holdLabel] for a screen reader. For [above], [covered], [shown] and [picked] see [Bookcase].
 */
@Composable
fun CoverShelf(
    sections: List<ShelfSection>,
    onClick: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
    lookAt: LookAt? = null,
    above: Dp = 0.dp,
    covered: Dp = 0.dp,
    shown: Any? = null,
    picked: Picked? = null,
    onHold: ((ShelfItem) -> Unit)? = null,
    holdLabel: String? = null,
) {
    // In front of the painted wall the dashes of a cover that is away lie on a strip of the page.
    val backing = if (LocalOnWall.current) MaterialTheme.colorScheme.background else Color.Unspecified
    val room = roomLight()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = (maxWidth / 112.dp).toInt().coerceIn(3, 8)
        val width = maxWidth.value
        val planned = remember(sections, columns, width) {
            val high = coverWidth(columns, width) * 1.5f
            plan(sections.map { section -> section to section.items.chunked(columns).map { row -> Standings(row, high) { litCovers(row, columns, width) } } })
        }
        Bookcase(
            planned, "coverShelf", contentPadding, header, decorate = false, lookAt, planned.at(lookAt, { it.size }),
            above, covered, picked, shown, keys = { row -> row.map { it.key } },
        ) { here, row ->
            StandingRow(roomAbove(here.heading != null), COVER_INSET_DP, COVER_SPACING_DP.dp) {
                row.forEachIndexed { column, item ->
                    val standing = here.lit!!.items[column]
                    Box(Modifier.weight(1f).nearer(standing).settleIn(here.index * 2 + column).pulledOut(column).block(standing, column, bookColor(item.title), leaves = true)) {
                        ShelfCover(
                            item,
                            picked,
                            room,
                            Modifier
                                .fillMaxWidth()
                                .bookPress(onLongClick = onHold?.let { { it(item) } }, onLongClickLabel = holdLabel) { onClick(item) }
                                .saysPicked(picked, item.key)
                                .saying(item),
                            away = item.away != null,
                            backing = backing,
                        )
                        item.ribbon?.let { Ribbon(it.inRoom(room), Modifier.align(Alignment.TopEnd).padding(end = 8.dp)) }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * The cover of a book on the shelf, its picture or a drawn one. It is composed by itself: a chosen
 * book gets a mark at its upper edge, a drawn title makes room for that as it does for a ribbon,
 * and no other book has anything to do with it.
 */
@Composable
private fun ShelfCover(item: ShelfItem, picked: Picked?, room: Float, modifier: Modifier = Modifier, ratio: Float? = 2f / 3f, away: Boolean = false, backing: Color = Color.Unspecified) {
    SideEffect { ShelfStats.composed++ }
    BookCover(
        title = item.title,
        authors = item.authors,
        model = item.cover,
        modifier = modifier,
        elevation = 0.dp,
        ratio = ratio,
        away = away,
        backing = backing,
        room = room,
        ribbon = item.ribbon != null || picked?.of(item.key) == true,
    )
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
    146f + placeOf(title, 5) * 6f + if (format == BookFormat.HARDCOVER) 12f else 0f

/** Width in dp of a book that stands face out: its cover, as tall as its spine would be. */
internal fun faceOutWidth(title: String, format: BookFormat): Float = spineHeight(title, format) * 2f / 3f

/**
 * Breaks a run of widths into rows that each fit [maxWidth]. Returns index ranges. A row is laid out in whole pixels, of which [density] make a dp, and every width
 * and every gap is rounded for itself: at 2.75 a gap of two dp is half a pixel wider than it is. So the pixels have to fit as well, or the last book is squeezed.
 */
internal fun packRows(widths: List<Float>, maxWidth: Float, gap: Float, density: Float? = null): List<IntRange> {
    fun pixels(dp: Float) = if (density == null) 0 else (dp * density).roundToInt()
    val room = if (density == null) 0 else (maxWidth * density + 0.01f).toInt()
    val between = pixels(gap)
    val rows = mutableListOf<IntRange>()
    var start = 0
    var used = 0f
    var usedPixels = 0
    widths.forEachIndexed { i, w ->
        val needed = if (i == start) w else used + gap + w
        val neededPixels = if (i == start) pixels(w) else usedPixels + between + pixels(w)
        if (i > start && (needed > maxWidth || neededPixels > room)) {
            rows += start until i
            start = i
            used = w
            usedPixels = pixels(w)
        } else {
            used = needed
            usedPixels = neededPixels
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
 * to show their cover. A long press on a book that [ShelfItem.canTurn] hands it to [onTurn], with
 * the shelf it stands on. For [above], [covered], [shown] and [picked] see [Bookcase].
 */
@Composable
fun SpineShelf(
    sections: List<ShelfSection>,
    onClick: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
    onTurn: (ShelfSection, ShelfItem) -> Unit = { _, _ -> },
    lookAt: LookAt? = null,
    above: Dp = 0.dp,
    covered: Dp = 0.dp,
    shown: Any? = null,
    picked: Picked? = null,
) {
    val turnOut = stringResource(R.string.book_face_out)
    val turnBack = stringResource(R.string.book_face_out_back)
    // A long press is something a screen reader cannot do by touch: it is offered by name instead.
    fun Modifier.press(section: ShelfSection, item: ShelfItem): Modifier {
        if (!item.canTurn) return bookPress { onClick(item) }.saysPicked(picked, item.key)
        val label = if (item.faceOut) turnBack else turnOut
        return bookPress(onLongClick = { onTurn(section, item) }, onLongClickLabel = label) { onClick(item) }
            .saysPicked(picked, item.key)
            .semantics { customActions = listOf(CustomAccessibilityAction(label) { onTurn(section, item); true }) }
    }
    val letters = LocalDensity.current
    val density = letters.density
    val fonts = LocalFontFamilyResolver.current
    // For the rows that come next, which are made ready on another thread: it keeps nothing, so it can be used there.
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val reliefs = rememberSpineReliefs()
    PrepareOrnaments(sections, density)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = maxWidth.value
        val available = rowRoom(width)
        val planned = remember(sections, width, density) {
            plan(
                sections.map { section ->
                    val things = thingsOf(section)
                    section to packRows(things.map { it.width }, available, gap = ROW_SPACING_DP, density).mapIndexed { index, range ->
                        val row = range.map { things[it] }
                        val lean = leanOf(section.key, index, row, available)
                        Standings(SpineRow(row, lean), row.maxOf { it.height }) { litRow(row, lean, width, density) }
                    }
                },
            )
        }
        val goal = remember(planned, lookAt) { planned.at(lookAt, { row -> row.things.count { it !is ShelfThing.Deco } }, { row -> row.things.first() is ShelfThing.Deco }) }
        Bookcase(
            planned, "spineShelf", contentPadding, header, decorate = true, lookAt, goal, above, covered, picked, shown, keys = { row -> row.things.map { it.book()?.key } },
            prepare = { row ->
                row.things.forEach { thing -> if (thing is ShelfThing.Spine) thing.item.words(letters, fonts) { face, width, height -> setWords(measurer, letters, face, face.look(), width, height) } }
            },
        ) { here, row ->
            StandingRow(roomAbove(here.heading != null), ROW_INSET_DP, ROW_SPACING_DP.dp) {
                row.things.forEachIndexed { i, thing ->
                    val standing = here.lit!!.items[i]
                    val place = Modifier.nearer(standing).settleIn(here.index * 3 + i).pulledOut(i)
                    val lean = row.lean.takeIf { i == row.things.lastIndex }
                    // The last book of a shelf that is not full leans on its neighbour and touches it only at its corner.
                    val crease = if (lean != null) 0f else creaseBetween(row.things.getOrNull(i - 1), thing)
                    when (thing) {
                        is ShelfThing.Spine ->
                            if (lean != null) {
                                Box(place.padding(start = lean.offset.dp)) {
                                    Spine(
                                        thing.item,
                                        standing,
                                        i,
                                        reliefs,
                                        Modifier
                                            .graphicsLayer {
                                                rotationZ = -lean.angle
                                                transformOrigin = TransformOrigin(0f, 1f)
                                            }
                                            .press(here.section, thing.item)
                                            .testTag("leaning"),
                                    )
                                }
                            } else {
                                Spine(thing.item, standing, i, reliefs, place.press(here.section, thing.item), crease)
                            }
                        is ShelfThing.Cover -> FaceOut(thing.item, standing, i, place, Modifier.press(here.section, thing.item), picked, crease)
                        is ShelfThing.Deco -> {
                            val name = stringResource(thing.kind.labelRes())
                            OrnamentView(thing.kind, place.semantics { contentDescription = name }, index = i)
                        }
                    }
                }
            }
        }
    }
}

/** The book that stands here, by its spine or its cover, or null for an ornament. */
private fun ShelfThing.book(): ShelfItem? = when (this) {
    is ShelfThing.Spine -> item
    is ShelfThing.Cover -> item
    is ShelfThing.Deco -> null
}

/** A row of the spine view: what stands in it, and how the last of it leans. */
private class SpineRow(val things: List<ShelfThing>, val lean: Lean?)

/** Decodes the pictures of the ornaments that stand on these shelves, and only of those, before they are scrolled to. */
@Composable
private fun PrepareOrnaments(sections: List<ShelfSection>, density: Float) {
    val resources = LocalContext.current.resources
    val night = isNight()
    LaunchedEffect(sections, density, night) {
        val decorated = sections.map { section -> section.ornaments.map { it.second } }
        val kinds = decorated.flatten().toSet()
        // Those that stand on a shelf with a light can be lit from their sides.
        val beside = decorated.filter { shelf -> shelf.any { ornamentSpec(it).own != null } }.flatten().toSet()
        if (kinds.isNotEmpty()) withContext(Dispatchers.Default) { OrnamentPictures.prepare(resources, kinds, beside, night, density) }
    }
}

/** What stands nearer to the middle of the bookcase, where the eye is, covers what is further out. */
@Composable
private fun Modifier.nearer(standing: Standing): Modifier {
    val width = LocalPlace.current?.row?.width ?: return this
    return zIndex(-abs(standing.middle - width / 2f))
}

/**
 * The side and the top of a book in [colour] behind its front, which this is drawn on: seen from
 * where the reader stands, as far as they are seen at all. A book that is away has neither. With
 * [leaves] its right side shows its pages, as that of a book does whose cover looks at the reader.
 * It is the thing at this place in its row, [at].
 */
@Composable
private fun Modifier.block(standing: Standing, at: Int, colour: Color, leaves: Boolean = false): Modifier {
    val place = LocalPlace.current ?: return this
    val room = roomLight()
    if (standing.away) return this
    return drawWithCache {
        val block = BlockDrawing(colour, room, standing.w, standing.h, standing.deep, (place.row?.width ?: 0f) / 2f - standing.x, density, leaves)
        onDrawBehind {
            // From the floor up: how far it is lifted, how high the book is, and how far it is pulled out.
            val floor = place.floor(density)
            val eye = place.sight.eye(floor, density)
            inDp { block.draw(it, eye.y - (floor - place.lift(density) - standing.h - (place.pulled?.by(at) ?: 0f))) }
        }
    }
}

/** The crease where a book touches the one left of it: [height] high from its foot, in the gap between the two. */
private fun DrawScope.crease(height: Float) {
    if (height <= 0f) return
    val wide = ROW_SPACING_DP.dp.toPx()
    val high = height.dp.toPx().coerceAtMost(size.height)
    drawRect(Color.Black.copy(alpha = CREASE_ALPHA), Offset(-wide, size.height - high), Size(wide, high))
}

/**
 * A book that shows its cover between the spines: its picture or the drawn cover, as tall as
 * its spine would be and as thick as its spine is wide, with the ribbon of its list, and away
 * when it is away. [press] is how it is taken out and turned; [crease] is how high it touches the
 * book left of it. It has this place in its row, [at].
 */
@Composable
private fun FaceOut(item: ShelfItem, standing: Standing, at: Int, place: Modifier, press: Modifier, picked: Picked?, crease: Float = 0f) {
    val room = roomLight()
    val shape = coverShape()
    Box(place.size(faceOutWidth(item.title, item.format).dp, spineHeight(item.title, item.format).dp).testTag("faceOut_${item.key}")) {
        Box(
            Modifier
                .fillMaxSize()
                .then(press)
                .awayLook(item.away != null, shape, backing = MaterialTheme.colorScheme.background)
                .drawBehind { crease(crease) }
                .block(standing, at, bookColor(item.title), leaves = true)
                .drawWithContent {
                    drawContent()
                    coverLight(shape)
                }
                .saying(item),
        ) {
            ShelfCover(item, picked, room, Modifier.fillMaxSize(), ratio = null)
        }
        item.ribbon?.let { Ribbon(it.inRoom(room), Modifier.align(Alignment.TopEnd).padding(end = 8.dp)) }
    }
}

/** The light on the cover of a book face out: a faint gloss where the room catches its upper left, and the board of the cover a dp thicker at the spine, where it is hinged. */
private fun DrawScope.coverLight(shape: Shape) {
    clipPath(Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@coverLight)) }) {
        // Across the cover at 45 degrees, from its upper left corner to its lower right one.
        val half = (size.width + size.height) / 4f
        drawRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.06f), 0.3f to Color.White.copy(alpha = 0.06f), 0.5f to Color.Transparent,
                start = center - Offset(half, half), end = center + Offset(half, half),
            ),
        )
        drawRect(Color.Black.copy(alpha = 0.30f), size = Size(1.dp.toPx(), size.height))
    }
}

/** The relief of the materials of a spine, lit from the upper left, to be multiplied with the colour of the book. A jacket is as smooth as paper. */
@Composable
internal fun rememberSpineReliefs(): Map<SpineStyle, Brush> {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current.density
    return remember(resources, density) {
        SpineStyle.entries.associateWith { style ->
            val (picture, wide) = when (style) {
                SpineStyle.CLOTH -> R.drawable.shelf_spine_cloth to 64f
                SpineStyle.LEATHER -> R.drawable.shelf_spine_leather to 40f
                SpineStyle.PAPERBACK, SpineStyle.JACKET -> R.drawable.shelf_spine_paper to 64f
            }
            val tile = Pieces.tile(resources, picture).asImageBitmap()
            val scale = wide * density / tile.width
            ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated).apply { setLocalMatrix(Matrix().apply { setScale(scale, scale) }) })
        }
    }
}

private val SpineShape = RoundedCornerShape(topStart = 2.2.dp, topEnd = 2.2.dp, bottomEnd = 0.8.dp, bottomStart = 0.8.dp)

/**
 * A book standing spine out. Its material follows from its title (see [spineStyleOf]): cloth
 * with its weave and gold rules at head and foot, leather with raised bands and gold lines around
 * them, a creased paperback, or a glossy jacket with printed bands. The title is pressed into cloth
 * and leather in gold foil where that can be read, else it is printed in ink; it stands right on the
 * spine, never on a box of its own, and the author's surname stands at the foot where there is room
 * for it. Every spine is round, with a cap at its head and shade at its foot, and behind it are the
 * side and the top of the book, as far as they are seen. [crease] is how high it touches the book left of it,
 * and [at] its place in its row.
 */
@Composable
private fun Spine(item: ShelfItem, standing: Standing, at: Int, reliefs: Map<SpineStyle, Brush>, modifier: Modifier = Modifier, crease: Float = 0f) {
    SideEffect { ShelfStats.composed++ }
    val style = remember(item.title) { spineStyleOf(item.title) }
    val paint = remember(item.title, style) { spineLook(bookColor(item.title), style) }
    val width = spineWidth(item.pageCount)
    val height = spineHeight(item.title, item.format)
    val room = roomLight()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val fonts = LocalFontFamilyResolver.current
    val words = remember(item.title, item.authors, style, paint, width, height, density, fonts) {
        item.words(density, fonts) { face, wide, high -> setWords(measurer, density, face, paint, wide, high) }
    }
    Box(
        modifier
            .awayLook(item.away != null, SpineShape, backing = MaterialTheme.colorScheme.background)
            .width(width.dp)
            .height(height.dp)
            .drawBehind { crease(crease) }
            .block(standing, at, paint.colour)
            .saying(item),
    ) {
        // The spine itself never changes, so it is drawn once and kept as a picture: scrolling past
        // forty books moves forty pictures. One that leans is drawn turned, so that its edges stay smooth.
        val upright = standing.lean == 0f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    shape = SpineShape
                    clip = true
                    compositingStrategy = if (upright) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                }
                .drawWithContent {
                    spineSurface(style, paint, reliefs.getValue(style))
                    drawContent()
                    // The dark of the room lies over all of it.
                    if (room < 1f) drawRect(Night.copy(alpha = 1f - room))
                },
        ) {
            SpineText(words)
            item.ribbon?.let {
                Box(Modifier.align(Alignment.TopCenter).size(width = 8.dp, height = 16.dp).clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)).background(it))
            }
        }
    }
}

// ---- the words of a spine ----

/** The largest and the smallest a title gets, in dp, and how much of the width of its spine at the most. */
internal const val TITLE_MOST_DP = 13.5f
internal const val TITLE_LEAST_DP = 9f
private const val TITLE_OF_WIDTH = 0.42f
private const val TITLE_STEP_DP = 0.5f

/** The same for the surname, which ends this far above the foot. A spine has to be this wide for it. */
private const val NAME_MOST_DP = 8.5f
private const val NAME_OF_WIDTH = 0.3f
internal const val NAME_FOOT_DP = 20f
internal const val NAME_MIN_WIDTH_DP = 18f

/** The title keeps this far from the head, this much room is kept free along a spine, and more beside the surname. */
private const val TITLE_HEAD_DP = 18f
private const val FREE_DP = 34f + 20f

/** On a spine this wide a title that is too long for one line gets two. */
private const val TWO_LINES_DP = 44f

/** The printed bands of a jacket: where each begins and how long it is, in parts of the spine's height. */
internal const val JACKET_HEAD_FROM = 0.06f
internal const val JACKET_HEAD = 0.12f
internal const val JACKET_TAIL_FROM = 0.85f
internal const val JACKET_TAIL = 0.10f

/** Where the raised bands of a leather spine are, in parts of its height. */
internal val RaisedBands = floatArrayOf(0.10f, 0.30f, 0.70f, 0.90f)

/** Gold foil: light runs over it along the title, darker at its ends and with two bright places. */
internal val FoilStops = listOf(Color(0xFF8D6428), Color(0xFFF1D28A), Color(0xFFC8963F), Color(0xFFFBE6AB), Color(0xFFA87732))

private object Foil : ShaderBrush() {
    override fun createShader(size: Size): Shader = LinearGradientShader(from = Offset(0f, size.height * 0.2f), to = Offset(size.width, size.height * 0.8f), colors = FoilStops)
}

/**
 * The words of a spine, set: the [title] and the surname, [name], when it has one, and where the
 * middle of each is along the spine, in dp from its head. [gold]: they are pressed in, in foil.
 */
internal class SpineWords(val title: TextLayoutResult, val titleMiddle: Float, val name: TextLayoutResult?, val nameMiddle: Float, val gold: Boolean)

/**
 * Sets the words of a spine [width] by [height] dp: the title as large as it fits in one line
 * above the surname. Where it does not fit even small, the surname goes if that is enough; else a
 * wide spine gives it two lines and a narrow one cuts it short.
 *
 * Laying out text is the dearest thing a spine does, and a title may have ten sizes. So nobody goes
 * through them one by one: the largest says how wide the others will be, and the one that should fit is looked at.
 */
internal fun setWords(measurer: TextMeasurer, density: Density, face: SpineFace, paint: SpineLook, width: Float, height: Float): SpineWords = with(density) {
    ShelfStats.wordsSet.incrementAndGet()
    fun lay(text: String, style: TextStyle, lines: Int = 1, overflow: TextOverflow = TextOverflow.Clip, constraints: Constraints = Constraints()): TextLayoutResult {
        ShelfStats.wordsLaid.incrementAndGet()
        if (Looper.myLooper() == Looper.getMainLooper()) ShelfStats.wordsOnMain++
        return measurer.measure(text, style, overflow, softWrap = lines > 1, maxLines = lines, constraints = constraints)
    }
    val gold = paint.ink == LeatherGold
    // The edge of a letter that is pressed in throws its shadow into it, from above as the title reads.
    val shadow = if (gold) Shadow(Color.Black.copy(alpha = 0.6f), Offset(0.6.dp.toPx(), -0.8.dp.toPx()), 0f) else null
    val base = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, letterSpacing = 0.sp, shadow = shadow)
    fun titleOf(size: Float) = base.copy(fontSize = size.dp.toSp(), lineHeight = (size * 1.2f).dp.toSp()).let { if (gold) it.merge(TextStyle(brush = Foil)) else it.copy(color = paint.ink) }

    val surname = surnameOf(face.authors)?.takeIf { width >= NAME_MIN_WIDTH_DP }
    val name = surname?.let {
        val ink = if (gold) Color(226, 186, 110).copy(alpha = 0.92f) else paint.ink.copy(alpha = 0.88f)
        lay(it, TextStyle(color = ink, fontFamily = Sans, fontSize = minOf(NAME_MOST_DP, width * NAME_OF_WIDTH).dp.toSp(), letterSpacing = 0.sp))
    }
    fun roomFor(name: TextLayoutResult?) = height - FREE_DP - (name?.size?.width?.toDp()?.value ?: 0f)

    // The sizes a title can have, the largest first, and its line in those it was laid out in: above the surname and without it the same ones are asked for.
    val sizes = generateSequence(minOf(TITLE_MOST_DP, width * TITLE_OF_WIDTH)) { if (it <= TITLE_LEAST_DP) null else maxOf(TITLE_LEAST_DP, it - TITLE_STEP_DP) }.toList()
    val laid = arrayOfNulls<TextLayoutResult>(sizes.size)
    fun line(i: Int) = laid[i] ?: lay(face.title, titleOf(sizes[i])).also { laid[i] = it }
    fun long(i: Int) = line(i).size.width.toDp().value
    /** The largest line that is no longer than [room], or null. */
    fun fitting(room: Float): TextLayoutResult? {
        if (long(0) <= room) return line(0)
        if (sizes.size == 1) return null
        // Type is nearly as wide as it is large, but each letter is rounded to whole pixels. So the size that should fit is only where to begin: it is the
        // right one when it fits and the next larger one does not.
        var i = sizes.indexOfFirst { long(0) * it / sizes[0] <= room }.let { if (it < 0) sizes.lastIndex else it.coerceAtLeast(1) }
        if (long(i) <= room) {
            while (i > 1 && long(i - 1) <= room) i--
            return line(i)
        }
        while (i < sizes.lastIndex) if (long(++i) <= room) return line(i)
        return null
    }
    fun put(title: TextLayoutResult, name: TextLayoutResult?) = SpineWords(
        title, TITLE_HEAD_DP + roomFor(name) / 2f, name, height - NAME_FOOT_DP - (name?.size?.width?.toDp()?.value ?: 0f) / 2f, gold,
    )
    name?.let { n -> fitting(roomFor(n))?.let { return put(it, n) } }
    fitting(roomFor(null))?.let { return put(it, null) }
    // Too long for one line: with the surname it is as small as it gets anyway.
    fun cut(room: Float) = lay(
        face.title, titleOf(TITLE_LEAST_DP), lines = if (width >= TWO_LINES_DP) 2 else 1, TextOverflow.Ellipsis,
        Constraints(maxWidth = room.coerceAtLeast(0f).dp.roundToPx(), maxHeight = width.dp.roundToPx()),
    )
    val kept = name?.takeIf { roomFor(it) > TITLE_LEAST_DP * 3 }
    put(cut(roomFor(kept)), kept)
}

/**
 * The words of the spines that were set last, and of those that come next, for the screen alone: a book that comes back into sight, and one that stands on a
 * second shelf, has its words already. The workshop of the light sets its own: drawing writes the colour into what was laid out, and so only one thread may have
 * it at a time.
 */
internal object SetWords {
    /** As many spines as stand on a dozen screens. */
    private const val KEEP = 600

    private data class Key(val face: SpineFace, val width: Float, val height: Float, val density: Density, val fonts: FontFamily.Resolver)

    private val kept = LruCache<Key, SpineWords>(KEEP)

    /** The words of [face] on a spine of this size, from the last time or as [set] sets them now. */
    fun of(face: SpineFace, width: Float, height: Float, density: Density, fonts: FontFamily.Resolver, set: () -> SpineWords): SpineWords {
        val key = Key(face, width, height, density, fonts)
        return kept[key] ?: set().also { kept.put(key, it) }
    }

    fun clear() = kept.evictAll()
}

/** The words of the spine of this book, kept from the last time or set now by [set]. */
private inline fun ShelfItem.words(density: Density, fonts: FontFamily.Resolver, crossinline set: (SpineFace, width: Float, height: Float) -> SpineWords): SpineWords {
    val face = SpineFace(title, authors, spineStyleOf(title))
    val width = spineWidth(pageCount)
    val height = spineHeight(title, format)
    return SetWords.of(face, width, height, density, fonts) { set(face, width, height) }
}

/** The title down the spine, and the surname at its foot where it has room. Neither is heard: the book has said its name, and a screen reader would read it a second time. */
@Composable
private fun BoxScope.SpineText(words: SpineWords) {
    Words(words.title, words.titleMiddle, Modifier)
    if (words.name != null) Words(words.name, words.nameMiddle, Modifier.testTag("surname"))
}

/** One line of a spine, or two, as it was [laid], turned to run down the spine, its middle [middle] dp from the head. */
@Composable
private fun BoxScope.Words(laid: TextLayoutResult, middle: Float, modifier: Modifier) {
    Spacer(
        modifier
            .align(Alignment.TopCenter)
            .layout { measurable, constraints ->
                val turned = measurable.measure(Constraints.fixed(laid.size.height, laid.size.width))
                layout(constraints.maxWidth, constraints.maxHeight.takeIf { constraints.hasBoundedHeight } ?: laid.size.width) {
                    turned.place((constraints.maxWidth - laid.size.height) / 2, (middle.dp.toPx() - laid.size.width / 2f).roundToInt())
                }
            }
            .drawBehind {
                rotate(90f, Offset.Zero) { translate(0f, -size.width) { drawText(laid) } }
            },
    )
}

// ---- what a spine is made of, drawn ----

/** How a spine is round: how bright it is across its width, 1 as its colour is. Light from the upper left, a highlight at 30 %. */
private val RoundStops = arrayOf(0f to 0.42f, 0.05f to 0.70f, 0.16f to 0.97f, 0.30f to 1.08f, 0.50f to 1.0f, 0.72f to 0.80f, 0.90f to 0.54f, 1f to 0.32f)
    .map { (at, bright) -> at to if (bright < 1f) Color.Black.copy(alpha = 1f - bright) else Color(255, 248, 235).copy(alpha = (bright - 1f) * 1.2f) }.toTypedArray()

/** How strongly a material shines along its highlight, and how wide that is to either side, in parts of the width of the spine. */
private fun glossOf(style: SpineStyle): Pair<Float, Float> = when (style) {
    SpineStyle.CLOTH -> 0.04f to 0.30f
    SpineStyle.LEATHER -> 0.17f to 0.14f
    SpineStyle.PAPERBACK -> 0.14f to 0.10f
    SpineStyle.JACKET -> 0.30f to 0.06f
}

private val RuleGold = Color(218, 178, 98).copy(alpha = 0.85f)
private val LineGold = Color(214, 168, 86).copy(alpha = 0.85f)

/** What a spine is made of, drawn once under its title: its material in its colour, what is pressed or printed on it, its roundness, its gloss, its cap and its foot. */
private fun DrawScope.spineSurface(style: SpineStyle, paint: SpineLook, relief: Brush) {
    drawRect(relief, colorFilter = ColorFilter.tint(paint.colour, BlendMode.Multiply))
    val w = size.width / density
    val h = size.height / density
    scaledToDp {
        fun rule(y: Float, high: Float, colour: Color) = drawRect(colour, Offset(0f, y), Size(w, high))
        when (style) {
            SpineStyle.CLOTH -> {
                rule(6f, 1.4f, RuleGold)
                rule(9f, 0.6f, RuleGold)
                rule(h - 9f, 1.4f, RuleGold)
            }
            SpineStyle.LEATHER -> RaisedBands.forEach { at ->
                // A band is a small cylinder of its own: lit above, in shade below, a gold line on either side.
                val y = h * at
                val bright = Color(255, 235, 205)
                drawRect(
                    Brush.verticalGradient(
                        0f to bright.copy(alpha = 0f), 0.25f to bright.copy(alpha = 0.30f), 0.5f to Color.Black.copy(alpha = 0.05f),
                        0.75f to Color.Black.copy(alpha = 0.50f), 1f to Color.Black.copy(alpha = 0f), startY = y - 2.8f, endY = y + 4.6f,
                    ),
                    Offset(0f, y - 2.8f), Size(w, 7.4f),
                )
                rule(y - 4.4f, 0.7f, LineGold)
                rule(y + 5.2f, 0.7f, LineGold)
            }
            // A paperback has two creases down its spine.
            SpineStyle.PAPERBACK -> for (u in floatArrayOf(0.28f, 0.62f)) drawRect(Color.White.copy(alpha = 0.14f), Offset(w * u, 0f), Size(0.5f, h))
            SpineStyle.JACKET -> {
                // The printed bands of the jacket, at its head and its foot.
                val printed = Color.Black.copy(alpha = JACKET_BAND_DEPTH)
                drawRect(printed, Offset(0f, h * JACKET_HEAD_FROM), Size(w, h * JACKET_HEAD))
                drawRect(printed, Offset(0f, h * JACKET_TAIL_FROM), Size(w, h * JACKET_TAIL))
            }
        }
        // The round back, and the gloss along its highlight.
        drawRect(Brush.horizontalGradient(*RoundStops, startX = 0f, endX = w), Offset.Zero, Size(w, h))
        val (shine, wide) = glossOf(style)
        val from = w * (0.29f - wide)
        drawRect(
            Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = shine), Color.White.copy(alpha = 0f)), startX = from, endX = w * (0.29f + wide)),
            Offset(from, 0f), Size(2 * w * wide, h),
        )
        // The cap at its head, turned over, and the shade at its foot.
        drawRect(
            Brush.verticalGradient(0f to Color(255, 245, 225).copy(alpha = 0.35f), 0.25f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0f), startY = 0f, endY = 5f),
            Offset.Zero, Size(w, 5f),
        )
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.40f)), startY = h - 14f, endY = h), Offset(0f, h - 14f), Size(w, 14f))
    }
}
