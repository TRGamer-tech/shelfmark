package ch.schmidtbit.shelfmark.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.inks
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How long a slip takes to come up, and how far or how fast a finger has to push it down before it goes. */
private const val RISE_MS = 220
private val PUSHED_FAR = 56.dp
private val PUSHED_FAST = 500.dp

/** It leaves at least so much of the page free above it, whatever stands on it. */
private const val HIGHEST = 0.46f

/** Follows the finger that pushes a slip down. What is on it scrolls first. */
@Stable
private class Pushing(private val scope: CoroutineScope, private val far: Float, private val fast: Float, private val gone: () -> Unit) : NestedScrollConnection {
    /** How far down it was pushed, in pixels. It is read while the slip is placed. */
    var down by mutableFloatStateOf(0f)
        private set

    private var going: Job? = null

    /** Gives back how much of [by] was its way. */
    fun follow(by: Float): Float {
        going?.cancel()
        val before = down
        down = (before + by).coerceAtLeast(0f)
        return down - before
    }

    fun letGo(speed: Float) {
        if (down > far || speed > fast) gone() else going = scope.launch { animate(down, 0f, animationSpec = tween(RISE_MS)) { at, _ -> down = at } }
    }

    fun up() {
        going?.cancel()
        down = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y < 0f && down > 0f) Offset(0f, follow(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y > 0f) Offset(0f, follow(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (down <= 0f) return Velocity.Zero
        letGo(available.y)
        return available
    }
}

/**
 * The slip of a day or of a month: it slides up from below when something is tapped on the furniture, whose [shown] is on it, and the page
 * goes on behind it, so that the next tap shows the next one. It goes with its cross, a push down and Back. The date it is
 * about ([stamp]) is stamped at its head. [under] is how much of its lower end lies behind something else.
 */
@Composable
internal fun <T : Any> BoxScope.RisingSlip(shown: T?, stamp: @Composable (T) -> String, under: Dp, high: Dp, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.(T) -> Unit) {
    val motion = LocalMotion.current
    // What it says while it goes away.
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    BackHandler(enabled = shown != null, onBack = onDismiss)
    AnimatedVisibility(
        visible = shown != null,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = if (motion) slideInVertically(tween(RISE_MS)) { it } else EnterTransition.None,
        exit = if (motion) slideOutVertically(tween(RISE_MS)) { it } else ExitTransition.None,
    ) {
        val here = last ?: return@AnimatedVisibility
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val push = remember(density, onDismiss) { with(density) { Pushing(scope, PUSHED_FAR.toPx(), PUSHED_FAST.toPx(), onDismiss) } }
        LaunchedEffect(here, push) { push.up() }
        val name = stamp(here)
        Slip(
            modifier
                .padding(horizontal = 14.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .offset { IntOffset(0, push.down.roundToInt()) }
                .draggable(rememberDraggableState { push.follow(it) }, Orientation.Vertical, onDragStopped = { push.letGo(it) })
                .nestedScroll(push)
                .semantics {
                    paneTitle = name
                    isTraversalGroup = true
                    dismiss { onDismiss(); true }
                },
            toRead = true,
        ) {
            Column(Modifier.padding(start = 20.dp, end = 8.dp, bottom = under)) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Stamp(name, Modifier.testTag("slipDate"), size = 16f)
                    Spacer(Modifier.weight(1f))
                    val close = stringResource(R.string.action_close)
                    Box(Modifier.clickable(role = Role.Button, onClick = onDismiss).semantics { contentDescription = close }.testTag("slipClose").size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = inks().soft, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.padding(end = 12.dp).heightIn(max = high * HIGHEST).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) { content(here) }
            }
        }
    }
}

/** A book on such a slip: a ruled line with its title and author, and in red pencil what there is to say about it. A tap opens it. */
@Composable
internal fun SlipBook(book: Book, onOpen: () -> Unit, modifier: Modifier = Modifier, last: Boolean = false, remark: @Composable (() -> Unit)? = null) {
    val inks = inks()
    Beside(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag("slipBook")
            .drawBehind { if (!last) drawLine(inks.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx(), alpha = 0.3f) }
            .heightIn(min = 48.dp)
            .padding(vertical = 5.dp),
        wraps = true,
    ) {
        Column {
            Text(book.title, color = inks.ink, style = Print(17f, 21f, weight = 600), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.authors.isNotBlank()) Text(book.authors, color = inks.soft, style = Print(14f, 17f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box { remark?.invoke() }
    }
}
