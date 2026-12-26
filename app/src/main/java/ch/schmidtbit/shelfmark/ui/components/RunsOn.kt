package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import ch.schmidtbit.shelfmark.ui.paper.FollowsList

// The shelves fill the whole screen. They run on under the status bar, and behind the card index or
// whatever else stands at the lower edge: cut off there they would end in mid-air. But nobody should
// have to look for a book there. So what a keyboard or a screen reader turns to comes out from
// behind it, and the first and the last shelf can be scrolled to where nothing is in front of them.

/**
 * The place of a [list] that runs on behind what lies over its ends, the uppermost [above] and the lowest [covered] of the place. The [content] is that
 * list and wears the modifier it is given: with that it is larger than what is free of it, and so needs the padding of [runsOn] too.
 */
@Composable
internal fun RunsOn(list: LazyListState, above: Dp, covered: Dp, modifier: Modifier = Modifier, content: @Composable (Modifier) -> Unit) {
    FollowsList(list)
    val density = LocalDensity.current
    val usual = LocalBringIntoViewSpec.current
    val clear = remember(usual, above, covered, density) { with(density) { ClearView(usual, above.toPx(), covered.toPx()) } }
    Box(modifier.fillMaxSize().padding(top = above, bottom = covered).freeOf(list)) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides clear) { content(Modifier.runsOn(above, covered)) }
    }
}

/** A [list] that shows something else than before begins at its top again: there a note says what it is. [shown] stands for what it shows. */
@Composable
internal fun BeginsAnew(list: LazyListState, shown: Any?) {
    var before by rememberSaveable { mutableIntStateOf(shown.hashCode()) }
    LaunchedEffect(shown) {
        val now = shown.hashCode()
        if (now != before) {
            before = now
            list.scrollToItem(0)
        }
    }
}

/** The [padding] of a list that runs on: at its beginning and at its end everything is where it would be if it did not. */
internal fun runsOn(padding: PaddingValues, above: Dp, covered: Dp): PaddingValues = object : PaddingValues {
    override fun calculateTopPadding(): Dp = above + padding.calculateTopPadding()
    override fun calculateBottomPadding(): Dp = covered + padding.calculateBottomPadding()
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = padding.calculateLeftPadding(layoutDirection)
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = padding.calculateRightPadding(layoutDirection)
}

private fun Modifier.runsOn(above: Dp, covered: Dp): Modifier = layout { measurable, constraints ->
    val up = above.roundToPx()
    val list = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + up + covered.roundToPx()))
    layout(constraints.maxWidth, constraints.maxHeight) { list.place(0, -up) }
}

/** Scrolls what gets the focus of a keyboard to where nothing is in front of it: below the uppermost [above] pixels and above the lowest [covered] ones. Otherwise as the phone [usual]ly does. */
internal class ClearView(private val usual: BringIntoViewSpec, private val above: Float, private val covered: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        usual.calculateScrollDistance(offset - above, size, containerSize - above - covered)
}

/**
 * The same for a screen reader. It asks what scrolls to show the thing it turns to, and a [list] that
 * runs on thinks that a thing behind what lies over its ends is there to be seen. So it also asks this,
 * which is as large as what is really free.
 */
private fun Modifier.freeOf(list: ScrollableState): Modifier = semantics {
    scrollBy { _, y ->
        list.dispatchRawDelta(y)
        true
    }
}
