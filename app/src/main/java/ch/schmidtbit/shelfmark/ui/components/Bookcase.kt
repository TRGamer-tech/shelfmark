package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Matrix
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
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
import androidx.compose.ui.graphics.lerp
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
import ch.schmidtbit.shelfmark.util.FestivePhase
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

// The library hangs its shelves on a painted wall (tools/wallpaper/make_wall.py paints it): one
// picture behind the spine view and the covers view, which stays put while the shelves scroll.
// Each row is a board on two iron brackets. The light comes from the upper left, so every book
// and ornament throws a soft shadow onto the wall to its right and a dark line where it stands,
// and words on the wall get a small label of paper under them. Nothing of it moves. The list
// keeps its plain page. The website draws the same wall and shelves with the same numbers.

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

// ---- the wall and its shelves ----

/** The top face of a board, seen from a little above. */
internal const val BOARD_TOP_DP = 4f

/** The front of a board, as deep as the whole board was before it had a top. */
internal const val BOARD_FRONT_DP = 15f

internal const val BOARD_DP = BOARD_TOP_DP + BOARD_FRONT_DP

/**
 * The soft shadow a board throws on the wall below it, as deep as before the wall: the rows
 * stand where they stood, only further apart by the top of the board.
 */
internal const val BOARD_SHADOW_DP = 9f

/** One tile of the wall is shown this wide, on the website in CSS pixels. */
internal const val WALL_TILE_DP = 320f

/** How much of the page's colour lies over the wall as a veil, so that its pattern stays quiet. */
internal fun wallVeil(dark: Boolean): Float = if (dark) 0.35f else 0.45f

/** The colour of the lamp above the middle of the wall. */
internal val LampColour = Color(0xFFFFD9A0)

/** How strongly the lamp shines where it is brightest, a little less on a dark wall. */
internal fun lampStrength(dark: Boolean): Float = if (dark) 0.08f else 0.10f

/** How far the light of the lamp reaches, in widths of the wall. */
private const val LAMP_REACH = 0.9f

/** The two painted walls. Each is decoded once for the whole app and kept: never per book, never per frame. */
internal object WallTiles {
    private val decoded = HashMap<Int, ImageBitmap>()

    /** Light themes have the light wall, dark ones the dark wall with its fireflies. */
    fun resourceFor(dark: Boolean): Int = if (dark) R.drawable.shelf_wall_dark else R.drawable.shelf_wall_light

    fun get(resources: Resources, dark: Boolean): ImageBitmap = synchronized(decoded) {
        decoded.getOrPut(resourceFor(dark)) { ImageBitmap.imageResource(resources, resourceFor(dark)) }
    }
}

/**
 * The darkest and the lightest point of each wall picture (tools/wallpaper/make_wall.py). What
 * is written on the wall is made readable against both (see [plateInk]); a test checks every
 * other point of the pictures.
 */
internal fun wallExtremes(dark: Boolean): List<Color> =
    if (dark) listOf(Color(1, 5, 0), Color(245, 230, 165)) else listOf(Color(108, 96, 70), Color(255, 255, 230))

/** What the shelves of a screen share, made once: the wall and the weave of cloth spines. */
@Stable
internal class BookcaseLook(val wall: Brush, val weave: Brush, val dark: Boolean)

@Composable
internal fun rememberBookcase(): BookcaseLook {
    val dark = LocalShelfColors.current.dark
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    return remember(dark, density, resources) {
        val tile = WallTiles.get(resources, dark)
        // From the top left corner of the area it covers.
        val wall = ImageShader(tile, TileMode.Repeated, TileMode.Repeated).apply {
            val scale = with(density) { WALL_TILE_DP.dp.toPx() } / tile.width
            setLocalMatrix(Matrix().apply { setScale(scale, scale) })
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
 * The painted wall behind the shelves of the library: one picture behind all of them, which
 * stays where it is while they scroll past, as a wallpaper does. A veil of the page's colour
 * keeps its pattern quiet, and one lamp above the middle lights it warmly.
 */
@Composable
internal fun ShelfWall(modifier: Modifier = Modifier) {
    val look = rememberBookcase()
    val page = MaterialTheme.colorScheme.background
    Spacer(
        modifier
            .testTag("wall")
            .drawWithCache {
                val veil = page.copy(alpha = wallVeil(look.dark))
                val lamp = Brush.radialGradient(
                    listOf(LampColour.copy(alpha = lampStrength(look.dark)), LampColour.copy(alpha = 0f)),
                    center = Offset(size.width / 2f, 0f),
                    radius = (LAMP_REACH * size.width).coerceAtLeast(1f),
                )
                onDrawBehind {
                    drawRect(look.wall)
                    drawRect(veil)
                    drawRect(lamp)
                }
            },
    )
}

/** Whether what is drawn stands in front of the painted wall, where words need a label of paper under them. */
val LocalOnWall = staticCompositionLocalOf { false }

/** How solid the paper of a label is: the page's colour, nearly all of it. */
internal const val PLATE_ALPHA = 0.88f

/** How far a label reaches beyond its words, across and up and down, and how round its corners are. */
private const val PLATE_ACROSS_DP = 10f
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
    val paper = MaterialTheme.colorScheme.background.copy(alpha = PLATE_ALPHA)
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
 * What lies under a label at its worst: the paper over the veiled wall, at its darkest and its
 * lightest point, in the lamplight and out of it. [overlay] is how much of [page] lies on top.
 */
internal fun groundsOnWall(page: Color, dark: Boolean, overlay: Float): List<Color> =
    wallExtremes(dark).flatMap { point ->
        listOf(0f, lampStrength(dark)).map { lamp ->
            mix(mix(mix(point, page, wallVeil(dark)), LampColour, lamp), page, overlay)
        }
    }

/** [under] with [over] laid on it, [amount] of it, as the screen mixes them. */
internal fun mix(under: Color, over: Color, amount: Float): Color = Color(
    red = under.red + (over.red - under.red) * amount,
    green = under.green + (over.green - under.green) * amount,
    blue = under.blue + (over.blue - under.blue) * amount,
)

/**
 * [ink] made readable on a label in front of the wall: moved towards [text] until it reaches
 * [ratio] on the label wherever it is. Quiet words stay as quiet as they can.
 */
internal fun plateInk(ink: Color, text: Color, page: Color, dark: Boolean, ratio: Float = 4.5f): Color {
    val grounds = groundsOnWall(page, dark, PLATE_ALPHA)
    var amount = 0f
    var colour = ink
    while (amount < 1f && grounds.minOf { contrast(colour, it) } < ratio) {
        amount = (amount + 0.05f).coerceAtMost(1f)
        colour = lerp(ink, text, amount)
    }
    return colour
}

/** The colour of quiet words: on a label in front of the wall as readable as they have to be. */
@Composable
internal fun quietInk(): Color {
    val scheme = MaterialTheme.colorScheme
    if (!LocalOnWall.current) return scheme.onSurfaceVariant
    val dark = LocalShelfColors.current.dark
    return remember(scheme, dark) { plateInk(scheme.onSurfaceVariant, scheme.onBackground, scheme.background, dark) }
}

/** The accent colour of words such as a button's, the same way. */
@Composable
internal fun accentInk(): Color {
    val scheme = MaterialTheme.colorScheme
    if (!LocalOnWall.current) return scheme.primary
    val dark = LocalShelfColors.current.dark
    return remember(scheme, dark) { plateInk(scheme.primary, scheme.onBackground, scheme.background, dark) }
}

/** The dark iron of the brackets, a little lighter on a dark wall so that it is still seen there. */
private fun ironOf(dark: Boolean) = if (dark) Color(0xFF4A443E) else Color(0xFF34302C)

/** A bracket under a board: this far in from either end of it, this wide and this high, in dp. */
internal const val BRACKET_IN_DP = 16f
internal const val BRACKET_WIDE_DP = 10f
internal const val BRACKET_HIGH_DP = 14f

/**
 * One shelf on the wall: a board on two small iron brackets, and what stands on it, [content].
 * [seed] gives the board its own grain, and its confetti at the New Year, which lies on the board
 * between what stands on it. The board throws a soft shadow on the wall below it; at Christmas
 * lights hang from its front edge, in front of everything.
 */
@Composable
internal fun WallShelf(seed: Int, modifier: Modifier = Modifier, spacing: Dp = 2.dp, content: @Composable RowScope.() -> Unit) {
    val wood = LocalShelfColors.current
    val phase = festivePhase()
    Box(
        modifier
            .fillMaxWidth()
            .testTag("wallShelf")
            .drawWithCache {
                val shelf = ShelfDrawing(seed, size.width, size.height - (BOARD_DP + BOARD_SHADOW_DP) * density, this, wood)
                onDrawBehind { shelf.draw(this) }
            },
    ) {
        // The board is drawn behind all of this: what comes before the row lies on it, below the books.
        val onBoard = Modifier.align(Alignment.BottomStart).padding(bottom = BOARD_SHADOW_DP.dp).fillMaxWidth().height(BOARD_DP.dp)
        if (phase == FestivePhase.NEW_YEAR) Confetti(seed, onBoard)
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = (BOARD_DP + BOARD_SHADOW_DP).dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.Bottom,
            content = content,
        )
        if (phase == FestivePhase.CHRISTMAS) FairyLights(top = BOARD_TOP_DP.dp, modifier = onBoard)
    }
}

/** A board on its brackets with nothing standing on it, for things that are placed on it from outside. */
@Composable
internal fun WallBoard(seed: Int, modifier: Modifier = Modifier) {
    val wood = LocalShelfColors.current
    val phase = festivePhase()
    Box(
        modifier
            .fillMaxWidth()
            .height((BOARD_DP + BOARD_SHADOW_DP).dp)
            .testTag("wallShelf")
            .drawWithCache {
                val shelf = ShelfDrawing(seed, size.width, 0f, this, wood)
                onDrawBehind { shelf.draw(this) }
            },
    ) {
        val onBoard = Modifier.fillMaxWidth().height(BOARD_DP.dp)
        if (phase == FestivePhase.NEW_YEAR) Confetti(seed, onBoard)
        if (phase == FestivePhase.CHRISTMAS) FairyLights(top = BOARD_TOP_DP.dp, modifier = onBoard)
    }
}

/** Everything of a shelf that is drawn behind what stands on it, worked out once for its size. */
private class ShelfDrawing(seed: Int, private val width: Float, private val boardTop: Float, density: Density, private val wood: ShelfColors) {
    private val px = density.density
    private val frontTop = boardTop + BOARD_TOP_DP * px
    private val boardBottom = boardTop + BOARD_DP * px
    private val grainDark = lerpDark(wood.woodDark, 0.25f)
    private val grain = linesOf(woodGrain(seed, width / px, BOARD_FRONT_DP))
    private val iron = ironOf(wood.dark)
    private val bracket = bracketPath()

    fun draw(scope: DrawScope) = with(scope) {
        if (width <= 0f) return@with
        // On the wall: the shadow of the board, the brackets, then the board on them.
        drawRect(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent), startY = boardBottom, endY = boardBottom + BOARD_SHADOW_DP * px),
            Offset(0f, boardBottom),
            Size(width, BOARD_SHADOW_DP * px),
        )
        val inset = BRACKET_IN_DP * px
        bracket(inset, mirrored = false)
        bracket(width - inset - BRACKET_WIDE_DP * px, mirrored = true)
        board()
    }

    /**
     * A bracket seen from the front: its arm under the board, its leg down the wall on the side
     * of the board's end, and a curved brace between them. Lit from the upper left, as all here.
     */
    private fun bracketPath() = Path().apply {
        val wide = BRACKET_WIDE_DP * px
        val high = BRACKET_HIGH_DP * px
        val bar = 2.4f * px
        // The arm and the leg, one piece of iron bent at the corner.
        addRoundRect(RoundRect(0f, 0f, wide, bar, CornerRadius(0.6f * px)))
        addRoundRect(RoundRect(0f, 0f, bar, high, CornerRadius(1.2f * px)))
        // The brace, from low on the leg up to the end of the arm.
        moveTo(bar, high * 0.72f)
        quadraticTo(bar + 0.8f * px, bar + 0.8f * px, wide - 0.8f * px, bar)
        lineTo(wide - 2.2f * px, bar)
        quadraticTo(bar + 0.4f * px, bar + 1.6f * px, bar, high * 0.55f)
        close()
    }

    private fun DrawScope.bracket(left: Float, mirrored: Boolean) {
        val wide = BRACKET_WIDE_DP * px
        translate(left, boardBottom) {
            scale(if (mirrored) -1f else 1f, 1f, pivot = Offset(wide / 2f, 0f)) {
                // Its shadow on the wall to the right, soft at the edge.
                val toRight = if (mirrored) -1f else 1f
                translate(toRight * 2.5f * px, 0f) { drawPath(bracket, Color.Black.copy(alpha = 0.10f)) }
                translate(toRight * 3.5f * px, 0f) { drawPath(bracket, Color.Black.copy(alpha = 0.08f)) }
                drawPath(bracket, iron)
            }
            // Lit on its left edge wherever it faces the light, and two screws in the leg.
            val bar = 2.4f * px
            val leg = if (mirrored) wide - bar else 0f
            drawRect(Color.White.copy(alpha = 0.18f), Offset(leg, 0f), Size(0.6f * px, BRACKET_HIGH_DP * px - 1.2f * px))
            drawRect(Color.White.copy(alpha = 0.14f), Offset(0f, 0f), Size(wide, 0.6f * px))
            listOf(5f, 10.5f).forEach { y ->
                drawCircle(Color.White.copy(alpha = 0.30f), radius = 0.55f * px, center = Offset(leg + bar / 2f, y * px))
            }
        }
    }

    private fun DrawScope.board() {
        val topFace = BOARD_TOP_DP * px
        val front = BOARD_FRONT_DP * px
        // The top face catches the light from above: lighter than the front, darkest at the back.
        drawRect(Brush.verticalGradient(listOf(wood.wood, wood.woodLight), startY = boardTop, endY = frontTop), Offset(0f, boardTop), Size(width, topFace))
        drawRect(Brush.verticalGradient(listOf(wood.wood, wood.woodDark), startY = frontTop, endY = boardBottom), Offset(0f, frontTop), Size(width, front))
        translate(0f, frontTop) {
            clipRect(0f, 0f, width, front) { drawGrain() }
        }
        // The rounded front edge, where the light runs along it.
        drawRect(Color.White.copy(alpha = 0.30f), Offset(0f, frontTop), Size(width, 1f * px))
        // And the lower edge, turning away from the light.
        val edge = 3f * px
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)), startY = boardBottom - edge, endY = boardBottom),
            Offset(0f, boardBottom - edge),
            Size(width, edge),
        )
    }

    /** Draws the grain along the front of the board, its lines made once with the shelf. */
    private fun DrawScope.drawGrain() {
        grain.lines.forEach { drawPath(it.path, it.colour, style = it.stroke) }
        grain.knots.forEach { centre ->
            drawOval(wood.woodDark.copy(alpha = 0.30f), Offset(centre.x - 3.6f * px, centre.y - 1.9f * px), Size(7.2f * px, 3.8f * px), style = Stroke(0.6f * px))
            drawOval(wood.woodDark.copy(alpha = 0.45f), Offset(centre.x - 1.7f * px, centre.y - 0.9f * px), Size(3.4f * px, 1.8f * px))
        }
    }

    /** The lines of [grain] in pixels, along the board. */
    private fun linesOf(grain: WoodGrain): GrainLines {
        fun at(along: Float, across: Float) = Offset(along * px, across * px)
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
        return GrainLines(lines, grain.knots.map { at(it.along, it.across) })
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
 * foot: below that is the board, where [contactShadow] is.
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
