package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Matrix
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.util.FestivePhase
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

// The library is a bookcase standing in front of a painted wall (tools/wallpaper/make_wall.py
// paints it in ten colourways, see "The wall" in supabase/README.md). The wall is one picture
// behind the spine view and the covers view, which stays put while the bookcase scrolls. The
// bookcase has an open back: through each compartment the wall shows, darker inside. Its wood
// is one grey grain map (tools/wallpaper/make_wood.py) multiplied with the wood of the theme.
// The light comes from the upper left, so every book and ornament throws a soft shadow onto the
// wall to its right and a dark line where it stands, and words on the wall get a small label of
// paper under them. Nothing of it moves. The list keeps its plain page. The website draws the
// same wall and bookcase with the same numbers.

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

/** The gold of a title on leather. */
internal val LeatherGold = Color(0xFFD9B26A)

/**
 * Leather is a deeper finish than cloth: the colour of the book, this much darker. Without it
 * a gold title would be harder to read than the light one it replaces on nearly every colour.
 */
internal const val LEATHER_DEPTH = 0.25f

/** The contrast a gold title must reach, the usual rule for small text. Short of it the title keeps its light ink. */
internal const val GOLD_CONTRAST = 4.5f

/** How much deeper or lighter than the spine the printed bands of a jacket are. */
internal const val JACKET_BAND_DEPTH = 0.30f

/**
 * How a spine is coloured: [colour] for the spine and [ink] for its title, which stands right on
 * the spine, never on a box of its own. A jacket has printed [band]s at its head and its foot.
 */
internal data class SpineLook(val colour: Color, val ink: Color, val band: Color? = null)

internal fun spineLook(base: Color, style: SpineStyle): SpineLook = when (style) {
    SpineStyle.LEATHER -> {
        val hide = lerpDark(base, LEATHER_DEPTH)
        SpineLook(hide, if (contrast(LeatherGold, spineMiddle(hide)) >= GOLD_CONTRAST) LeatherGold else contentColorOn(hide))
    }
    SpineStyle.JACKET -> contentColorOn(base).let { ink -> SpineLook(base, ink, jacketBand(base, ink)) }
    else -> SpineLook(base, contentColorOn(base))
}

/** The bands of a jacket: a deeper or a lighter shade of its colour, whichever reads better with the title's ink. */
internal fun jacketBand(colour: Color, ink: Color): Color =
    listOf(lerpDark(colour, JACKET_BAND_DEPTH), lerpLight(colour, JACKET_BAND_DEPTH)).maxBy { contrast(ink, it) }

/** The highlight along a round spine, at 30 % of its width: white at this strength. */
internal const val SPINE_HIGHLIGHT = 0.12f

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

/** One tile of the wall is shown this wide, on the website in CSS pixels. */
internal const val WALL_TILE_DP = 320f

/**
 * How much of the page's colour lies over the wall as a veil, so that its pattern stays quiet.
 * A light page over a dark wall (or a dark page over a light one) only lies thinly on it: the
 * reader chose that wall to see it, not to see it washed out.
 */
internal fun wallVeil(pageDark: Boolean, wallDark: Boolean): Float = when {
    pageDark != wallDark -> 0.15f
    wallDark -> 0.35f
    else -> 0.45f
}

/** The colour of the lamp above the middle of the wall. */
internal val LampColour = Color(0xFFFFD9A0)

/** How strongly the lamp shines where it is brightest, a little less on a dark wall. */
internal fun lampStrength(wallDark: Boolean): Float = if (wallDark) 0.08f else 0.10f

/** How far the light of the lamp reaches, in widths of the wall. */
private const val LAMP_REACH = 0.9f

/**
 * The painted walls, decoded when they are hung: never per book, never per frame. A wall is
 * 1024 by 1024, four megabytes, so only the one that hangs is kept, and the one before it, so
 * that going back and forth between a light and a dark theme decodes nothing.
 */
internal object WallTiles {
    private const val KEEP = 2
    private val decoded = LinkedHashMap<Wall, ImageBitmap>()

    fun get(resources: Resources, wall: Wall): ImageBitmap = synchronized(decoded) {
        val tile = decoded.remove(wall) ?: ImageBitmap.imageResource(resources, wall.picture)
        decoded[wall] = tile
        while (decoded.size > KEEP) decoded.remove(decoded.keys.first())
        tile
    }
}

/**
 * The darkest and the lightest point of each wall picture. What is written on the wall is made
 * readable against both (see [plateInk]); a test checks every other point of the pictures.
 */
internal fun wallExtremes(wall: Wall): List<Color> = when (wall) {
    Wall.SAGE -> listOf(Color(108, 96, 70), Color(255, 255, 230))
    Wall.ROSE -> listOf(Color(106, 76, 75), Color(255, 255, 250))
    Wall.SKY -> listOf(Color(75, 87, 99), Color(255, 255, 255))
    Wall.SAND -> listOf(Color(100, 81, 46), Color(255, 255, 241))
    Wall.LAVENDER -> listOf(Color(86, 77, 94), Color(255, 255, 255))
    Wall.FOREST -> listOf(Color(1, 5, 0), Color(245, 230, 165))
    Wall.MIDNIGHT -> listOf(Color(0, 0, 13), Color(237, 227, 178))
    Wall.PLUM -> listOf(Color(1, 0, 7), Color(252, 227, 174))
    Wall.COCOA -> listOf(Color(8, 0, 0), Color(246, 231, 168))
    Wall.CHARCOAL -> listOf(Color(0, 0, 0), Color(238, 227, 169))
}

// ---- the wood ----

/** The grain map (1024 by 512) is shown this wide, in dp, on the website in CSS pixels. */
internal const val WOOD_TILE_DP = 512f

/**
 * How light the grain map is on average. The wood colour of the theme is lifted by its inverse,
 * so that the wood keeps the brightness it had before it had a grain.
 */
internal const val GRAIN_MEAN = 0.85f

/** The colour the grain map is multiplied with for wood of [colour]: [colour] lifted by 1 / [GRAIN_MEAN]. */
internal fun woodTone(colour: Color): Color = Color(
    red = (colour.red / GRAIN_MEAN).coerceAtMost(1f),
    green = (colour.green / GRAIN_MEAN).coerceAtMost(1f),
    blue = (colour.blue / GRAIN_MEAN).coerceAtMost(1f),
)

/**
 * The grain of the wood, decoded once for the whole app and kept (two megabytes): the map with
 * its grain from left to right, for boards, the crown and the plinth, and one line across it,
 * turned upright, for the sides of the bookcase. That line is the same all the way up, so the
 * sides run on from one piece of the bookcase to the next without a seam.
 */
internal object WoodGrain {
    private var map: ImageBitmap? = null
    private var line: ImageBitmap? = null

    /** The column of the map the upright grain is taken from. */
    private const val COLUMN = 517

    fun along(resources: Resources): ImageBitmap = synchronized(this) {
        map ?: ImageBitmap.imageResource(resources, R.drawable.shelf_wood_grain).also { map = it }
    }

    fun upright(resources: Resources): ImageBitmap = synchronized(this) {
        line ?: run {
            val tile = along(resources)
            val column = IntArray(tile.height)
            tile.readPixels(column, startX = COLUMN.coerceAtMost(tile.width - 1), startY = 0, width = 1, height = tile.height)
            android.graphics.Bitmap.createBitmap(column, tile.height, 1, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
        }.also { line = it }
    }
}

/** What the bookcase of a screen shares, made once: the wall, the weave of cloth spines, the grain and the colour of its wood. */
@Stable
internal class BookcaseLook(
    val wall: Brush,
    val weave: Brush,
    val hanging: Wall,
    /** The grain from left to right, and straight up. */
    val grain: Brush,
    val upright: Brush,
    /** One tile of the grain, in pixels: how far a piece of wood can be shifted along it. */
    val tile: Size,
    /** The wood of fronts and sides, and the lighter wood of the top faces the books stand on. */
    val face: ColorFilter,
    val top: ColorFilter,
)

@Composable
internal fun rememberBookcase(): BookcaseLook {
    val wall = LocalWall.current
    val wood = LocalShelfColors.current
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    return remember(wall, wood, density, resources) {
        val tile = WallTiles.get(resources, wall)
        // From the top left corner of the area it covers.
        val paper = ImageShader(tile, TileMode.Repeated, TileMode.Repeated).apply {
            val scale = with(density) { WALL_TILE_DP.dp.toPx() } / tile.width
            setLocalMatrix(Matrix().apply { setScale(scale, scale) })
        }
        val map = WoodGrain.along(resources)
        val woodScale = with(density) { WOOD_TILE_DP.dp.toPx() } / map.width
        val grain = ImageShader(map, TileMode.Repeated, TileMode.Repeated).apply { setLocalMatrix(Matrix().apply { setScale(woodScale, woodScale) }) }
        val upright = ImageShader(WoodGrain.upright(resources), TileMode.Repeated, TileMode.Repeated).apply { setLocalMatrix(Matrix().apply { setScale(woodScale, woodScale) }) }
        BookcaseLook(
            wall = ShaderBrush(paper),
            weave = ShaderBrush(weave(density)),
            hanging = wall,
            grain = ShaderBrush(grain),
            upright = ShaderBrush(upright),
            tile = Size(map.width * woodScale, map.height * woodScale),
            face = ColorFilter.tint(woodTone(wood.wood), BlendMode.Multiply),
            top = ColorFilter.tint(woodTone(wood.woodLight), BlendMode.Multiply),
        )
    }
}

/**
 * The threads of book cloth: a fine pattern of crossing lines, so faint it is felt more than
 * seen. Every [WEAVE_DP] a light thread across and a dark one along, each a dp thick, made in
 * the phone's own pixels so that no thread is blurred by scaling.
 */
private fun weave(density: Density): Shader {
    val period = (WEAVE_DP * density.density).roundToInt().coerceAtLeast(2)
    val thread = density.density.roundToInt().coerceIn(1, period - 1)
    val across = Color.White.copy(alpha = WEAVE_LIGHT)
    val along = Color.Black.copy(alpha = WEAVE_DARK)
    // Where they cross, the light thread lies over the dark one.
    val crossing = across.compositeOver(along)
    val pixels = IntArray(period * period) { i ->
        val x = i % period
        val y = i / period
        when {
            y < thread && x < thread -> crossing.toArgb()
            y < thread -> across.toArgb()
            x < thread -> along.toArgb()
            else -> 0
        }
    }
    val tile = android.graphics.Bitmap.createBitmap(pixels, period, period, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    return ImageShader(tile, TileMode.Repeated, TileMode.Repeated)
}

/** How far apart the threads of the weave are, and how light and dark they are. */
private const val WEAVE_DP = 2f
internal const val WEAVE_LIGHT = 0.035f
internal const val WEAVE_DARK = 0.045f

/**
 * The painted wall behind the bookcase of the library: one picture behind all of it. It moves
 * with the shelves as they scroll, a touch slower, as it hangs behind the open back of the
 * bookcase (see [wallFollow]); only the picture moves, not this layer, and only its drawing is
 * done again. A veil of the page's colour keeps its pattern quiet, and one lamp above the
 * middle of the screen lights it warmly.
 */
@Composable
internal fun ShelfWall(modifier: Modifier = Modifier) {
    val look = rememberBookcase()
    val page = MaterialTheme.colorScheme.background
    val pageDark = LocalShelfColors.current.dark
    val shift = rememberWallShift()
    Spacer(
        modifier
            .testTag("wall")
            .drawWithCache {
                val veil = page.copy(alpha = wallVeil(pageDark, look.hanging.dark))
                val lamp = Brush.radialGradient(
                    listOf(LampColour.copy(alpha = lampStrength(look.hanging.dark)), LampColour.copy(alpha = 0f)),
                    center = Offset(size.width / 2f, 0f),
                    radius = (LAMP_REACH * size.width).coerceAtLeast(1f),
                )
                val tile = WALL_TILE_DP.dp.toPx()
                onDrawBehind {
                    // The picture repeats every tile, so moving it by the rest of a tile is moving it all the way.
                    val moved = wrap(shift(), tile)
                    translate(0f, moved) { drawRect(look.wall, Offset(0f, -moved), size) }
                    drawRect(veil)
                    drawRect(lamp)
                }
            },
    )
}

// ---- the bookcase ----

/** The wall between the edge of the screen and the bookcase, on either side. */
internal const val CASE_MARGIN_DP = 6f

/** The front of a side panel, its grain running upright. */
internal const val PANEL_DP = 14f

/**
 * The inner side of a panel, seen inside each compartment: lit on the left, in shade on the
 * right. It runs back into the bookcase: 6 wide at the front, and at its ends, where the board
 * faces meet it, it narrows to 4 at the back.
 */
internal const val INNER_SIDE_DP = 6f
internal const val INNER_SIDE_BACK_DP = 4f
internal const val INNER_LIT = 0.10f
internal const val INNER_SHADE = 0.28f

/** From the edge of the screen to the wall inside a compartment. */
internal const val CASE_INSIDE_DP = CASE_MARGIN_DP + PANEL_DP + INNER_SIDE_DP

/** A board runs between the fronts of the two panels, this far from the edge of the screen. */
internal const val BOARD_INSET_DP = CASE_MARGIN_DP + PANEL_DP

/**
 * The front of a shelf board: all of a board that takes room in the bookcase. Its top face, or
 * its underside, is seen as well, as deep as the eye sees it (see [tiltOf]), and takes its room
 * from the compartment above or below it.
 */
internal const val BOARD_FRONT_DP = 16f
internal const val BOARD_DP = BOARD_FRONT_DP

/** How deep the top face of a board is in the drawing of its confetti, which follows it as it is seen. */
internal const val BOARD_TOP_DP = 6f

/** Room at the top of a compartment, below the board above it, for its underside to show in. */
internal const val UNDERSIDE_DP = 6f

/** The crown on top of the bookcase, reaching a little beyond its sides. */
internal const val CROWN_DP = 12f
internal const val CROWN_OVERHANG_DP = 4f

/** The plinth at its foot, set back between the sides and darker, and its soft shadow on the wall below. */
internal const val PLINTH_DP = 22f
internal const val PLINTH_SET_BACK_DP = 4f
internal const val PLINTH_DARK = 0.25f
internal const val FLOOR_SHADOW_DP = 10f

/** Inside a compartment, over the wall: all of it a little dimmer, and darker towards its edges. */
internal const val COMPARTMENT_DIM = 0.12f
internal const val SHADE_DP = 24f
internal const val SHADE_TOP = 0.38f
internal const val SHADE_SIDE = 0.30f
internal const val SHADE_BOTTOM = 0.20f

/** The darkest the wall gets inside a compartment: in a top corner, under the dim and two shadings. */
internal const val COMPARTMENT_DARKEST = 1f - (1f - COMPARTMENT_DIM) * (1f - SHADE_TOP) * (1f - SHADE_SIDE)

/** Room above the tallest book of a row, and from the inside of a panel to the first and the last book. */
internal const val HEADROOM_DP = 14f
internal const val ROW_GAP_DP = 6f

/** From the edge of the screen to the first book of a row, and the room a row has on a screen [widthDp] wide. */
internal const val ROW_INSET_DP = CASE_INSIDE_DP + ROW_GAP_DP
internal fun rowRoom(widthDp: Float): Float = widthDp - 2 * ROW_INSET_DP

/** How far up from its bottom edge a row's books stand: on the top line of their board's front. */
internal const val STAND_DP = BOARD_FRONT_DP

/** Whether what is drawn stands in front of the painted wall, where words need a label of paper under them. */
val LocalOnWall = staticCompositionLocalOf { false }

// ---- the eye ----

// You stand in front of a tall bookcase and walk along it as you scroll. The eye is at the
// middle of the part of the bookcase that is seen. A board above it shows its underside, a
// board below it its top, and the books below it their tops. Where nothing is to move, every
// board is seen as from a little above, as always.

/** How a board is seen without movement: from a little above. */
internal const val STILL_TILT = 0.5f

/**
 * How a board is seen, from -1 (far above the eye) to 1 (far below it): how far the middle of
 * its front, at [frontMiddle], is from the [eye], in halves of the visible height, [half].
 */
internal fun tiltOf(frontMiddle: Float, eye: Float, half: Float): Float =
    if (half <= 0f) STILL_TILT else ((frontMiddle - eye) / half).coerceIn(-1f, 1f)

/** How deep the top face of a board seen at [tilt] is, in dp: 2 and up to 12 below the eye, none above it. */
internal fun topFaceDp(tilt: Float): Float = if (tilt >= 0f) 2f + 10f * tilt else 0f

/** How deep its underside is, in dp: 2 and up to 10 above the eye, none below it. */
internal fun undersideDp(tilt: Float): Float = if (tilt < 0f) 2f + 8f * -tilt else 0f

/** How much of the top of a book standing on a board seen at [tilt] shows, in dp: up to 5 below the eye. */
internal fun bookTopDp(tilt: Float): Float = if (tilt > 0f) 5f * tilt else 0f

/** A board's faces narrow this much at their back, towards the middle of the screen, where the eye looks. */
internal const val FACE_NARROW_DP = 4f

/** The deepest a top face gets, the room it is given above a board. */
internal const val TOP_FACE_MAX_DP = 12f

/** The underside of a board is in shade: this much black over its wood. */
internal const val UNDERSIDE_SHADE = 0.35f

/** The light from the upper left along the front of a board: white at its left end, black at its right one. */
internal const val FRONT_LIGHT = 0.10f

/** The shadow of a book or an ornament on the top face of its board, behind it: this dark and this deep. */
internal const val SHELF_SHADOW_ALPHA = 0.20f
internal const val SHELF_SHADOW_DP = 3f

/** Where the eye is: the middle of the visible part of the bookcase, and half its height, in pixels on the screen. */
@Stable
internal class Perspective {
    var eye by mutableFloatStateOf(Float.NaN)
    var half by mutableFloatStateOf(1f)
}

/** The eye of the bookcase that is drawn, or null where there is no list to walk along. */
internal val LocalPerspective = staticCompositionLocalOf<Perspective?> { null }

/** How the board that what is drawn stands on is seen, asked while drawing, so that only drawing follows it. */
internal val LocalTilt = staticCompositionLocalOf<() -> Float> { { STILL_TILT } }

/** The list of a bookcase tells [perspective] where the eye is: the middle of what is seen of it. */
internal fun Modifier.eyeOf(perspective: Perspective): Modifier = onGloballyPositioned { list ->
    perspective.half = list.size.height / 2f
    perspective.eye = list.positionInRoot().y + list.size.height / 2f
}

/**
 * Where a piece of the bookcase is on the screen, kept up while the list scrolls, so that its
 * boards can be drawn as the eye sees them. Only drawing reads it: nothing is composed again.
 */
@Stable
internal class Sight(private val perspective: Perspective?, val moving: Boolean) {
    var top by mutableFloatStateOf(Float.NaN)
    var height by mutableFloatStateOf(0f)

    /** How a face is seen whose front has its middle [middle] pixels below the top of this piece. */
    fun tilt(middle: Float): Float {
        val eye = perspective ?: return STILL_TILT
        if (!moving || top.isNaN() || eye.eye.isNaN()) return STILL_TILT
        return tiltOf(top + middle, eye.eye, eye.half)
    }
}

/** A [Sight] for a piece of the bookcase: moving with the list where there is movement and a list, else still. */
@Composable
internal fun rememberSight(): Sight {
    val perspective = LocalPerspective.current
    val moving = LocalMotion.current && perspective != null
    return remember(perspective, moving) { Sight(perspective, moving) }
}

/** Keeps [sight] up to date with where this is on the screen, while it moves. */
internal fun Modifier.watchedBy(sight: Sight): Modifier =
    if (!sight.moving) this else onGloballyPositioned {
        sight.top = it.positionInRoot().y
        sight.height = it.size.height.toFloat()
    }

// ---- the wall moves ----

/**
 * How far the shelves have scrolled since the screen appeared, in pixels, negative as they go
 * up. The wall follows them (see [wallFollow]); snow and fireworks move with the wall.
 */
@Stable
class WallScroll {
    var moved by mutableFloatStateOf(0f)

    /** Hears every scroll of the shelves below it, by finger and by fling. A jump to a place moves the wall along with nothing. */
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            moved += consumed.y
            return Offset.Zero
        }
    }
}

/** The scroll of the shelves in front of the wall, or null where the wall does not move. */
val LocalWallScroll = staticCompositionLocalOf<WallScroll?> { null }

/**
 * How much of the scroll the wall follows: it hangs behind the open back of the bookcase, a
 * little deeper than the shelves, so it slides a touch slower. Without movement, all of it.
 */
internal fun wallFollow(motion: Boolean): Float = if (motion) 0.9f else 1f

/** [value] brought into 0 until [period]. */
internal fun wrap(value: Float, period: Float): Float = if (period <= 0f) value else ((value % period) + period) % period

/** How far the wall has moved, in pixels, as [scroll] and the movement say; read it while drawing. */
@Composable
internal fun rememberWallShift(): () -> Float {
    val scroll = LocalWallScroll.current
    val follow = wallFollow(LocalMotion.current)
    return remember(scroll, follow) { { (scroll?.moved ?: 0f) * follow } }
}

// ---- the pieces of the bookcase ----

/** Mixes [seed] into a number of its own, so that neighbouring boards get quite different stretches of grain. */
private fun spread(seed: Int, salt: Int): Int {
    var h = seed * -0x61c88647 + salt * -0x7a143589
    h = h xor (h ushr 15)
    h *= 0x2c1b3c6d
    return h xor (h ushr 13)
}

/** Where on the grain the wood of [seed] begins: a stretch of its own for every board. */
private fun grainShift(seed: Int, salt: Int, tile: Size): Offset = Offset(
    Math.floorMod(spread(seed, salt), 1024) / 1024f * tile.width,
    Math.floorMod(spread(seed, salt + 1), 512) / 512f * tile.height,
)

/** Wood over [topLeft] and [size]: the grain of [brush] in the colour of [tone], its grain shifted by [shift]. */
private fun DrawScope.wood(brush: Brush, tone: ColorFilter, topLeft: Offset, size: Size, shift: Offset = Offset.Zero) {
    if (size.width <= 0f || size.height <= 0f) return
    // The grain belongs to the wood: shifting the drawing and then the piece back leaves the piece in
    // its place and moves the grain under it.
    translate(-shift.x, -shift.y) { drawRect(brush, topLeft + shift, size, colorFilter = tone) }
}

/** The two side panels of the bookcase from [top] to [bottom], their grain upright, and the same all the way down. */
private fun DrawScope.panels(look: BookcaseLook, top: Float, bottom: Float) {
    val left = CASE_MARGIN_DP.dp.toPx()
    val panel = PANEL_DP.dp.toPx()
    val height = bottom - top
    wood(look.upright, look.face, Offset(left, top), Size(panel, height), Offset(look.tile.width * 0.11f, 0f))
    wood(look.upright, look.face, Offset(size.width - left - panel, top), Size(panel, height), Offset(look.tile.width * 0.57f, 0f))
}

/**
 * The front of a board, a crown or a plinth from [left] to [right] and from [top], [height]
 * high: wood with the light running along it from the upper left.
 */
private fun DrawScope.front(look: BookcaseLook, left: Float, right: Float, top: Float, height: Float, shift: Offset) {
    val size = Size(right - left, height)
    wood(look.grain, look.face, Offset(left, top), size, shift)
    drawRect(
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = FRONT_LIGHT), Color.Black.copy(alpha = FRONT_LIGHT)), startX = left, endX = right),
        Offset(left, top),
        size,
    )
}

/**
 * The top face of a board, seen from above: from its front edge at [frontTop], from [left] to
 * [right], back to [depth] above it, narrowing towards the middle of the screen at its back.
 */
private fun DrawScope.topFace(look: BookcaseLook, path: Path, left: Float, right: Float, frontTop: Float, depth: Float, shift: Offset) {
    if (depth <= 0f) return
    val narrow = FACE_NARROW_DP.dp.toPx()
    path.reset()
    path.moveTo(left, frontTop)
    path.lineTo(right, frontTop)
    path.lineTo(right - narrow, frontTop - depth)
    path.lineTo(left + narrow, frontTop - depth)
    path.close()
    clipPath(path) {
        wood(look.grain, look.top, Offset(left, frontTop - depth), Size(right - left, depth), shift)
        // Darker towards the back, where less of the light reaches.
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.12f), Color.Transparent), startY = frontTop - depth, endY = frontTop), Offset(left, frontTop - depth), Size(right - left, depth))
    }
}

/** The underside of a board, seen from below: from its front edge at [frontBottom] down [depth], in shade, narrowing at its back. */
private fun DrawScope.underside(look: BookcaseLook, path: Path, left: Float, right: Float, frontBottom: Float, depth: Float, shift: Offset) {
    if (depth <= 0f) return
    val narrow = FACE_NARROW_DP.dp.toPx()
    path.reset()
    path.moveTo(left, frontBottom)
    path.lineTo(right, frontBottom)
    path.lineTo(right - narrow, frontBottom + depth)
    path.lineTo(left + narrow, frontBottom + depth)
    path.close()
    clipPath(path) {
        wood(look.grain, look.face, Offset(left, frontBottom), Size(right - left, depth), shift)
        drawRect(Color.Black.copy(alpha = UNDERSIDE_SHADE), Offset(left, frontBottom), Size(right - left, depth))
    }
}

/**
 * The top of the bookcase: its crown, a little wider than the bookcase and lit along its top
 * edge. Below the eye its top shows above it; its underside, above the eye, is drawn by the
 * compartment under it.
 */
@Composable
internal fun BookcaseCrown(modifier: Modifier = Modifier) {
    val look = rememberBookcase()
    val sight = rememberSight()
    Spacer(
        modifier
            .fillMaxWidth()
            .height(CROWN_DP.dp)
            .testTag("bookcaseCrown")
            .watchedBy(sight)
            .drawWithCache {
                val path = Path()
                val left = (CASE_MARGIN_DP - CROWN_OVERHANG_DP).dp.toPx()
                val shift = grainShift(0, 11, look.tile)
                onDrawBehind {
                    val tilt = sight.tilt(size.height / 2f)
                    topFace(look, path, left, size.width - left, 0f, topFaceDp(tilt).dp.toPx(), shift + Offset(0f, look.tile.height * 0.5f))
                    front(look, left, size.width - left, 0f, size.height, shift)
                    drawRect(Color.White.copy(alpha = 0.30f), Offset(left, 0f), Size(size.width - 2 * left, 1.dp.toPx()))
                }
            },
    )
}

/**
 * The foot of the bookcase: the plinth, set back between the sides, which run down to the floor,
 * and darker; the board above reaches out over it, and above the eye its underside shows. Below
 * it, a soft shadow on the wall.
 */
@Composable
internal fun BookcasePlinth(modifier: Modifier = Modifier) {
    val look = rememberBookcase()
    val sight = rememberSight()
    Spacer(
        modifier
            .fillMaxWidth()
            .height((PLINTH_DP + FLOOR_SHADOW_DP).dp)
            .testTag("bookcasePlinth")
            .watchedBy(sight)
            .drawWithCache {
                val path = Path()
                val floor = PLINTH_DP.dp.toPx()
                val caseLeft = CASE_MARGIN_DP.dp.toPx()
                val inside = BOARD_INSET_DP.dp.toPx()
                val setBack = PLINTH_SET_BACK_DP.dp.toPx()
                val shadow = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent), startY = floor, endY = size.height)
                val overhang = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent), startY = 0f, endY = setBack)
                val shift = grainShift(1, 13, look.tile)
                onDrawBehind {
                    drawRect(shadow, Offset(caseLeft, floor), Size(size.width - 2 * caseLeft, size.height - floor))
                    front(look, inside, size.width - inside, 0f, floor, shift)
                    drawRect(Color.Black.copy(alpha = PLINTH_DARK), Offset(inside, 0f), Size(size.width - 2 * inside, floor))
                    drawRect(overhang, Offset(inside, 0f), Size(size.width - 2 * inside, setBack))
                    // The underside of the last board, when it is above the eye.
                    val above = sight.tilt(-BOARD_FRONT_DP.dp.toPx() / 2f)
                    underside(look, path, inside, size.width - inside, 0f, undersideDp(above).dp.toPx(), shift)
                    panels(look, 0f, floor)
                }
            },
    )
}

/**
 * A compartment of the bookcase, or a part of one, as wide as the screen. [top]: it begins
 * below a board, or below the crown when [belowCrown]; where that is above the eye, its
 * underside shows at the top. [board]: a shelf board closes it at the bottom, and what is in
 * it stands on the top line of that board's front; below the eye the board's top face shows
 * behind them. Between the side panels the back is open: the wall shows through, dimmer, and
 * darker towards the edges. [seed] gives the board its own stretch of grain, and its confetti
 * at the New Year, which lies on its top face between what stands on it; at Christmas lights
 * hang from its front edge, in front of everything.
 */
@Composable
internal fun Compartment(seed: Int, top: Boolean, board: Boolean, modifier: Modifier = Modifier, belowCrown: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val look = rememberBookcase()
    val phase = festivePhase()
    val sight = rememberSight()
    val density = LocalDensity.current
    // How the board of this compartment is seen, for what stands on it.
    val tilt: () -> Float = remember(sight, density) { { sight.tilt(sight.height - with(density) { BOARD_FRONT_DP.dp.toPx() } / 2f) } }
    Box(
        modifier
            .fillMaxWidth()
            .then(if (board) Modifier.testTag("wallShelf") else Modifier)
            .watchedBy(sight)
            .drawWithCache {
                val piece = CompartmentDrawing(seed, top, board, belowCrown, this, look)
                onDrawBehind { piece.draw(this, sight) }
            },
    ) {
        CompositionLocalProvider(LocalTilt provides tilt) {
            // The board is drawn behind all of this: confetti lies on its top face, below the books.
            if (board && phase == FestivePhase.NEW_YEAR) {
                Confetti(seed, tilt, Modifier.align(Alignment.BottomStart).padding(horizontal = BOARD_INSET_DP.dp).fillMaxWidth().height((TOP_FACE_MAX_DP + BOARD_FRONT_DP).dp))
            }
            content()
            if (board && phase == FestivePhase.CHRISTMAS) {
                FairyLights(top = 0.dp, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = BOARD_INSET_DP.dp).fillMaxWidth().height(BOARD_FRONT_DP.dp))
            }
        }
    }
}

/** Everything of a compartment that is drawn behind what is in it: worked out once for its size, its board faces as the eye sees them. */
private class CompartmentDrawing(seed: Int, private val top: Boolean, private val board: Boolean, belowCrown: Boolean, scope: CacheDrawScope, private val look: BookcaseLook) {
    private val width = scope.size.width
    private val height = scope.size.height
    private val px = scope.density
    private val inside = BOARD_INSET_DP * px
    private val wallLeft = CASE_INSIDE_DP * px
    private val wallRight = width - wallLeft
    private val frontTop = if (board) height - BOARD_FRONT_DP * px else height
    private val aboveMiddle = -(if (belowCrown) CROWN_DP else BOARD_FRONT_DP) * px / 2f
    private val shade = SHADE_DP * px
    private val boardShift = grainShift(seed, 3, look.tile)
    private val undersideShift = grainShift(seed, 5, look.tile)
    private val fromTop = Brush.verticalGradient(listOf(Color.Black.copy(alpha = SHADE_TOP), Color.Transparent), startY = 0f, endY = shade)
    private val fromBottom = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = SHADE_BOTTOM)), startY = frontTop - shade, endY = frontTop)
    private val fromLeft = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = SHADE_SIDE), Color.Transparent), startX = wallLeft, endX = wallLeft + shade)
    private val fromRight = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = SHADE_SIDE)), startX = wallRight - shade, endX = wallRight)
    private val face = Path()
    private val side = Path()

    fun draw(scope: DrawScope, sight: Sight) = with(scope) {
        if (width <= 0f || height <= 0f) return@with
        // How the board above and the board below are seen from where the eye is now.
        val undersideDepth = if (top) undersideDp(sight.tilt(aboveMiddle)) * px else 0f
        val topDepth = if (board) topFaceDp(sight.tilt(height - BOARD_FRONT_DP * px / 2f)) * px else 0f
        // The wall through the open back, darker inside the bookcase than outside it.
        val back = Size(wallRight - wallLeft, frontTop)
        if (back.width > 0f && back.height > 0f) {
            drawRect(Color.Black.copy(alpha = COMPARTMENT_DIM), Offset(wallLeft, 0f), back)
            if (top) drawRect(fromTop, Offset(wallLeft, 0f), Size(back.width, minOf(shade, back.height)))
            if (board) drawRect(fromBottom, Offset(wallLeft, maxOf(0f, frontTop - shade)), Size(back.width, minOf(shade, back.height)))
            drawRect(fromLeft, Offset(wallLeft, 0f), Size(minOf(shade, back.width), back.height))
            drawRect(fromRight, Offset(maxOf(wallLeft, wallRight - shade), 0f), Size(minOf(shade, back.width), back.height))
        }
        // The inner sides of the panels, running back into the bookcase: the left one in the light
        // from the upper left, the right one in shade. Where a board face meets them, their back
        // edge is shorter than their front one, as it is further away.
        sideFace(inside, inside + INNER_SIDE_DP * px, undersideDepth, topDepth, Offset(look.tile.width * 0.31f, 0f), INNER_LIT)
        sideFace(width - inside, width - inside - INNER_SIDE_DP * px, undersideDepth, topDepth, Offset(look.tile.width * 0.83f, 0f), INNER_SHADE)
        // The underside of the board above, seen from below, and the top face of this board, seen from above.
        underside(look, face, inside, width - inside, 0f, undersideDepth, undersideShift)
        if (board) {
            topFace(look, face, inside, width - inside, frontTop, topDepth, boardShift + Offset(0f, look.tile.height * 0.5f))
            front(look, inside, width - inside, frontTop, BOARD_FRONT_DP * px, boardShift)
            val line = 1.dp.toPx()
            drawRect(Color.White.copy(alpha = 0.25f), Offset(inside, frontTop), Size(width - 2 * inside, line))
            drawRect(Color.Black.copy(alpha = 0.35f), Offset(inside, height - line), Size(width - 2 * inside, line))
        }
        panels(look, 0f, height)
    }

    /**
     * An inner side face from [front] (at the panel) to [back] (at the open back), from the top of
     * this piece to the front of its board, its back edge shortened by the faces that meet it.
     * Those are drawn over it and narrow by [FACE_NARROW_DP]: there it is [INNER_SIDE_BACK_DP] wide.
     */
    private fun DrawScope.sideFace(front: Float, back: Float, above: Float, below: Float, shift: Offset, dark: Float) {
        side.reset()
        side.moveTo(front, 0f)
        side.lineTo(back, above)
        side.lineTo(back, frontTop - below)
        side.lineTo(front, frontTop)
        side.close()
        val left = minOf(front, back)
        clipPath(side) {
            wood(look.upright, look.face, Offset(left, 0f), Size(kotlin.math.abs(back - front), frontTop), shift)
            drawRect(Color.Black.copy(alpha = dark), Offset(left, 0f), Size(kotlin.math.abs(back - front), frontTop))
        }
    }
}

// ---- words on the wall ----

/** How solid the paper of a label is at the least: the page's colour, nearly all of it. */
internal const val PLATE_ALPHA = 0.88f

/** How far a label reaches beyond its words, across and up and down, and how round its corners are. */
internal const val PLATE_ACROSS_DP = 10f
private const val PLATE_UPDOWN_DP = 4f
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
    val wall = LocalWall.current
    val pageDark = LocalShelfColors.current.dark
    val alpha = remember(scheme.background, scheme.onBackground, wall, pageDark) { plateAlpha(scheme.background, scheme.onBackground, wall, pageDark) }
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
 * strip under the dashes of a book that is away): the veiled wall at its darkest and its
 * lightest point, in the lamplight and out of it, and outside the bookcase as well as in the
 * darkest corner of a compartment.
 */
internal fun groundsOnWall(page: Color, wall: Wall, pageDark: Boolean, overlay: Float): List<Color> =
    wallExtremes(wall).flatMap { point ->
        listOf(0f, lampStrength(wall.dark)).flatMap { lamp ->
            val lit = mix(mix(point, page, wallVeil(pageDark, wall.dark)), LampColour, lamp)
            listOf(0f, COMPARTMENT_DARKEST).map { dark -> mix(mix(lit, Color.Black, dark), page, overlay) }
        }
    }

/** [under] with [over] laid on it, [amount] of it, as the screen mixes them. */
internal fun mix(under: Color, over: Color, amount: Float): Color = Color(
    red = under.red + (over.red - under.red) * amount,
    green = under.green + (over.green - under.green) * amount,
    blue = under.blue + (over.blue - under.blue) * amount,
)

/** What the rules ask, with a little room: the wall is judged by its two extremes here, by all its points in the tests. */
private const val MARGIN = 0.05f

/** The least of [overlay] from [from] up, in steps of a hundredth, on which [ink] reaches [ratio] wherever it is on [wall]. */
private fun solidEnough(ink: Color, page: Color, wall: Wall, pageDark: Boolean, ratio: Float, from: Float): Float {
    var overlay = from
    while (overlay < 1f && groundsOnWall(page, wall, pageDark, overlay).minOf { contrast(ink, it) } < ratio + MARGIN) {
        overlay = (overlay + 0.01f).coerceAtMost(1f)
    }
    return overlay
}

/**
 * How solid a label is on [wall]: [PLATE_ALPHA], or more where the text of the theme would not
 * reach 4.5 to 1 on it everywhere. The pictures stay as they are.
 */
internal fun plateAlpha(page: Color, text: Color, wall: Wall, pageDark: Boolean): Float =
    solidEnough(text, page, wall, pageDark, 4.5f, PLATE_ALPHA)

/**
 * [ink] made readable on a label in front of [wall]: moved towards [text] until it reaches
 * [ratio] on the label wherever it is. Quiet words stay as quiet as they can.
 */
internal fun plateInk(ink: Color, text: Color, page: Color, wall: Wall, pageDark: Boolean, ratio: Float = 4.5f): Color {
    val grounds = groundsOnWall(page, wall, pageDark, plateAlpha(page, text, wall, pageDark))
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

/**
 * How much of [page] lies under the dashes of a book that is away on [wall]: [AWAY_BACKING],
 * or more where the dashes in [line] would not reach 3 to 1 on it everywhere.
 */
internal fun awayBacking(page: Color, line: Color, wall: Wall, pageDark: Boolean): Float =
    solidEnough(line, page, wall, pageDark, 3f, AWAY_BACKING)

/** The colour of quiet words: on a label in front of the wall as readable as they have to be. */
@Composable
internal fun quietInk(): Color {
    val scheme = MaterialTheme.colorScheme
    if (!LocalOnWall.current) return scheme.onSurfaceVariant
    val wall = LocalWall.current
    val pageDark = LocalShelfColors.current.dark
    return remember(scheme, wall, pageDark) { plateInk(scheme.onSurfaceVariant, scheme.onBackground, scheme.background, wall, pageDark) }
}

/** The accent colour of words such as a button's, the same way. */
@Composable
internal fun accentInk(): Color {
    val scheme = MaterialTheme.colorScheme
    if (!LocalOnWall.current) return scheme.primary
    val wall = LocalWall.current
    val pageDark = LocalShelfColors.current.dark
    return remember(scheme, wall, pageDark) { plateInk(scheme.primary, scheme.onBackground, scheme.background, wall, pageDark) }
}

// ---- shadows ----

/** Everything throws its shadow this far to the right onto the wall: the light comes from the upper left. */
internal const val CAST_OFFSET_DP = 3f

/** How soft a cast shadow is: a blur of 4 as the website writes it, which spreads it by 2. */
internal const val CAST_SPREAD_DP = 2f

internal const val CAST_ALPHA = 0.18f

/** Where a leaning book touches its board: this dark at the corner it stands on. */
internal const val CONTACT_ALPHA = 0.25f

/**
 * A cast shadow is six shapes on top of each other, each a little larger than the one before.
 * Where they end is a bell curve cut in six, in spreads from the edge: together they fade out
 * as a blurred shadow does, on every phone and without drawing anything twice per frame.
 */
private val CastSteps = floatArrayOf(-1.383f, -0.674f, -0.210f, 0.210f, 0.674f, 1.383f)

/** How dark each of the six is, so that all of them on top of each other make [CAST_ALPHA]. */
internal val CAST_LAYER_ALPHA = 1f - (1f - CAST_ALPHA).pow(1f / CastSteps.size)

/**
 * The shadow a book of [width] and [height] throws onto the wall behind it. It ends at its
 * foot; behind that is the top face of the board, where [shelfShadow] is.
 */
internal fun DrawScope.castShadow(width: Float, height: Float, corner: Float) {
    val spread = CAST_SPREAD_DP.dp.toPx()
    val offset = CAST_OFFSET_DP.dp.toPx()
    val layer = Color.Black.copy(alpha = CAST_LAYER_ALPHA)
    clipRect(-4 * spread, -4 * spread, width + offset + 4 * spread, height) {
        for (step in CastSteps) {
            val grow = step * spread
            drawRoundRect(layer, Offset(offset - grow, -grow), Size(width + 2 * grow, height + 2 * grow), CornerRadius((corner + grow).coerceAtLeast(0f)))
        }
    }
}

/**
 * The soft shadow on the top face of the board behind something that stands on it from [left]
 * to [right], its foot at [foot], when the board is below the eye ([tilt]) and its top shows:
 * as wide as it is, [SHELF_SHADOW_DP] deep or as deep as the face, and a little to the right,
 * as the light comes from the upper left.
 */
internal fun DrawScope.shelfShadow(left: Float, right: Float, foot: Float, tilt: Float) {
    val depth = minOf(SHELF_SHADOW_DP, topFaceDp(tilt)).dp.toPx()
    if (depth <= 0f || right <= left) return
    val offset = CAST_OFFSET_DP.dp.toPx()
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = SHELF_SHADOW_ALPHA)), startY = foot - depth, endY = foot),
        Offset(left + offset, foot - depth),
        Size(right - left, depth),
    )
}

/**
 * Where a leaning book touches its board: at the corner it stands on, on the top face behind
 * it, fading out along the board as its bottom edge rises off it. [foot] is that corner,
 * [reach] how far along it fades. Nothing where the top face does not show.
 */
internal fun DrawScope.footShadow(foot: Offset, reach: Float, tilt: Float) {
    val depth = minOf(SHELF_SHADOW_DP, topFaceDp(tilt)).dp.toPx()
    if (depth <= 0f) return
    val centre = Offset(foot.x + reach * 0.25f, foot.y)
    clipRect(left = foot.x - reach, top = foot.y - depth, right = foot.x + 2 * reach, bottom = foot.y) {
        scale(1f, depth / reach, pivot = centre) {
            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = CONTACT_ALPHA), Color.Transparent), center = centre, radius = reach), reach, centre)
        }
    }
}

/**
 * What an ornament throws, worked out once per kind: [image] is its shadow on the wall, blurred,
 * with [margin] room around the ornament for the blur; it stands on the board from [footLeft]
 * to [footRight]. Both in pixels.
 */
internal class OrnamentShade(val image: ImageBitmap, val margin: Float, val footLeft: Float, val footRight: Float)

/**
 * The shadows of the ornaments. An ornament is not a box, so its shadow is its own outline,
 * blurred: drawn once into a small picture and kept, the way the wall is. It is the outline of
 * the ornament at rest, so it stays still while a leaf stirs or the cat breathes.
 */
internal object OrnamentShades {
    private val made = HashMap<Pair<OrnamentKind, Float>, OrnamentShade>()

    fun of(kind: OrnamentKind, density: Density): OrnamentShade = synchronized(made) {
        made.getOrPut(kind to density.density) { make(kind, density) }
    }

    private fun make(kind: OrnamentKind, density: Density): OrnamentShade {
        val (wDp, hDp) = ornamentSize(kind)
        val width = wDp * density.density
        val height = hDp * density.density
        val spread = CAST_SPREAD_DP * density.density
        // Room for the blur, and for leaves that reach a little past the ornament's own width.
        val margin = ceil(3 * spread + 8 * density.density) + 1f
        val w = ceil(width + 2 * margin).toInt()
        val h = ceil(height + 2 * margin).toInt()
        val outline = ImageBitmap(w, h)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(outline), Size(w.toFloat(), h.toFloat())) {
            inset(margin, margin, w - margin - width, h - margin - height) { ornament(kind, 0f, false) }
        }
        val pixels = IntArray(w * h)
        outline.readPixels(pixels)
        val alpha = FloatArray(w * h) { (pixels[it] ushr 24) / 255f }
        // Where it stands: what of it touches the last dp and a half above the board.
        val footTop = (margin + height - 1.5f * density.density).toInt().coerceIn(0, h - 1)
        val footBottom = (margin + height).toInt().coerceIn(footTop + 1, h)
        var left = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        for (y in footTop until footBottom) for (x in 0 until w) {
            if (alpha[y * w + x] > 0.5f) {
                left = minOf(left, x)
                right = maxOf(right, x)
            }
        }
        val blurred = blur(alpha, w, h, spread)
        val shadow = IntArray(w * h) { (blurred[it] * CAST_ALPHA * 255f).roundToInt().coerceIn(0, 255) shl 24 }
        val image = android.graphics.Bitmap.createBitmap(shadow, w, h, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
        return if (left > right) {
            OrnamentShade(image, margin, 0f, width)
        } else {
            OrnamentShade(image, margin, left - margin, right + 1 - margin)
        }
    }

    /** A blur by [spread] pixels, along the rows and then down the columns. */
    private fun blur(values: FloatArray, w: Int, h: Int, spread: Float): FloatArray {
        val radius = ceil(3 * spread).toInt()
        val kernel = FloatArray(2 * radius + 1) { i -> exp(-((i - radius) * (i - radius)) / (2f * spread * spread)) }
        val sum = kernel.sum()
        for (i in kernel.indices) kernel[i] /= sum
        val across = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var v = 0f
            for (k in -radius..radius) {
                val xx = x + k
                if (xx in 0 until w) v += values[y * w + xx] * kernel[k + radius]
            }
            across[y * w + x] = v
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var v = 0f
            for (k in -radius..radius) {
                val yy = y + k
                if (yy in 0 until h) v += across[yy * w + x] * kernel[k + radius]
            }
            out[y * w + x] = v
        }
        return out
    }
}

/** The shadows of an ornament on the shelf: on the wall to its right, and behind where it stands, on the top of the board. */
@Composable
internal fun Modifier.ornamentShadows(kind: OrnamentKind): Modifier {
    val density = LocalDensity.current
    val shade = remember(kind, density) { OrnamentShades.of(kind, density) }
    val tilt = LocalTilt.current
    return drawBehind {
        clipRect(-shade.margin, -shade.margin, size.width + CAST_OFFSET_DP.dp.toPx() + shade.margin, size.height) {
            drawImage(shade.image, Offset(CAST_OFFSET_DP.dp.toPx() - shade.margin, -shade.margin))
        }
        shelfShadow(shade.footLeft, shade.footRight, size.height, tilt())
    }
}
