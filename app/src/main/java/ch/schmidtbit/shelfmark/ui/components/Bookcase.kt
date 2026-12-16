package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Matrix
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.ui.theme.ShelfColors
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

// The spine view is a bookcase: each row of books is one bay of it, with wooden sides, a board
// to stand on and a painted wall behind (tools/wallpaper/make_wall.py paints the wall). The light
// comes from a lamp at the upper left, so every book and ornament throws a soft shadow onto the
// wall to its right and a dark line where it stands. Nothing of it moves. The covers view and
// the list keep their plain look. The website draws the same bookcase with the same numbers.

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

/**
 * How a spine is coloured: [colour] for the spine, [ink] for its title, and on a jacket the
 * [label] the title is printed on.
 */
internal data class SpineLook(val colour: Color, val ink: Color, val label: Color? = null)

internal fun spineLook(base: Color, style: SpineStyle): SpineLook = when (style) {
    SpineStyle.LEATHER -> {
        val hide = lerpDark(base, LEATHER_DEPTH)
        SpineLook(hide, if (contrast(LeatherGold, spineMiddle(hide)) >= GOLD_CONTRAST) LeatherGold else contentColorOn(hide))
    }
    SpineStyle.JACKET -> lerpLight(base, 0.80f).let { label -> SpineLook(base, contentColorOn(label), label) }
    else -> SpineLook(base, contentColorOn(base))
}

/** The lightest part of a spine's round shading: the middle, where the title is. */
internal fun spineMiddle(colour: Color): Color = lerpLight(colour, 0.10f)

/** The contrast of two colours, from 1 to 21, counted as the accessibility guidelines do. */
internal fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

// ---- the bookcase ----

/** The wooden side of a bay, left and right, in dp. */
internal const val UPRIGHT_DP = 8f

/** The top face of a board, seen from a little above. */
internal const val BOARD_TOP_DP = 4f

/** The front of a board, as deep as the whole board was before it had a top. */
internal const val BOARD_FRONT_DP = 15f

internal const val BOARD_DP = BOARD_TOP_DP + BOARD_FRONT_DP

/**
 * The shadow a board throws below it, as deep as before the bookcase: onto the page under the
 * last bay of a shelf, onto the wall of a bay right under it. Either way the rows stand where
 * they stood, only further apart by the top of the board.
 */
internal const val BOARD_SHADOW_DP = 9f

/** One tile of the wall is shown this wide, on the website in CSS pixels. */
internal const val WALL_TILE_DP = 320f

/** The colour of the lamp that lights the wall from above. */
private val LampColour = Color(0xFFFFD9A0)

/** The two painted walls. Each is decoded once for the whole app and kept: never per book, never per frame. */
internal object WallTiles {
    private val decoded = HashMap<Int, ImageBitmap>()

    /** Light themes have the light wall, dark ones the dark wall with its fireflies. */
    fun resourceFor(dark: Boolean): Int = if (dark) R.drawable.shelf_wall_dark else R.drawable.shelf_wall_light

    fun get(resources: Resources, dark: Boolean): ImageBitmap = synchronized(decoded) {
        decoded.getOrPut(resourceFor(dark)) { ImageBitmap.imageResource(resources, resourceFor(dark)) }
    }
}

/** What the bays of a shelf share, made once for the screen: the wall and the weave of cloth spines. */
@Stable
internal class BookcaseLook(val wall: Brush, val weave: Brush, val dark: Boolean)

@Composable
internal fun rememberBookcase(): BookcaseLook {
    val dark = LocalShelfColors.current.dark
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    return remember(dark, density, resources) {
        val tile = WallTiles.get(resources, dark)
        val wall = ImageShader(tile, TileMode.Repeated, TileMode.Repeated).apply {
            val scale = with(density) { WALL_TILE_DP.dp.toPx() } / tile.width
            // From the top left corner of the wall, just inside the left side of the bay.
            setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(with(density) { UPRIGHT_DP.dp.toPx() }, 0f) })
        }
        BookcaseLook(ShaderBrush(wall), ShaderBrush(weave(density)), dark)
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
 * One bay of the bookcase: the painted wall, a wooden side left and right, and the board the
 * [content] stands on. [seed] gives the board its own grain. A bay [under] another one reaches
 * up to the board above, into the shadow it throws; below the [last] bay of a shelf its board
 * throws that shadow onto the page. In the festive season snow falls in front of the wall,
 * behind the books, and lights hang from the front edge of the board.
 */
@Composable
internal fun Bay(
    seed: Int,
    look: BookcaseLook,
    under: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    spacing: Dp = 2.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val wood = LocalShelfColors.current
    val festive = LocalFestive.current != null
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .testTag("bookcase")
                .drawWithCache {
                    val bay = BayDrawing(seed, size, this, wood, look)
                    onDrawBehind { bay.draw(this) }
                },
        ) {
            if (festive) {
                WallSnow(seed, Modifier.matchParentSize().padding(start = UPRIGHT_DP.dp, end = UPRIGHT_DP.dp, bottom = BOARD_DP.dp).clipToBounds())
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = (if (under) 14f + BOARD_SHADOW_DP else 14f).dp, bottom = BOARD_DP.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.Bottom,
                content = content,
            )
            if (festive) {
                FairyLights(
                    top = BOARD_TOP_DP.dp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = UPRIGHT_DP.dp).fillMaxWidth().height(BOARD_DP.dp),
                )
            }
        }
        if (last) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(BOARD_SHADOW_DP.dp)
                    .testTag("boardShadow")
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent))),
            )
        }
    }
}

/** Everything of a bay that is drawn behind the books, worked out once for its size. */
private class BayDrawing(seed: Int, size: Size, density: Density, private val wood: ShelfColors, private val look: BookcaseLook) {
    private val px = density.density
    private val width = size.width
    private val height = size.height
    private val upright = UPRIGHT_DP * px
    private val wallLeft = upright
    private val wallRight = width - upright
    private val wallWidth = (wallRight - wallLeft).coerceAtLeast(0f)
    private val wallBottom = (height - BOARD_DP * px).coerceAtLeast(0f)
    private val frontTop = wallBottom + BOARD_TOP_DP * px
    private val grainDark = lerpDark(wood.woodDark, 0.25f)
    private val board = linesOf(woodGrain(seed, wallWidth / px, BOARD_FRONT_DP), horizontal = true)
    private val leftSide = linesOf(woodGrain(seed * 7 + 1, height / px, UPRIGHT_DP), horizontal = false)
    private val rightSide = linesOf(woodGrain(seed * 7 + 2, height / px, UPRIGHT_DP), horizontal = false)

    // A lamp above the middle of the bay; its light reaches about as far as the bay is wide.
    private val lamp = Brush.radialGradient(
        listOf(LampColour.copy(alpha = if (look.dark) 0.08f else 0.10f), LampColour.copy(alpha = 0f)),
        center = Offset(width / 2f, 0f),
        radius = (0.9f * wallWidth).coerceAtLeast(1f),
    )

    fun draw(scope: DrawScope) = with(scope) {
        if (wallBottom > 0f && wallWidth > 0f) wall()
        if (wallWidth > 0f) board()
        side(0f, leftSide)
        side(wallRight, rightSide)
    }

    private fun DrawScope.wall() {
        val origin = Offset(wallLeft, 0f)
        val area = Size(wallWidth, wallBottom)
        drawRect(look.wall, origin, area)
        // Under the board above, the wall is in its shadow.
        val top = minOf(18f * px, wallBottom)
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent), endY = top), origin, Size(wallWidth, top))
        // Along the sides, a little of their shadow.
        val side = minOf(10f * px, wallWidth / 2f)
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent), startX = wallLeft, endX = wallLeft + side), origin, Size(side, wallBottom))
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), startX = wallRight - side, endX = wallRight),
            Offset(wallRight - side, 0f),
            Size(side, wallBottom),
        )
        drawRect(lamp, origin, area)
    }

    private fun DrawScope.board() {
        val topFace = BOARD_TOP_DP * px
        val front = BOARD_FRONT_DP * px
        // The top face catches the light from above: lighter than the front, darkest at the back.
        drawRect(
            Brush.verticalGradient(listOf(wood.wood, wood.woodLight), startY = wallBottom, endY = frontTop),
            Offset(wallLeft, wallBottom),
            Size(wallWidth, topFace),
        )
        drawRect(
            Brush.verticalGradient(listOf(wood.wood, wood.woodDark), startY = frontTop, endY = frontTop + front),
            Offset(wallLeft, frontTop),
            Size(wallWidth, front),
        )
        translate(wallLeft, frontTop) {
            clipRect(0f, 0f, wallWidth, front) { drawGrain(board) }
        }
        // The rounded front edge, where the light runs along it.
        drawRect(Color.White.copy(alpha = 0.30f), Offset(wallLeft, frontTop), Size(wallWidth, 1f * px))
        // And the lower edge, turning away from the light.
        val edge = 3f * px
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)), startY = frontTop + front - edge, endY = frontTop + front),
            Offset(wallLeft, frontTop + front - edge),
            Size(wallWidth, edge),
        )
    }

    private fun DrawScope.side(left: Float, grain: GrainLines) {
        // Round where it faces the room: lit on the left, flat in the middle, darker to the right.
        drawRect(
            Brush.horizontalGradient(0f to wood.woodLight, 0.35f to wood.wood, 0.70f to wood.wood, 1f to wood.woodDark, startX = left, endX = left + upright),
            Offset(left, 0f),
            Size(upright, height),
        )
        translate(left, 0f) {
            clipRect(0f, 0f, upright, height) { drawGrain(grain) }
        }
        // Lit on its left edge, in shade on its right, as everything here.
        drawRect(Color.White.copy(alpha = 0.24f), Offset(left, 0f), Size(1f * px, height))
        drawRect(Color.Black.copy(alpha = 0.22f), Offset(left + upright - 1f * px, 0f), Size(1f * px, height))
    }

    /** Draws [grain] along a piece of wood, its lines made once with the bay. */
    private fun DrawScope.drawGrain(grain: GrainLines) {
        grain.lines.forEach { drawPath(it.path, it.colour, style = it.stroke) }
        grain.knots.forEach { centre ->
            drawOval(wood.woodDark.copy(alpha = 0.30f), Offset(centre.x - 3.6f * px, centre.y - 1.9f * px), Size(7.2f * px, 3.8f * px), style = Stroke(0.6f * px))
            drawOval(wood.woodDark.copy(alpha = 0.45f), Offset(centre.x - 1.7f * px, centre.y - 0.9f * px), Size(3.4f * px, 1.8f * px))
        }
    }

    /** The lines of [grain] in pixels: along x for a board, along y for a side, which has no knots. */
    private fun linesOf(grain: WoodGrain, horizontal: Boolean): GrainLines {
        fun at(along: Float, across: Float) = if (horizontal) Offset(along * px, across * px) else Offset(across * px, along * px)
        val lines = grain.streaks.map { s ->
            val run = s.end - s.start
            val path = Path().apply {
                at(s.start, s.across).let { moveTo(it.x, it.y) }
                val c1 = at(s.start + run / 3f, s.across - s.wave)
                val c2 = at(s.start + run * 2f / 3f, s.across + s.wave)
                val end = at(s.end, s.across + s.wave / 2f)
                cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            }
            GrainLine(path, if (s.light) wood.woodLight.copy(alpha = s.alpha) else grainDark.copy(alpha = s.alpha), Stroke(s.width * px))
        }
        return GrainLines(lines, if (horizontal) grain.knots.map { at(it.along, it.across) } else emptyList())
    }
}

private class GrainLine(val path: Path, val colour: Color, val stroke: Stroke)

private class GrainLines(val lines: List<GrainLine>, val knots: List<Offset>)

/** One line of grain in a piece of wood, in dp: along it from [start] to [end], [across] it at its start. */
internal data class Streak(val start: Float, val end: Float, val across: Float, val wave: Float, val width: Float, val alpha: Float, val light: Boolean)

/** A small knot in a board, in dp. */
internal data class Knot(val along: Float, val across: Float)

internal class WoodGrain(val streaks: List<Streak>, val knots: List<Knot>)

/**
 * The grain of a piece of wood [length] long and [thickness] thick, in dp: long, thin streaks
 * of different darkness and width, and now and then a small knot. It follows from [seed] alone,
 * so a board looks the same every time it is drawn.
 */
internal fun woodGrain(seed: Int, length: Float, thickness: Float): WoodGrain {
    val random = Random(seed)
    val streaks = ArrayList<Streak>()
    val lanes = (thickness / 1.4f).toInt().coerceAtLeast(2)
    for (lane in 0 until lanes) {
        val across = thickness * (lane + 0.3f + 0.4f * random.nextFloat()) / lanes
        var at = -random.nextFloat() * 60f
        while (at < length) {
            val run = 30f + random.nextFloat() * 140f
            val start = at.coerceAtLeast(0f)
            val end = (at + run).coerceAtMost(length)
            val wave = (random.nextFloat() - 0.5f) * 1.2f
            val width = 0.35f + random.nextFloat() * 0.7f
            val alpha = 0.08f + random.nextFloat() * 0.22f
            val light = random.nextFloat() < 0.25f
            if (end - start > 4f) streaks += Streak(start, end, across, wave, width, alpha, light)
            at += run + 4f + random.nextFloat() * 36f
        }
    }
    val knots = ArrayList<Knot>()
    var at = 60f + random.nextFloat() * 200f
    while (at < length - 20f) {
        if (random.nextFloat() < 0.45f) knots += Knot(at, thickness * (0.35f + 0.3f * random.nextFloat()))
        at += 180f + random.nextFloat() * 260f
    }
    return WoodGrain(streaks, knots)
}

// ---- shadows ----

/** Everything throws its shadow this far to the right onto the wall: the light comes from the upper left. */
internal const val CAST_OFFSET_DP = 3f

/** How soft a cast shadow is: a blur of 4 as the website writes it, which spreads it by 2. */
internal const val CAST_SPREAD_DP = 2f

internal const val CAST_ALPHA = 0.18f

/** The dark line where a book or an ornament stands on the board. */
internal const val CONTACT_ALPHA = 0.25f
internal const val CONTACT_DP = 3f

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
 * foot: below that is the board, where [contactShadow] is. Something that does not stand on
 * the board, a note pinned to the wall, throws all of it.
 */
internal fun DrawScope.castShadow(width: Float, height: Float, corner: Float, standing: Boolean = true) {
    val spread = CAST_SPREAD_DP.dp.toPx()
    val offset = CAST_OFFSET_DP.dp.toPx()
    val layer = Color.Black.copy(alpha = CAST_LAYER_ALPHA)
    clipRect(-4 * spread, -4 * spread, width + offset + 4 * spread, if (standing) height else height + 4 * spread) {
        for (step in CastSteps) {
            val grow = step * spread
            drawRoundRect(layer, Offset(offset - grow, -grow), Size(width + 2 * grow, height + 2 * grow), CornerRadius((corner + grow).coerceAtLeast(0f)))
        }
    }
}

/** A fade from dark to nothing, in three steps of a dp each. */
private val ContactSteps = floatArrayOf(0.833f, 0.5f, 0.167f)

/** The soft dark line on the board where something stands from [left] to [right], its foot at [foot]. */
internal fun DrawScope.contactShadow(left: Float, right: Float, foot: Float) {
    val width = right - left
    if (width <= 0f) return
    val step = CONTACT_DP.dp.toPx() / ContactSteps.size
    val soft = minOf(1.5.dp.toPx(), width / 4f) / width
    val brush = Brush.horizontalGradient(
        0f to Color.Transparent, soft to Color.Black, 1f - soft to Color.Black, 1f to Color.Transparent,
        startX = left, endX = right,
    )
    ContactSteps.forEachIndexed { i, strength ->
        drawRect(brush, Offset(left, foot + i * step), Size(width, step), alpha = CONTACT_ALPHA * strength)
    }
}

/**
 * Where a leaning book touches the board: at the corner it stands on, fading out along the
 * board as its bottom edge rises off it. [foot] is that corner, [reach] how far along it fades.
 */
internal fun DrawScope.footShadow(foot: Offset, reach: Float) {
    val depth = CONTACT_DP.dp.toPx()
    val centre = Offset(foot.x + reach * 0.25f, foot.y)
    clipRect(left = foot.x - reach, top = foot.y, right = foot.x + 2 * reach, bottom = foot.y + 2 * depth) {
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

/** The shadows of an ornament on the shelf: on the wall to its right, and where it stands. */
@Composable
internal fun Modifier.ornamentShadows(kind: OrnamentKind): Modifier {
    val density = LocalDensity.current
    val shade = remember(kind, density) { OrnamentShades.of(kind, density) }
    return drawBehind {
        clipRect(-shade.margin, -shade.margin, size.width + CAST_OFFSET_DP.dp.toPx() + shade.margin, size.height) {
            drawImage(shade.image, Offset(CAST_OFFSET_DP.dp.toPx() - shade.margin, -shade.margin))
        }
        contactShadow(shade.footLeft, shade.footRight, size.height)
    }
}
