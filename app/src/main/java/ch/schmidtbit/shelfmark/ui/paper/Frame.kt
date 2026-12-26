package ch.schmidtbit.shelfmark.ui.paper

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.ui.theme.WallFace
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The frame of every page: the whole screen is the scene. The way around is a card index at the lower
// edge, the way back the ribbon of a book, and nothing else frames a page: no bar at the top, none
// below. This file has both, the light over a scene, and the two scenes there are: a desk that papers
// lie on, and the wall with furniture in front of it.

// ---- the card index ----

/** The paper of the cards of the index. The first is also that of every other card that is pulled up. */
enum class TabColour(private val day: Color, private val night: Color) {
    CREAM(Color(0xFFE8D2A2), Color(0xFFDAB980)),
    SAGE(Color(0xFFC1C691), Color(0xFFB6AF73)),
    BLUE(Color(0xFFB0BDB2), Color(0xFFA6A78C)),
    OCHRE(Color(0xFFE5BC6C), Color(0xFFD7A656)),
    ROSE(Color(0xFFDEA784), Color(0xFFD19369)),
    ;

    fun of(night: Boolean): Color = if (night) this.night else day
}

/** A card of the index: a page by its [name] and its [icon]. Things to know there are on a small flag at its corner, none when [flag] is 0. */
@Immutable
data class IndexTab(val name: String, val icon: ImageVector, val colour: TabColour, val tag: String, val flag: Int = 0, val flagTag: String = "")

/** The card of the open page: standing in its box, or pulled up. */
@Stable
class CardState internal constructor(up: Boolean) {
    /** Whether it is up, or on its way there. */
    var up by mutableStateOf(up)
        private set

    /** How far it is out, from 0 to 1. It is read while things are placed, so that pulling composes nothing. */
    internal var rise by mutableFloatStateOf(if (up) 1f else 0f)

    /** Whether a finger is on it. */
    internal var held by mutableStateOf(false)

    /** Whether it looks out of its box for a moment (see [peek]). */
    private var looking by mutableStateOf(false)

    /** Whether there is anything of it to see. */
    internal val out by derivedStateOf { this.up || held || looking || rise > 0f }

    /** How far it comes out, in pixels, once it has been measured. */
    internal var high by mutableFloatStateOf(0f)

    fun pull() { up = true }

    fun push() { up = false }

    fun turn() { up = !up }

    /**
     * Lets the card look out of its box, [high] pixels of it, and go back by itself, so that whoever sees it knows that there is something to pull.
     * Whoever takes hold of it meanwhile has it.
     */
    suspend fun peek(high: Float) {
        if (out) return
        looking = true
        try {
            // It has to be there before it is known how high it is.
            repeat(2) { withFrameNanos { } }
            if (this.high <= 0f) return
            val to = (high / this.high).coerceAtMost(1f)
            fun at(rise: Float) { if (!up && !held) this.rise = rise }
            animate(0f, to, animationSpec = tween(PEEK_MS)) { now, _ -> at(now) }
            delay(PEEK_STAYS_MS)
            animate(to, 0f, animationSpec = tween(PEEK_MS)) { now, _ -> at(now) }
        } finally {
            looking = false
            if (!up && !held) rise = 0f
        }
    }

    companion object {
        internal val Saver = Saver<CardState, Boolean>(save = { it.up }, restore = { CardState(it) })
    }
}

@Composable
fun rememberCardState(up: Boolean = false): CardState = rememberSaveable(saver = CardState.Saver) { CardState(up) }

/** How long the card takes for its way. */
private const val PULL_MS = 220

/** How long it takes to look out of its box, and how long it stays like that. */
private const val PEEK_MS = 300
private const val PEEK_STAYS_MS = 900L

/** A finger that is this fast when it lets go decides by itself where the card goes, in dp in a second. */
private val FAST = 500.dp

/** Moves the card of [state]: with the finger, and the rest of the way by itself. */
private class CardMover(private val state: CardState, private val scope: CoroutineScope, private val motion: Boolean, private val fast: Float) : NestedScrollConnection {
    private var going: Job? = null

    /** All the way up or down, from where it is. */
    fun settle() {
        going?.cancel()
        val target = if (state.up) 1f else 0f
        if (!motion) state.rise = target
        else if (state.rise != target) going = scope.launch { animate(state.rise, target, animationSpec = tween(PULL_MS)) { at, _ -> state.rise = at } }
    }

    /** Follows a finger that went [by] pixels down. Gives back how much of that was its way. */
    fun follow(by: Float): Float {
        if (state.high <= 0f) return 0f
        going?.cancel()
        val before = state.rise
        state.rise = (before - by / state.high).coerceIn(0f, 1f)
        return (before - state.rise) * state.high
    }

    fun letGo(speed: Float) {
        state.held = false
        val up = when {
            speed > fast -> false
            speed < -fast -> true
            else -> state.rise > 0.5f
        }
        if (up) state.pull() else state.push()
        settle()
    }

    // What is on the card scrolls first. Pulled down further than its beginning, the card goes down.

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y < 0f && state.rise < 1f) Offset(0f, follow(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y > 0f) Offset(0f, follow(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (state.rise >= 1f) return Velocity.Zero
        letGo(available.y)
        return available
    }
}

// Measures of the index, in dp from the lower edge of the screen up.

/** The box: a rim of wood, and in front of the tabs the edges of more cards. */
private const val RIM = 12f
private const val EDGES_FROM = 9f
private const val EDGES = 9f

/** The tabs stand this high above the lower edge. */
private const val TABS_FROM = 16f
private const val TAB_HIGH = 40f
private const val OPEN_HIGH = 52f

/** How wide they are on a screen of 360, with 13 free at the sides and 4 between them. */
private const val TAB_WIDE = 50f
private const val OPEN_WIDE = 118f
private const val TABS_SIDE = 13f
private const val TABS_BETWEEN = 4f

/** A pulled card has 6 free at the sides, reaches 4 behind its tab, and leaves this much of the screen free above it. */
private const val CARD_SIDE = 6f
private const val CARD_BEHIND = 20f
private const val CARD_FOOT = 27f
private const val CARD_LEAVES = 120f

/** On a wide screen it is no wider than this and stands above its tab. */
private const val CARD_WIDEST = 460f

/** On a wide screen the tabs stand in the middle and are together no wider than this. */
private const val INDEX_WIDEST = 640f

/** A strip that looks out behind the tabs is this high and stands this far above the lower edge. */
private const val STRIP_HIGH = 34f
private const val STRIP_FROM = 52f

/** What the index covers of a page, without the bar for gestures below it: as high as the open tab. */
val INDEX_HIGH: Dp = (TABS_FROM + OPEN_HIGH).dp

/** How much more it covers while a strip looks out behind its tabs, and what the strip covers of a page without the index. */
val STRIP_ABOVE: Dp = (STRIP_FROM + STRIP_HIGH).dp - INDEX_HIGH
val STRIP_ALONE: Dp = STRIP_HIGH.dp

/**
 * The card index at the lower edge, the way around: a card with a tab for each of the main pages. The one of the open page ([selected])
 * is wider and has its name. A tap on another one opens its page ([onSelect]); a tap on it, or a swipe up from it, pulls the [card] up, which has what
 * can be done on the page. Down again it goes with the tab, a swipe, a tap beside it, Back and Escape.
 *
 * A single tab is as wide as its name: the card of a page that stands behind another. [strip] stands behind the tabs and looks out above them.
 */
@Composable
fun CardIndex(
    tabs: List<IndexTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    state: CardState = rememberCardState(),
    strip: (@Composable () -> Unit)? = LocalStrip.current,
    card: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val night = byNight()
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val fast = with(LocalDensity.current) { FAST.toPx() }
    val mover = remember(state, scope, motion, fast) { CardMover(state, scope, motion, fast) }
    LaunchedEffect(state.up, mover) { mover.settle() }
    BackHandler(enabled = card != null && state.up) { state.push() }
    val drag = if (card == null) Modifier else Modifier.draggable(
        rememberDraggableState { mover.follow(it) }, Orientation.Vertical,
        onDragStarted = { state.held = true },
        onDragStopped = { mover.letGo(it) },
    )
    val open = tabs.getOrNull(selected)
    // The tab of the page that opens gets wider while the one before it gets narrower.
    val widths = tabs.mapIndexed { i, _ -> animateFloatAsState(if (i == selected) 1f else 0f, if (motion) tween(PULL_MS) else snap(), label = "tab") }
    IndexLayout(
        modifier.onKeyEvent { event -> (event.key == Key.Escape && state.up).also { if (it && event.type == KeyEventType.KeyUp) state.push() } },
        state = state,
        opened = { widths[it].value },
        selected = selected,
        strip = strip,
        tabs = {
            tabs.forEachIndexed { i, tab ->
                if (i == selected) OpenTab(tab, night, state, card != null, drag) { if (card != null) state.turn() }
                else ClosedTab(tab, night) { onSelect(i) }
            }
        },
        beside = { mover.settle(); state.push() },
        card = if (card == null || open == null || !state.out) null else ({
            PulledPaper(open.name, open.colour.of(night), drag.nestedScroll(mover), card)
        }),
    )
}

/** Puts the parts of the index in their places: the tabs, the card behind the open one, the edges and the rim in front of all of them. */
@Composable
private fun IndexLayout(
    modifier: Modifier,
    state: CardState,
    opened: (Int) -> Float,
    selected: Int,
    strip: (@Composable () -> Unit)?,
    tabs: @Composable () -> Unit,
    beside: (() -> Unit)?,
    card: (@Composable () -> Unit)?,
) {
    val gestures = WindowInsets.navigationBars
    val keyboard = WindowInsets.navigationBars.union(WindowInsets.ime)
    val sides = AtTheSides
    Layout(
        contents = listOf(
            { if (card != null && beside != null) Beside(state, beside) },
            { if (strip != null) strip() },
            tabs,
            { if (card != null) card() },
            { Box3D() },
        ),
        modifier = modifier.fillMaxSize(),
    ) { (dark, strips, cards, pulled, box), constraints ->
        fun px(dp: Float) = dp.dp.roundToPx()
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        // Only a card that is up needs to be seen above the keyboard: on the page it is of use to something else, which the tabs must not cover.
        val under = (if (state.out) keyboard else gestures).getBottom(this)
        // The lower edge as the pictures have it: the bar for gestures and the keyboard are below it.
        val base = h - under
        val side = sides.getLeft(this, layoutDirection)
        val clear = w - side - sides.getRight(this, layoutDirection)
        val index = minOf(clear, px(INDEX_WIDEST))
        val left = side + (clear - index) / 2
        val veil = dark.map { it.measure(Constraints.fixed(w, h)) }
        // It goes on behind the tabs down into the box.
        val behind = strips.map { it.measure(Constraints.fixed(index - 2 * px(TABS_SIDE), px(STRIP_FROM + STRIP_HIGH - EDGES_FROM))) }
        val alone = cards.size == 1
        val free = index - 2 * px(TABS_SIDE) - (cards.size - 1) * px(TABS_BETWEEN)
        val whole = (cards.size - 1) * TAB_WIDE + OPEN_WIDE
        val widths = IntArray(cards.size) { i -> (free * (TAB_WIDE + (OPEN_WIDE - TAB_WIDE) * opened(i)) / whole).roundToInt() }
        val standing = cards.mapIndexed { i, tab ->
            val high = px(TAB_HIGH + (OPEN_HIGH - TAB_HIGH) * opened(i))
            tab.measure(if (alone) Constraints(px(OPEN_WIDE), free, high, high) else Constraints.fixed(widths[i], high))
        }
        val most = (base - px(CARD_LEAVES)).coerceAtLeast(px(CARD_LEAVES))
        val room = clear - 2 * px(CARD_SIDE)
        val wide = if (room > px(INDEX_WIDEST)) px(CARD_WIDEST) else room
        val sheet = pulled.map { it.measure(Constraints(wide, wide, 0, most)) }
        // The tab goes up by what is on the card; the card itself goes on behind the box.
        sheet.firstOrNull()?.let { state.high = (it.height - px(CARD_BEHIND)).toFloat() }
        val front = box.map { it.measure(Constraints.fixed(w, px(EDGES_FROM + EDGES) + under)) }
        layout(w, h) {
            veil.forEach { it.place(0, 0) }
            behind.forEach { it.place(left + px(TABS_SIDE), base - px(STRIP_FROM + STRIP_HIGH)) }
            val places = IntArray(standing.size)
            var x = left + px(TABS_SIDE)
            standing.forEachIndexed { i, tab ->
                places[i] = x
                x += tab.width + px(TABS_BETWEEN)
            }
            standing.forEachIndexed { i, tab -> if (i != selected) tab.place(places[i], base - px(TABS_FROM) - tab.height) }
            // It begins a little before its tab.
            val first = side + px(CARD_SIDE)
            val from = if (wide == room) first else ((places.getOrNull(selected) ?: left) - px(CARD_SIDE)).coerceIn(first, first + room - wide)
            sheet.forEach { it.placeWithLayer(from, base - it.height) { translationY = (1f - state.rise) * it.height } }
            standing.getOrNull(selected)?.let { tab ->
                tab.placeWithLayer(places[selected], base - px(TABS_FROM) - tab.height) { translationY = -state.rise * state.high }
            }
            front.forEach { it.place(0, base - px(EDGES_FROM + EDGES)) }
        }
    }
}

/** What lies beside a card that is pulled up: the page, a little darker. A tap there pushes the card down; while it only looks out, or is on its way down, the page has its taps itself. */
@Composable
private fun Beside(state: CardState, onTap: () -> Unit) {
    val taps = if (state.up || state.held) Modifier.pointerInput(onTap) { detectTapGestures { onTap() } } else Modifier
    Spacer(Modifier.drawBehind { drawRect(Color.Black, alpha = DARK_BEHIND_A_CARD * state.rise) }.then(taps))
}

internal val OnTab = Color(0xFF3A2C20)
internal val OnOpenTab = Color(0xFF2A1C10)

/** Light on the paper of a tab: from above, and a fine edge that catches it. */
internal fun Modifier.lit(corner: Float, above: Float, below: Float = 0f, shaded: Boolean = true): Modifier = drawWithCache {
    val line = 1.dp.toPx()
    val round = CornerRadius(corner.dp.toPx())
    fun shape(dy: Float) = Path().apply { addRoundRect(RoundRect(Rect(Offset(0f, dy), size), topLeft = round, topRight = round)) }
    val whole = shape(0f)
    // What a sheet that lies one lower leaves free at the top.
    val edge = Path().apply { op(whole, shape(line), PathOperation.Difference) }
    val light = Color(255, 252, 240)
    val shade = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.35f to Color.White.copy(alpha = 0f), 0.351f to Color(60, 30, 8).copy(alpha = 0f), 1f to Color(60, 30, 8).copy(alpha = 0.20f))
    onDrawWithContent {
        drawPath(edge, light, alpha = above)
        if (below > 0f) drawRect(light, Offset(0f, size.height - line), Size(size.width, line), alpha = below)
        drawContent()
        if (shaded) drawPath(whole, shade)
    }
}

@Composable
private fun ClosedTab(tab: IndexTab, night: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .selectable(false, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = if (tab.flag > 0) "${tab.name}, ${tab.flag}" else tab.name }
            .testTag(tab.tag)
            .paper(Paper.CARD, Corners(9f, 0f), tab.colour.of(night), Shades.TAB, light = false)
            .lit(9f, above = 0.7f, below = 0.65f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(tab.icon, contentDescription = null, tint = OnTab, modifier = Modifier.padding(bottom = 3.dp).size(22.dp))
        Flag(tab)
    }
}

/** The tab of the open page. What a tap on it does is said to a screen reader too, and it can pull the card and push it back by name. */
@Composable
private fun OpenTab(tab: IndexTab, night: Boolean, state: CardState, pulls: Boolean, drag: Modifier, onClick: () -> Unit) {
    val says = stringResource(if (state.up) R.string.card_push else R.string.card_pull)
    Box(
        Modifier
            .then(drag)
            .semantics {
                if (pulls) {
                    onClick(label = says, action = null)
                    if (state.up) collapse { state.push(); true } else expand { state.pull(); true }
                }
            }
            .selectable(true, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
            .testTag(tab.tag)
            .paper(Paper.CARD, Corners(9f, 0f), tab.colour.of(night), Shades.OPEN_TAB, light = false)
            .lit(9f, above = 0.8f),
        contentAlignment = Alignment.Center,
    ) {
        OnLabel {
            Row(Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp).fitted(), verticalAlignment = Alignment.CenterVertically) {
                Icon(tab.icon, contentDescription = null, tint = OnOpenTab, modifier = Modifier.size(21.dp))
                Text(tab.name, Modifier.padding(horizontal = 7.dp), color = OnOpenTab, style = Cover(15.5f, 16f, spacing = 0.1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // The chevron points down while the card is up. It is 17 wide, but its sides are empty.
                if (pulls) Icon(
                    Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = OnOpenTab.copy(alpha = 0.55f),
                    modifier = Modifier.width(11.dp).offset(x = (-1).dp).wrapContentWidth(Alignment.Start, unbounded = true).size(17.dp).graphicsLayer { rotationZ = 180f * state.rise },
                )
            }
        }
        Flag(tab)
    }
}

/** On a tab the reader's letter size counts up to a certain point, as on every label. */
@Composable
private fun OnLabel(content: @Composable () -> Unit) = OnFurniture(1f, content)

/** Things to know, on a small paper flag at the upper right corner of a tab. */
@Composable
private fun BoxScope.Flag(tab: IndexTab) {
    if (tab.flag <= 0) return
    val red = inks().stampRed
    OnLabel {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 4.dp, y = (-6).dp)
                .graphicsLayer { rotationZ = 4f }
                .defaultMinSize(minWidth = 16.dp)
                .height(16.dp)
                .paper(Paper.CARD, Corners(1.5f), red, FlagShades, light = false)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(tab.flag.toString(), Modifier.testTag(tab.flagTag), color = Color.White, style = Label(10.5f, 13f, bold = true, spacing = 0f), maxLines = 1)
        }
    }
}

private val FlagShades = Shades(Color(20, 8, 2), Shade(0.5f, 1f, 1f, 0.45f))

/** The card that is pulled up: the paper of its tab, as high as what is on it, which scrolls where there is more. */
@Composable
private fun PulledPaper(name: String, colour: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    PaperTheme(Paper.CARD) {
        Box(
            Modifier
                .paper(Paper.CARD, Corners(8f, 0f), colour, Shades.PULLED, light = false)
                .lit(8f, above = 0.8f, shaded = false)
                // A tap on the card itself is not one beside it.
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics { paneTitle = name; isTraversalGroup = true }
                .testTag("pulledCard"),
        ) {
            Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(CardInside).padding(bottom = (CARD_BEHIND + CARD_FOOT).dp), content = content)
        }
    }
}

/** The box the cards stand in, seen from the front: the edges of the cards behind, and the rim of wood, which goes on below the bar for gestures. */
@Composable
private fun Box3D() {
    val night = byNight()
    val resources = LocalContext.current.resources
    val density = LocalDensity.current.density
    val rim = remember(resources, night, density) { PieceDrawing(resources, "rim", night, Color.Unspecified, density) }
    val edges = if (night) listOf(Color(0xFFCDB892), Color(0xFF8D7650), Color(0xFFD9C6A2), Color(0xFF7C6542)) else listOf(Color(0xFFF7ECD2), Color(0xFFC4AD83), Color(0xFFFFF6E0), Color(0xFFB39A6E))
    Spacer(
        Modifier
            .pointerInput(Unit) { detectTapGestures { } }
            .drawWithCache {
                val from = EDGES.dp.toPx() + EDGES_FROM.dp.toPx() - RIM.dp.toPx()
                onDrawBehind {
                    shadeAbove(5.dp.toPx(), 0f, size.width - 10.dp.toPx(), 3.dp.toPx(), 0.30f)
                    cardEdges(edges)
                    shadeAbove(0f, from, size.width, 4.5.dp.toPx(), 0.42f)
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        native.save()
                        native.translate(0f, from)
                        val high = RIM.dp.toPx()
                        rim.draw(native, size.width, high)
                        // Below it the wood goes on: the same plank, drawn wider and a little in shade.
                        val rest = size.height - from - high
                        if (rest > 0f) {
                            native.clipRect(0f, high - 1f, size.width, high + rest)
                            native.translate(0f, high - 1f - 0.35f * high * (rest + 2f) / (0.5f * high))
                            native.scale(1f, (rest + 2f) / (0.5f * high))
                            rim.draw(native, size.width, high)
                        }
                        native.restore()
                    }
                    val rest = size.height - from - RIM.dp.toPx()
                    if (rest > 0f) drawRect(Color.Black, Offset(0f, size.height - rest), Size(size.width, rest), alpha = 0.12f)
                }
            },
    )
}

/** The edges of the cards that stand in the box, one behind the other: light paper with dark gaps, 3 for two of them. */
private fun DrawScope.cardEdges(colours: List<Color>) {
    val left = 5.dp.toPx()
    val wide = size.width - 2 * left
    val stops = floatArrayOf(0f, 1.1f, 1.7f, 2.6f, 3f)
    for (leaf in 0 until 3) for (i in 0..3) {
        val top = (leaf * 3f + stops[i]).dp.toPx()
        drawRect(colours[i], Offset(left, top), Size(wide, (stops[i + 1] - stops[i]).dp.toPx()))
    }
}

/** A soft shadow above an edge that begins at [y]. */
private fun DrawScope.shadeAbove(x: Float, y: Float, wide: Float, high: Float, dark: Float) {
    val shade = Color(20, 8, 2)
    drawRect(Brush.verticalGradient(listOf(shade.copy(alpha = 0f), shade.copy(alpha = dark)), startY = y - high, endY = y), Offset(x, y - high), Size(wide, high))
}

/**
 * While several books are selected one card stands in place of the index, always pulled up: its tab says how many ([count]) and puts an end to it with its
 * cross. On it are the [words] of one line, to take all of them or none say, what else is laid on it for the moment ([more]), and [actions], which are what
 * can be done with them (see [CardAction]). Its [state] knows how high it is (see [covered]).
 */
@Composable
fun SeveralCard(
    count: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    state: CardState = rememberSeveralState(),
    words: (@Composable RowScope.() -> Unit)? = null,
    more: (@Composable ColumnScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    val night = byNight()
    val close = stringResource(R.string.select_end)
    BackHandler(onBack = onClose)
    IndexLayout(
        modifier.onKeyEvent { event -> (event.key == Key.Escape).also { if (it && event.type == KeyEventType.KeyUp) onClose() } },
        state = state,
        opened = { 1f },
        selected = 0,
        strip = null,
        tabs = {
            Box(
                Modifier.paper(Paper.CARD, Corners(9f, 0f), TabColour.CREAM.of(night), Shades.OPEN_TAB, light = false).lit(9f, above = 0.8f),
                contentAlignment = Alignment.Center,
            ) {
                OnLabel {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            count,
                            // Said again with every book that joins them or goes.
                            Modifier.weight(1f, fill = false).semantics { heading(); liveRegion = LiveRegionMode.Polite }.testTag("selectCount"),
                            color = OnOpenTab, style = Cover(15.5f, 16f, spacing = 0.1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Box(
                            Modifier.clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = close }.testTag("selectEnd").size(40.dp, 46.dp),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Close, contentDescription = null, tint = OnOpenTab, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
        },
        beside = null,
        card = {
            PulledPaper(stringResource(R.string.select_books), TabColour.CREAM.of(night), Modifier) {
                if (words != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = words)
                if (more != null) more()
                Row(Modifier.fillMaxWidth().testTag("selectBar"), content = actions)
            }
        },
    )
}

/** The state of a card that is always up. */
@Composable
fun rememberSeveralState(): CardState = remember { CardState(up = true) }

/** How much a card that is up covers of a page, without the bar for gestures, once it is known how high it is. */
@Composable
fun CardState.covered(): Dp = INDEX_HIGH + with(LocalDensity.current) { high.toDp() }

/** One thing to do with several books: its [icon] over its [text], in red where it is done already and would be taken back ([on]). */
@Composable
fun RowScope.CardAction(icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, on: Boolean = false) {
    val inks = inks()
    Column(
        Modifier.weight(1f).clickable(enabled = enabled, role = Role.Button, onClick = onClick).then(modifier).defaultMinSize(minHeight = 60.dp).padding(horizontal = 2.dp, vertical = 6.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = if (on) inks.stampRed else inks.cardHead, modifier = Modifier.size(24.dp))
        OnLabel { Box(Modifier.fitted()) { Text(text, color = inks.ink, style = Print(14.5f, 18f, weight = 600), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    }
}

/**
 * A book that is being timed: a strip of paper with its [title] and the [time] so far, typed. It stands behind the tabs, and on other pages at the lower
 * edge, where it goes on so far [below] it.
 */
@Composable
fun TimerStrip(title: String, time: String, onClick: () -> Unit, modifier: Modifier = Modifier, below: Dp = 0.dp) {
    Box(
        modifier
            .height(STRIP_HIGH.dp + below)
            .clickable(interactionSource = null, indication = null, onClickLabel = stringResource(R.string.timer_title), role = Role.Button, onClick = onClick)
            .testTag("timerStrip")
            .paper(Paper.WHITE, Corners(2f, 0f), shades = Shades.TAB)
            .padding(horizontal = 12.dp),
    ) {
        val ink = inks().ink
        OnLabel {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, Modifier.weight(1f), color = ink, style = Typed(12.5f, 16f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(time, color = ink, style = Typed(12.5f, 16f, bold = true), maxLines = 1)
            }
        }
    }
}

// ---- light ----

/** The light of the room over a scene. It stays where it is while the scene scrolls, and takes no taps. */
@Composable
fun Lamp(modifier: Modifier = Modifier) {
    val night = byNight()
    Spacer(
        modifier.drawWithCache {
            // A pool of light that is wider than it is high: a round one, stretched.
            fun pool(wide: Float, high: Float, x: Float, y: Float, vararg stops: Pair<Float, Color>) = ShaderBrush(
                RadialGradient(0f, 0f, 1000f, IntArray(stops.size) { stops[it].second.toArgb() }, FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(wide * size.width / 1000f, high * size.height / 1000f); postTranslate(x * size.width, y * size.height) })
                },
            )
            val light = if (night) pool(
                1.3f, 0.9f, 0.24f, 0.06f, 0f to Color(255, 196, 120).copy(alpha = 0.10f), 0.38f to Color(20, 10, 4).copy(alpha = 0f), 0.80f to Color(14, 8, 5).copy(alpha = 0.17f), 1f to Color(10, 6, 4).copy(alpha = 0.29f),
            ) else pool(1.4f, 1f, 0.18f, 0f, 0f to Color.White.copy(alpha = 0.16f), 0.40f to Color.White.copy(alpha = 0f), 1f to Color(70, 40, 15).copy(alpha = 0.14f))
            onDrawBehind { drawRect(light) }
        },
    )
}

/** Below the status bar this shade goes on for so long. */
private const val SHADE_GOES_ON = 20f

/** It is there in full once so much of the page has gone below it. */
private const val SHADE_COMES_WITHIN = 24f

/** Once so much of a page is scrolled away, words pass where the tails of the ribbon hang: then it winds itself up. */
private const val RIBBON_WINDS_FROM = 48f

/** Under the status bar lies a shade of the room, dark in a [dark] one, so that the clock can be read when papers pass below it. It comes with them: at rest it is not there. */
@Composable
private fun StatusShade(dark: Boolean, high: Dp, scroll: SceneScroll, modifier: Modifier = Modifier) {
    if (high <= 0.dp) return
    val whole = high + SHADE_GOES_ON.dp
    val density = LocalDensity.current.density
    val strength = remember(scroll, density) { derivedStateOf { (scroll.gone / (SHADE_COMES_WITHIN * density)).coerceIn(0f, 1f) } }
    Spacer(
        modifier.fillMaxWidth().height(whole).graphicsLayer { alpha = strength.value }.drawBehind {
            val colour = if (dark) Color(20, 10, 4) else Color(255, 248, 235)
            drawRect(
                Brush.verticalGradient(
                    0f to colour.copy(alpha = if (dark) 0.72f else 0.55f), high / whole to colour.copy(alpha = if (dark) 0.5f else 0.35f), 1f to colour.copy(alpha = 0f),
                ),
            )
        },
    )
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** The signs of the status bar are light in a [dark] room and dark in a light one, and so is the bar for gestures on the wood below. */
@Composable
internal fun StatusSigns(dark: Boolean, darkWood: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    LaunchedEffect(view, dark, darkWood) {
        val window = context.activity()?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !darkWood
        }
    }
}

/** A wall whose light is below this on average counts as dark: the signs of the status bar are white on it. */
private const val DARK_WALL = 0.4f

/** How light the walls are that were asked so far, by their picture. */
private val wallLights = HashMap<Int, Float>()

@Composable
private fun wallIsDark(wall: WallFace): Boolean {
    val resources = LocalContext.current.resources
    return remember(resources, wall) {
        wallLights.getOrPut(wall.picture) {
            val picture = WallTiles.get(resources, wall.picture)
            val row = IntArray(picture.width)
            var sum = 0f
            var count = 0
            for (y in 0 until picture.height step 32) {
                picture.readPixels(row, startY = y, height = 1)
                for (x in row.indices step 32) {
                    sum += Color(row[x]).luminance()
                    count++
                }
            }
            sum / count
        } < DARK_WALL
    }
}

// ---- pages ----

/** How much the index, or whatever else stands at the lower edge, covers of a page, without the bar for gestures. The frame of the app says so. */
val LocalUnderneath = compositionLocalOf { 0.dp }

/** What looks out behind the tabs of an index (see [TimerStrip]), or null. The frame of the app says so, for its own index and for that of a page that has one. */
val LocalStrip = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** The main button of a page is hung up 4 from the right, and this far above the lower edge: over the index, and without one. */
private const val ACTION_RIGHT = 4f
private const val ACTION_OVER_INDEX = 62f
private const val ACTION_ALONE = 16f

/** What a page leaves free at its lower end, so that the last thing on it can be read above the button. */
private const val ACTION_ROOM = 66f

/** The title of a page that has one of its own, printed in green. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }.wholeWords(), color = inks().green, style = Cover(27f, 34f))
}

/** On a wide screen a column of slips is no wider than this. */
private val COLUMN_WIDEST = 560.dp

/**
 * What a phone on its side has at the sides of its screen: the bar with the three keys, and the camera. The wall and the desk go on behind them, everything
 * there is to read or to press stays clear of them.
 */
internal val AtTheSides: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)

/**
 * The slips of a page, one below the other, that scroll as a whole: for pages that are not lists. [padding] is what the page gave its content. While somebody writes
 * the column ends at the keyboard, so that the line that is written on is always in sight.
 */
@Composable
fun SlipColumn(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    Column(modifier.fillMaxSize().padding(bottom = keyboard).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = COLUMN_WIDEST).fillMaxWidth().padding(top = padding.calculateTopPadding() + 8.dp, bottom = (padding.calculateBottomPadding() - keyboard).coerceAtLeast(0.dp) + 24.dp),
            content = content,
        )
    }
}

/**
 * A page that lies on the desk. It has no bar: its [title] is a heading for screen readers alone, unless the page is [titled] and shows it itself (see [TitleSlip]).
 * [back] hangs the ribbon at its upper left; the first thing on such a page leaves 62 free at the left. On a wide screen, where the papers stand in the middle, it hangs on the [TitleSlip]. [action] is the main button, hung up at the lower
 * right, and [messages] what passes. The [content] fills the screen under the status bar and the bar for gestures and gets how much of it they and the index cover:
 * papers scroll below them, and the desk with the papers.
 */
@Composable
fun DeskPage(
    title: String,
    modifier: Modifier = Modifier,
    back: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    messages: SnackbarHostState? = null,
    titled: Boolean = false,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val night = byNight()
    val scroll = rememberSceneScroll()
    ScenePage(title, modifier, back, action, messages, titled, dark = night, lamp = true, scroll, scene = { Desk(Modifier.matchParentSize()) { scroll.at } }, content)
}

/**
 * A page in front of the wall the reader chose, which moves with the furniture. The parameters are those of [DeskPage]; [wall] is there for a page that hangs it
 * itself, and one with a light of its own has no [lamp].
 */
@Composable
fun WallPage(
    title: String,
    modifier: Modifier = Modifier,
    back: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    messages: SnackbarHostState? = null,
    titled: Boolean = false,
    lamp: Boolean = true,
    wall: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val scroll = rememberSceneScroll()
    ScenePage(
        title, modifier, back, action, messages, titled, dark = wallIsDark(LocalWall.current), lamp, scroll,
        scene = { if (wall != null) wall() else PlainWall(Modifier.matchParentSize()) { scroll.at } }, content,
    )
}

@Composable
private fun ScenePage(
    title: String,
    modifier: Modifier,
    back: (() -> Unit)?,
    action: (@Composable () -> Unit)?,
    messages: SnackbarHostState?,
    titled: Boolean,
    dark: Boolean,
    lamp: Boolean,
    scroll: SceneScroll,
    scene: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val above = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val gestures = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val index = LocalUnderneath.current
    StatusSigns(dark, byNight())
    Box(modifier.fillMaxSize()) {
        scene()
        Box(Modifier.fillMaxSize().windowInsetsPadding(AtTheSides).onPlaced { scroll.page = it }.nestedScroll(scroll.connection)) {
            CompositionLocalProvider(LocalSceneScroll provides scroll) {
                content(PaddingValues(top = above, bottom = maxOf(gestures + index, keyboard) + if (action == null) 0.dp else ACTION_ROOM.dp))
            }
        }
        if (lamp) Lamp(Modifier.matchParentSize())
        StatusShade(dark, above, scroll)
        Box(Modifier.matchParentSize().windowInsetsPadding(AtTheSides)) {
            // First the way back and the name of the page, as they stood in the bar, then the page.
            if (back != null) {
                val under = LocalDensity.current.density * RIBBON_WINDS_FROM
                val wound by remember(scroll, under) { derivedStateOf { scroll.gone >= under } }
                Ribbon(back, Modifier.offset { IntOffset(scroll.titleAt + 4.dp.roundToPx(), above.roundToPx()) }.semantics { traversalIndex = -2f }, wound)
            }
            if (!titled) Spacer(Modifier.offset(y = above).size(1.dp).semantics { heading(); text = AnnotatedString(title); traversalIndex = -1f })
            // Above the keyboard while one is open.
            val foot = when {
                keyboard > gestures + index -> keyboard + 6.dp
                index >= INDEX_HIGH -> gestures + index - INDEX_HIGH + ACTION_OVER_INDEX.dp
                else -> gestures + index + ACTION_ALONE.dp
            }
            // While something is said there, the button makes way for the slip that says it.
            var said by remember { mutableIntStateOf(0) }
            val lift = animateIntAsState(said, if (LocalMotion.current) tween(PULL_MS) else snap(), label = "lift")
            if (action != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = ACTION_RIGHT.dp, bottom = foot).graphicsLayer { translationY = -lift.value.toFloat() }) { action() }
            if (messages != null) PassingSlip(messages, Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(gestures + index, keyboard)).onSizeChanged { said = it.height })
        }
    }
}
