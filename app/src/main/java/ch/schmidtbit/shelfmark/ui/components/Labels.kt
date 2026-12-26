package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

// The labels that one chooses a list by ("Alle 11", "Am Lesen 0" and so on) hang in front of the
// bookcase. The shelves run on behind them, up to the title bar: cut off at the lower edge of the
// labels they would end in mid-air, and the piece of wall behind the labels would look like a strip
// that somebody glued over the bookcase. Only the labels themselves are in the way. What falls
// between them, a glance or a finger, gets to the shelf behind.

/**
 * What hangs in front of the upper end of the shelves, as far as the shelves have to know of it:
 * they run on behind it, and nobody has to look for a book there. The shelves read this where they
 * are measured and drawn, so nothing is composed again for it.
 */
@Stable
class Overhang internal constructor(internal val scroll: ScrollState) {
    /** How high all of it is, in pixels. */
    var height by mutableIntStateOf(0)
        internal set

    /** Where each label begins in their row and where it ends, and how high the row is, in pixels. */
    internal var labels by mutableStateOf(emptyList<IntRange>())
    internal var row by mutableIntStateOf(0)
}

@Composable
fun rememberOverhang(): Overhang {
    val scroll = rememberScrollState()
    return remember(scroll) { Overhang(scroll) }
}

/**
 * Shelves, or what is there in their place, with [over] in front of their upper end: one thing below
 * the other, the row of labels last (see [LabelRow]). What is [below] gets the room under all of
 * that as its place. Shelves that are told of the [overhang] run on behind it from there.
 */
@Composable
fun BehindLabels(overhang: Overhang, over: @Composable () -> Unit, modifier: Modifier = Modifier, below: @Composable () -> Unit) {
    // In this order the labels are in front. A screen reader still comes to them first: see [firstRead].
    Layout(contents = listOf(below, over), modifier = modifier.fillMaxSize().semantics { isTraversalGroup = true }) { (place, front), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val hanging = front.map { it.measure(loose) }
        val height = hanging.sumOf { it.height }
        // Measured first, so whatever is below knows it at once.
        overhang.height = height
        val standing = place.map { it.measure(loose.copy(maxHeight = (constraints.maxHeight - height).coerceAtLeast(0))) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            standing.forEach { it.place(0, height) }
            var y = 0
            hanging.forEach {
                it.place(0, y)
                y += it.height
            }
        }
    }
}

/** For what hangs in front of the shelves: a screen reader reads it before them, in the order it hangs there. */
fun Modifier.firstRead(): Modifier = semantics { traversalIndex = -1f }

private val LABEL_EDGE = 16.dp
private val LABEL_GAP = 8.dp

/** The row of [labels] in front of the shelves, side by side. A swipe sideways moves them, wherever in the row it begins. */
@Composable
fun LabelRow(overhang: Overhang, modifier: Modifier = Modifier, labels: @Composable () -> Unit) {
    Layout(
        labels,
        modifier.fillMaxWidth().firstRead().testTag("labels").letsThrough().horizontalScroll(overhang.scroll),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val edge = LABEL_EDGE.roundToPx()
        val gap = LABEL_GAP.roundToPx()
        val placed = measurables.map { it.measure(loose) }
        var x = edge
        val places = placed.map { label -> (x until x + label.width).also { x += label.width + gap } }
        val height = placed.maxOfOrNull { it.height } ?: 0
        overhang.labels = places
        overhang.row = height
        layout(maxOf(constraints.minWidth, (places.lastOrNull()?.last ?: 0) + 1 + edge), height) {
            placed.forEachIndexed { i, label -> label.place(places[i].first, 0) }
        }
    }
}

/**
 * Right behind each label and in front of the shelves that [list] scrolls. A finger on a label gets no
 * further than this, so that no book behind it opens as well, and a swipe up or down that begins on
 * a label moves the shelves, with their [effect] at their end.
 */
@Composable
internal fun LabelGuards(overhang: Overhang, list: ScrollableState, effect: OverscrollEffect?) {
    val count = overhang.labels.size
    Layout(
        // For a screen reader there is nothing here.
        content = { repeat(count) { Spacer(Modifier.clearAndSetSemantics { }.scrollable(list, Orientation.Vertical, effect, reverseDirection = true)) } },
    ) { measurables, constraints ->
        val labels = overhang.labels
        val guards = measurables.mapIndexedNotNull { i, guard -> labels.getOrNull(i)?.let { it.first to guard.measure(Constraints.fixed(it.last - it.first + 1, overhang.row)) } }
        layout(constraints.maxWidth, 0) {
            // The row of labels ends where the place of the shelves begins.
            guards.forEach { (x, guard) -> guard.place(x - overhang.scroll.value, -overhang.row) }
        }
    }
}

/** What is touched here and is not taken gets to what is behind as well. */
private fun Modifier.letsThrough(): Modifier = this then LetsThrough

private data object LetsThrough : ModifierNodeElement<LetsThroughNode>() {
    override fun create() = LetsThroughNode()
    override fun update(node: LetsThroughNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "letsThrough"
    }
}

private class LetsThroughNode : Modifier.Node(), PointerInputModifierNode {
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) = Unit
    override fun onCancelPointerInput() = Unit
    override fun sharePointerInputWithSiblings(): Boolean = true
}

// ---- the shelves behind them ----

/** For a list that runs on behind the [overhang] above its place, and behind what covers the lower end of it, [covered] high. */
internal fun Modifier.runsOn(overhang: Overhang?, covered: Dp): Modifier = layout { measurable, constraints ->
    val up = overhang?.height ?: 0
    val list = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + up + covered.roundToPx()))
    layout(constraints.maxWidth, constraints.maxHeight) { list.place(0, -up) }
}

/** The [padding] of a list in its place, for one that runs on behind the [overhang]: at its beginning everything is where it would be without. */
internal class PaddingBehind(private val padding: PaddingValues, private val overhang: Overhang, private val density: Density) : PaddingValues {
    // To the pixel: rounded as it is for a list that begins at its place.
    override fun calculateTopPadding(): Dp = with(density) { (overhang.height + padding.calculateTopPadding().roundToPx()).toDp() }
    override fun calculateBottomPadding(): Dp = padding.calculateBottomPadding()
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = padding.calculateLeftPadding(layoutDirection)
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = padding.calculateRightPadding(layoutDirection)
}

/**
 * Scrolls what gets the focus of a keyboard to where nothing is in front of it: below the [overhang]
 * and above the lowest [covered] pixels. Otherwise as the phone [usual]ly does.
 */
internal class ClearView(private val usual: BringIntoViewSpec, private val overhang: Overhang?, private val covered: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val above = overhang?.height ?: 0
        return usual.calculateScrollDistance(offset - above, size, containerSize - above - covered)
    }
}

/**
 * The same for a screen reader. It asks what scrolls to show the thing it turns to, and a [list] that
 * runs on behind the labels thinks that thing is there to be seen. So it also asks this, which is as
 * large as what is really free of them.
 */
internal fun Modifier.freeOf(list: ScrollableState): Modifier = semantics {
    scrollBy { _, y ->
        list.dispatchRawDelta(y)
        true
    }
}
