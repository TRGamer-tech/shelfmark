package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Matrix
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.ui.theme.WallFace
import ch.schmidtbit.shelfmark.util.FestivePhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The library is a bookcase standing in front of a wall. The wall is one picture behind the spine
// view and the covers view (see "The wall" in supabase/README.md). The bookcase has an open back: through each compartment the wall
// shows, darker inside. How it is seen from where the reader stands is in Case.kt, what gives
// light in it and what that lights in Light.kt and LightWork.kt. Words on the wall get a small
// label of paper under them. The list keeps its plain page. The website draws the same wall and
// bookcase with the same numbers.

// ---- what a spine is made of ----

/** What a spine is made of. It follows from the title, as the colour does, so it never changes. */
enum class SpineStyle { CLOTH, LEATHER, PAPERBACK, JACKET }

/**
 * The material of a spine. Twenty buckets from the title: eight cloth, four leather, five
 * paperback and three jacket. The website counts the same, see supabase/samples/spine-styles.json.
 */
fun spineStyleOf(title: String): SpineStyle = when (materialBucket(title)) {
    in 0..7 -> SpineStyle.CLOTH
    in 8..11 -> SpineStyle.LEATHER
    in 12..16 -> SpineStyle.PAPERBACK
    else -> SpineStyle.JACKET
}

/**
 * The bucket of a title, 0 to 19. The colour is the hash of the title modulo 12; taken
 * straight, the hash modulo 20 would share a factor of 4 with it, and some colours would never
 * come in some materials. So the hash is mixed first, its high bits into its low ones, in Int
 * arithmetic that wraps around as it does on the website.
 */
internal fun materialBucket(title: String): Int {
    val h = title.hashCode()
    var x = h xor (h ushr 16)
    x *= 0x45d9f3b
    x = x xor (x ushr 16)
    return Math.floorMod(x, 20)
}

/** The gold of a title on leather and cloth: the foil on average, which decides where it can be read. */
internal val LeatherGold = Color(0xFFD9B26A)

/**
 * Leather is a deeper finish than cloth: the colour of the book, this much darker. Without it
 * a gold title would be harder to read than the light one it replaces on nearly every colour.
 */
internal const val LEATHER_DEPTH = 0.25f

/** The contrast a gold title must reach, the usual rule for small text. Short of it the title keeps its light ink. */
internal const val GOLD_CONTRAST = 4.5f

/** The printed bands of a jacket: this much black over its colour. */
internal const val JACKET_BAND_DEPTH = 0.26f

/**
 * How a spine is coloured: [colour] for the spine and [ink] for its title, which stands right on
 * the spine, never on a box of its own. A jacket has printed [band]s at its head and its foot.
 */
internal data class SpineLook(val colour: Color, val ink: Color, val band: Color? = null)

internal fun spineLook(base: Color, style: SpineStyle): SpineLook = when (style) {
    SpineStyle.LEATHER -> lerpDark(base, LEATHER_DEPTH).let { SpineLook(it, goldOrInk(it)) }
    SpineStyle.CLOTH -> SpineLook(base, goldOrInk(base))
    SpineStyle.JACKET -> SpineLook(base, contentColorOn(base), lerpDark(base, JACKET_BAND_DEPTH))
    SpineStyle.PAPERBACK -> SpineLook(base, contentColorOn(base))
}

/** Gold where it can be read on [colour], else the ink any spine of that colour has. */
private fun goldOrInk(colour: Color): Color = if (contrast(LeatherGold, spineMiddle(colour)) >= GOLD_CONTRAST) LeatherGold else contentColorOn(colour)

/**
 * The lightest part of a spine under its title. The title runs down the middle, past the
 * narrow highlight at 30 % of the width: there the spine is at most this much lighter than its
 * colour, as it always was, and so a title has the ink it always had.
 */
internal fun spineMiddle(colour: Color): Color = lerpLight(colour, 0.10f)

/** The contrast of two colours, from 1 to 21, counted as the accessibility guidelines do. */
internal fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** The surname at the foot of a spine: the last word of the first author, or null when there is none. */
internal fun surnameOf(authors: String): String? =
    authors.substringBefore(',').trim().substringAfterLast(' ').takeIf { it.isNotEmpty() }

// ---- the wall ----

/**
 * The pictures of the walls, decoded when they are hung: never per book, never per frame. A wall is
 * 1024 by 1024, four megabytes, so only the one that hangs is kept, and the one before it, which is
 * seen until the new one has faded in and is there again when a reader goes back and forth.
 */
internal object WallTiles {
    private const val KEEP = 2
    private val decoded = LinkedHashMap<Int, ImageBitmap>()

    /** What is kept, for the tests. */
    val kept: Set<Int> get() = synchronized(decoded) { decoded.keys.toSet() }

    /** The wall whose picture is [picture]. */
    fun get(resources: Resources, @DrawableRes picture: Int): ImageBitmap = synchronized(decoded) {
        val tile = decoded.remove(picture) ?: ImageBitmap.imageResource(resources, picture)
        decoded[picture] = tile
        while (decoded.size > KEEP) decoded.remove(decoded.keys.first())
        tile
    }
}

/**
 * The wall behind the bookcase of the library: one picture behind all of it, seen as deep behind
 * the bookcase as it is. It hangs from the lower edge of the crown and goes on in every direction,
 * so it moves with the shelves as they scroll, a touch slower, and always shows the same piece of
 * itself in each compartment. While there are fireworks the lights are off and it is dimmer.
 */
@Composable
internal fun ShelfWall(modifier: Modifier = Modifier) {
    val wall = LocalWall.current
    val density = LocalDensity.current.density
    val moving = LocalMotion.current
    val perspective = LocalWallScroll.current?.perspective
    val night = isNight()
    val hung = rememberHungWalls(wall, density)
    val at = remember { Corner() }
    Spacer(
        modifier
            .testTag("wall")
            .onGloballyPositioned { at.top = it.positionInRoot().y }
            .drawBehind {
                val away = scaleAt(-CASE_DEPTH)
                // Where the picture begins: at the crown, seen from the eye. Standing still it is just as far down as the crown.
                val crown = perspective?.crown?.takeIf { !it.isNaN() } ?: at.top
                val eye = perspective?.eye?.takeIf { moving && !it.isNaN() } ?: crown
                val begins = eye + (crown - eye) * away - at.top
                val left = size.width / 2f * (1f - away)
                fun hang(paper: Hung, alpha: Float) {
                    val tile = paper.tile
                    withTransform({
                        translate(left, wrap(begins, tile * away) - tile * away)
                        scale(away, away, Offset.Zero)
                    }) {
                        // From a tile above to below the screen, and as far out on both sides.
                        drawRect(paper.brush, Offset(-left / away, 0f), Size(size.width / away, size.height / away + 2 * tile), alpha = alpha)
                    }
                    if (night && !paper.wall.open) drawRect(Night.copy(alpha = nightOnWall(paper.wall.dark)), alpha = alpha)
                }
                hung.before?.let { hang(it, 1f) }
                hang(hung.now, if (hung.before == null) 1f else hung.fade.value)
            },
    )
}

/** A [wall] as it is drawn: its picture as a brush, a [tile] of it so many pixels wide. */
private class Hung(val wall: WallFace, val brush: ShaderBrush, val tile: Float)

/** A new wall takes this long to come up over the one before it. */
private const val WALL_FADE_MS = 200

/** The wall that hangs, and until it has come up the one [before] it. */
@Stable
private class HungWalls(first: Hung) {
    var now by mutableStateOf(first)
    var before by mutableStateOf<Hung?>(null)
    val fade = Animatable(1f)
}

/** The first wall is there with the screen; the picture of a new one is decoded away from the main thread, and then it fades in. */
@Composable
private fun rememberHungWalls(wall: WallFace, density: Float): HungWalls {
    val resources = LocalContext.current.resources
    fun hung(): Hung {
        val picture = WallTiles.get(resources, wall.picture)
        val tile = wall.tile * density
        return Hung(wall, ShaderBrush(ImageShader(picture, TileMode.Repeated, TileMode.Repeated).apply { setLocalMatrix(Matrix().apply { setScale(tile / picture.width, tile / picture.width) }) }), tile)
    }
    val walls = remember(resources, density) { HungWalls(hung()) }
    LaunchedEffect(walls, wall) {
        if (walls.now.wall == wall && walls.before == null) return@LaunchedEffect
        ShelfStats.working.incrementAndGet()
        val next = try {
            withContext(Dispatchers.Default) { hung() }
        } finally {
            ShelfStats.working.decrementAndGet()
        }
        walls.before = walls.now
        walls.fade.snapTo(0f)
        walls.now = next
        walls.fade.animateTo(1f, tween(WALL_FADE_MS))
        walls.before = null
    }
    return walls
}

private class Corner {
    var top = 0f
}

// ---- the measures of the bookcase ----

/** The wall between the edge of the screen and the bookcase, on either side. */
internal const val CASE_MARGIN_DP = 6f

/** The front of a side panel, its grain running upright. */
internal const val PANEL_DP = 14f

/** From the edge of the screen to where the opening of a compartment begins, and its boards: between the fronts of the two sides. */
internal const val BOARD_INSET_DP = CASE_MARGIN_DP + PANEL_DP

/** The front edge of a shelf board. */
internal const val BOARD_FRONT_DP = 16f

/** The crown on top of the bookcase, reaching a little beyond its sides. */
internal const val CROWN_DP = 12f
internal const val CROWN_OVERHANG_DP = 4f

/** The plinth at its foot, set back between the sides and darker, and its soft shadow on the wall below. */
internal const val PLINTH_DP = 22f
internal const val PLINTH_SET_BACK_DP = 4f
internal const val PLINTH_DARK = 0.25f
internal const val FLOOR_SHADOW_DP = 10f

/** Room above the tallest book of a row, and more where the row is the first under its board. */
internal const val HEADROOM_DP = 14f
internal const val UNDER_BOARD_DP = 6f

/** From the edge of the screen to the first book of a row, and the room a row has on a screen [widthDp] wide. */
internal const val ROW_INSET_DP = 32f
internal fun rowRoom(widthDp: Float): Float = widthDp - 2 * ROW_INSET_DP

/** How far up from its bottom edge a row's books stand: on the top line of their board's front. */
internal const val STAND_DP = BOARD_FRONT_DP

/** Whether what is drawn stands in front of the painted wall, where words need a label of paper under them. */
val LocalOnWall = staticCompositionLocalOf { false }

// ---- the pieces of the bookcase ----

/**
 * A compartment among the others: the [row] that stands in it, its [number] in the bookcase, counted
 * from the crown, how the bookcase is stacked and where the compartment is on the screen. [pulled]
 * says how far the things of the row are pulled out, where books can be chosen.
 */
@Immutable
internal data class Place(val row: LitRow?, val number: Int, val stack: Stack?, val sight: Sight, val pulled: Pulled? = null) {
    /** How far below the crown it begins, in dp. */
    fun below(density: Float): Float = (stack?.below(number) ?: 0) / density

    /** Its floor, in dp from its ceiling. */
    fun floor(density: Float): Float = sight.height / density - BOARD_FRONT_DP

    /** How much higher than the edge of the board things stand, which is a little back on it. */
    fun lift(density: Float): Float = floor(density).let { floor -> floor - project(sight.eye(floor, density), 0f, floor, -STAND_BACK).y }
}

/** The place in the bookcase of what is drawn, or null away from it. */
internal val LocalPlace = staticCompositionLocalOf<Place?> { null }

/** The top of the bookcase: its crown, a little wider than the bookcase and lit along its top edge. */
@Composable
internal fun BookcaseCrown(modifier: Modifier = Modifier) {
    val look = rememberCaseLook()
    Spacer(
        modifier.fillMaxWidth().height(CROWN_DP.dp).testTag("bookcaseCrown").drawWithCache {
            val crown = CrownDrawing(look)
            onDrawBehind { inDp { crown.draw(it, size.width / density) } }
        },
    )
}

/** The foot of the bookcase, below its last compartment: [number] says how many there are above it. */
@Composable
internal fun BookcasePlinth(stack: Stack?, number: Int, modifier: Modifier = Modifier) {
    val look = rememberCaseLook()
    Spacer(
        modifier.fillMaxWidth().height((PLINTH_DP + FLOOR_SHADOW_DP).dp).testTag("bookcasePlinth").drawWithCache {
            val plinth = PlinthDrawing(look, number, (stack?.below(number) ?: 0) / density)
            onDrawBehind { inDp { plinth.draw(it, size.width / density) } }
        },
    )
}

/**
 * A compartment of the bookcase, as wide as the screen, with the board that closes it: an open box
 * in front of the wall. [content] stands on its board, [row] says what that is as light sees it,
 * and [heading] hangs at its top. It is the one with this [number] in the bookcase of [stack].
 * [boardAbove]: another board is over it, whose fairy lights shine in from the top. [pulled] is how
 * far the things of the row are pulled out.
 *
 * From the back to the front it is the wall, which is drawn behind everything (see [ShelfWall]), the
 * wood, what stands on the board, the front edge of the board, the light on all of that, and the
 * words on their labels and the marks of chosen books, which no light falls on.
 */
@Composable
internal fun Compartment(
    number: Int,
    modifier: Modifier = Modifier,
    stack: Stack? = null,
    row: LitRow? = null,
    boardAbove: Boolean = false,
    pulled: Pulled? = null,
    heading: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    SideEffect { ShelfStats.composed++ }
    val look = rememberCaseLook()
    val phase = festivePhase()
    val sight = rememberSight()
    val density = LocalDensity.current.density
    val open = LocalWall.current.open
    val place = remember(row, number, stack, sight, pulled) { Place(row, number, stack, sight, pulled) }
    CompositionLocalProvider(LocalPlace provides place) {
        Layout(
            contents = listOf(
                {
                    Spacer(
                        Modifier.drawWithCache {
                            val case = CaseDrawing(look, row, number, place.below(density), size.width / density, size.height / density, open)
                            onDrawBehind { inDp { case.back(it, sight.eye(size.height / density - BOARD_FRONT_DP, density)) } }
                        },
                    )
                    // Confetti lies on the board, below the books.
                    if (phase == FestivePhase.NEW_YEAR) Confetti(place)
                },
                {
                    // What stands on the board stands a little back on it: below the eye that is higher
                    // up, above the eye the board hides its feet. It is cut where the compartment ends.
                    Box(
                        Modifier
                            .drawWithContent { clipRect(0f, size.height - sight.height, size.width, size.height) { this@drawWithContent.drawContent() } }
                            .graphicsLayer { translationY = -place.lift(density) * density },
                    ) { content() }
                },
                {
                    Spacer(
                        Modifier.drawWithCache {
                            val board = BoardPaint(look, boardCut(number), BOARD_FRONT_DP)
                            onDrawBehind { inDp { board.draw(it, BOARD_INSET_DP, size.height / density - BOARD_FRONT_DP, size.width / density - 2 * BOARD_INSET_DP) } }
                        },
                    )
                    Lights(place, boardAbove)
                },
                {
                    Box {
                        Flames(place)
                        if (phase == FestivePhase.CHRISTMAS) FairyLights(top = 0.dp, number = number, modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(BOARD_FRONT_DP.dp))
                    }
                },
                { heading?.invoke() },
                { Marks(place) },
            ),
            modifier = modifier.fillMaxWidth().testTag("wallShelf").watchedBy(sight, stack, number),
        ) { groups, constraints ->
            val (back, standing, front, shining, words) = groups
            val marks = groups[5]
            val loose = constraints.copy(minHeight = 0)
            val above = words.map { it.measure(loose) }
            val below = standing.map { it.measure(loose) }
            val top = above.maxOfOrNull { it.height } ?: 0
            val height = top + (below.maxOfOrNull { it.height } ?: 0)
            val all = Constraints.fixed(constraints.maxWidth, height)
            val behind = back.map { it.measure(all) }
            val before = (front + shining).map { it.measure(all) }
            val last = marks.map { it.measure(all) }
            layout(constraints.maxWidth, height) {
                behind.forEach { it.place(0, 0) }
                below.forEach { it.place(0, top) }
                before.forEach { it.place(0, 0) }
                above.forEach { it.place(0, 0) }
                last.forEach { it.place(0, 0) }
            }
        }
    }
}

// ---- words on the wall ----

/** How solid the paper of a label is at the least: the page's colour, nearly all of it. */
internal const val PLATE_ALPHA = 0.88f

/** How far a label reaches beyond its words, across and up and down, and how round its corners are. */
internal const val PLATE_ACROSS_DP = 10f
internal const val PLATE_UPDOWN_DP = 4f
private const val PLATE_CORNER_DP = 10f

/**
 * Words that stand on the wall get a small label of paper under them, so that the picture never
 * gets in the way of reading them. The label reaches a little beyond the words instead of
 * pushing them aside, so that everything stays where it was. Away from the wall it is not there.
 */
@Composable
fun Modifier.paperLabel(): Modifier {
    if (!LocalOnWall.current) return this
    val scheme = MaterialTheme.colorScheme
    val alpha = remember(scheme.background, scheme.onBackground) { plateAlpha(scheme.background, scheme.onBackground) }
    val paper = scheme.background.copy(alpha = alpha)
    return drawBehind {
        val across = PLATE_ACROSS_DP.dp.toPx()
        val updown = PLATE_UPDOWN_DP.dp.toPx()
        drawRoundRect(
            paper,
            topLeft = Offset(-across, -updown),
            size = Size(size.width + 2 * across, size.height + 2 * updown),
            cornerRadius = CornerRadius(PLATE_CORNER_DP.dp.toPx()),
        )
    }
}

/**
 * What lies under something at its worst, with [overlay] of [page] on top of it (a label, or the
 * strip under the dashes of a book that is away). Behind it can be any wall, in the deepest shade of
 * a compartment at midnight or right beside a flame: from black to white.
 */
internal fun groundsOnWall(page: Color, overlay: Float): List<Color> = listOf(Color.Black, Color.White).map { mix(it, page, overlay) }

/** [under] with [over] laid on it, [amount] of it, as the screen mixes them. */
internal fun mix(under: Color, over: Color, amount: Float): Color = Color(
    red = under.red + (over.red - under.red) * amount,
    green = under.green + (over.green - under.green) * amount,
    blue = under.blue + (over.blue - under.blue) * amount,
)

/** What the rules ask, with a little room for rounding. */
private const val MARGIN = 0.05f

/** The least of [overlay] from [from] up, in steps of a hundredth, on which [ink] reaches [ratio] whatever is behind it. */
private fun solidEnough(ink: Color, page: Color, ratio: Float, from: Float): Float {
    var overlay = from
    while (overlay < 1f && groundsOnWall(page, overlay).minOf { contrast(ink, it) } < ratio + MARGIN) {
        overlay = (overlay + 0.01f).coerceAtMost(1f)
    }
    return overlay
}

/** How solid a label is: [PLATE_ALPHA], or more where the text of the theme would not reach 4.5 to 1 on it everywhere. */
internal fun plateAlpha(page: Color, text: Color): Float = solidEnough(text, page, 4.5f, PLATE_ALPHA)

/**
 * [ink] made readable on a label in front of a wall: moved towards [text] until it reaches
 * [ratio] on the label whatever is behind it. Quiet words stay as quiet as they can.
 */
internal fun plateInk(ink: Color, text: Color, page: Color, ratio: Float = 4.5f): Color {
    val grounds = groundsOnWall(page, plateAlpha(page, text))
    var amount = 0f
    var colour = ink
    while (amount < 1f && grounds.minOf { contrast(colour, it) } < ratio + MARGIN) {
        amount = (amount + 0.05f).coerceAtMost(1f)
        colour = lerp(ink, text, amount)
    }
    return colour
}

/** How much of the page's colour lies under the dashes of a book that is away, at the least. */
internal const val AWAY_BACKING = 0.80f

/** How much of [page] lies under the dashes of a book that is away: [AWAY_BACKING], or more where the dashes in [line] would not reach 3 to 1 on it everywhere. */
internal fun awayBacking(page: Color, line: Color): Float = solidEnough(line, page, 3f, AWAY_BACKING)

/** The colour of quiet words: on a label in front of the wall as readable as they have to be. */
@Composable
internal fun quietInk(): Color = inkOnWall(MaterialTheme.colorScheme.onSurfaceVariant)

/** The colour of a number on its own small ground on a label, readable there. */
@Composable
internal fun countInk(): Color {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) { countInk(scheme) }
}

/** As quiet as the other quiet words of the label, and only where that is not enough a little stronger. */
internal fun countInk(scheme: ColorScheme): Color {
    val quiet = plateInk(scheme.onSurfaceVariant, scheme.onBackground, scheme.background)
    var amount = 0f
    var colour = quiet
    while (amount < 1f && contrast(colour, scheme.surfaceContainerHighest) < 4.5f + MARGIN) {
        amount += 0.05f
        colour = lerp(quiet, scheme.onBackground, amount)
    }
    return colour
}

/** The accent colour of words such as a button's, the same way. */
@Composable
internal fun accentInk(): Color = inkOnWall(MaterialTheme.colorScheme.primary)

@Composable
private fun inkOnWall(ink: Color): Color {
    val scheme = MaterialTheme.colorScheme
    if (!LocalOnWall.current) return ink
    return remember(scheme, ink) { plateInk(ink, scheme.onBackground, scheme.background) }
}
