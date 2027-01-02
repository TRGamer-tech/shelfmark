package ch.schmidtbit.shelfmark.ui.paper

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.wrap
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.ui.theme.WallFace
import kotlin.math.absoluteValue
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Papers, and what they lie on. A paper is a grey texture multiplied with its colour, light from the
// upper left over it, and three shadows under it. The shadows of all papers with the same corners are
// one picture, blurred once and stretched to the paper; a frame only puts finished pictures together,
// and a paper that scrolls is moved, not drawn again.

// ---- shadows ----

/** A soft shadow, [x] to the right and [y] down, blurred like a bell curve of [blur], [alpha] dark. */
@Immutable
data class Shade(val x: Float, val y: Float, val blur: Float, val alpha: Float)

/** What a thing throws on what is below it, in one colour. */
@Immutable
class Shades(internal val colour: Color, internal vararg val all: Shade) {
    /** How far they reach beyond the thing on each side, in dp. */
    internal val left = all.maxOf { 3 * it.blur - it.x }.coerceAtLeast(0f)
    internal val top = all.maxOf { 3 * it.blur - it.y }.coerceAtLeast(0f)
    internal val right = all.maxOf { 3 * it.blur + it.x }.coerceAtLeast(0f)
    internal val bottom = all.maxOf { 3 * it.blur + it.y }.coerceAtLeast(0f)

    companion object {
        /** Of a paper that lies on something. */
        val PAPER = Shades(Color(30, 15, 5), Shade(0f, 0.6f, 0.5f, 0.55f), Shade(1.5f, 3f, 3f, 0.34f), Shade(4f, 9f, 11f, 0.26f))

        /** Of a tab in the box of the card index, of the open one, and of the card that is pulled up: they all stand in front of the page. */
        val TAB = Shades(Color(20, 8, 2), Shade(0f, -1.5f, 1.5f, 0.38f), Shade(2f, -2f, 3f, 0.24f))
        val OPEN_TAB = Shades(Color(20, 8, 2), Shade(0f, -2f, 2f, 0.42f), Shade(0f, -5f, 6f, 0.28f))
        val PULLED = Shades(Color(20, 8, 2), Shade(0f, -2f, 2.5f, 0.45f), Shade(0f, -8f, 11f, 0.35f))
    }
}

/** How round the corners of a paper are at its upper and at its lower edge, in dp. */
@Immutable
data class Corners(val top: Float, val bottom: Float) {
    constructor(all: Float) : this(all, all)
}

/** The outline of a paper [w] by [h] with these [corners], all in the same measure. */
private fun outline(path: Path, w: Float, h: Float, corners: Corners, measure: Float) {
    val top = corners.top * measure
    val bottom = corners.bottom * measure
    path.addRoundRect(RectF(0f, 0f, w, h), floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom), Path.Direction.CW)
}

/**
 * The shadows of a paper as one picture that is stretched in its middle. A small paper throws a thinner
 * shadow than a large one, so one that is smaller than the blur reaches gets a picture of its own size.
 */
internal class ShadowPicture(val shades: Shades, corners: Corners, w: Float, h: Float, private val density: Float) {
    /** From the edges of the paper to where its shadow is the same all along, in dp. */
    private val fromLeft = maxOf(shades.right, corners.top, corners.bottom)
    private val fromRight = maxOf(shades.left, corners.top, corners.bottom)
    private val fromTop = maxOf(shades.bottom, corners.top)
    private val fromBottom = maxOf(shades.top, corners.bottom)
    private val wide = minOf(w, ceil(fromLeft + fromRight) + 2f)
    private val high = minOf(h, ceil(fromTop + fromBottom) + 2f)

    val picture: Bitmap = Bitmap.createBitmap(
        ceil((shades.left + wide + shades.right) * density).toInt().coerceAtLeast(1), ceil((shades.top + high + shades.bottom) * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888,
    )

    init {
        val canvas = Canvas(picture)
        val shape = Path().also { outline(it, wide * density, high * density, corners, density) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        shades.all.forEach { shade ->
            paint.color = shades.colour.copy(alpha = shade.alpha).toArgb()
            // Android counts a blur by its radius and makes a bell curve of 0.577 of it and a half.
            val radius = (shade.blur * density - 0.5f) / 0.57735f
            paint.maskFilter = if (radius > 0f) BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL) else null
            canvas.save()
            canvas.translate((shades.left + shade.x) * density, (shades.top + shade.y) * density)
            canvas.drawPath(shape, paint)
            canvas.restore()
        }
    }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val from = Rect()
    private val to = RectF()

    /** Draws it around a paper [w] by [h] pixels whose corner is at 0, 0. What the paper covers is left out. */
    fun draw(canvas: Canvas, w: Float, h: Float) {
        val left = shades.left * density
        val top = shades.top * density
        // Where the four corners end, in the picture and on the screen. A paper that has a picture of its own is not stretched.
        val stretchedX = w > wide * density + 1f
        val stretchedY = h > high * density + 1f
        val srcX = if (stretchedX) floatArrayOf(0f, left + fromLeft * density, left + (wide - fromRight) * density, picture.width.toFloat()) else floatArrayOf(0f, picture.width.toFloat())
        val srcY = if (stretchedY) floatArrayOf(0f, top + fromTop * density, top + (high - fromBottom) * density, picture.height.toFloat()) else floatArrayOf(0f, picture.height.toFloat())
        val dstX = if (stretchedX) floatArrayOf(-left, fromLeft * density, w - fromRight * density, w + picture.width - srcX[2] - fromRight * density) else floatArrayOf(-left, picture.width - left)
        val dstY = if (stretchedY) floatArrayOf(-top, fromTop * density, h - fromBottom * density, h + picture.height - srcY[2] - fromBottom * density) else floatArrayOf(-top, picture.height - top)
        for (row in 0 until srcY.size - 1) for (column in 0 until srcX.size - 1) {
            if (stretchedX && stretchedY && row == 1 && column == 1) continue
            from.set(srcX[column].roundToInt(), srcY[row].roundToInt(), srcX[column + 1].roundToInt(), srcY[row + 1].roundToInt())
            to.set(dstX[column], dstY[row], dstX[column + 1], dstY[row + 1])
            canvas.drawBitmap(picture, from, to, paint)
        }
    }

    companion object {
        private const val KEEP_BYTES = 6 * 1024 * 1024

        private data class Key(val shades: Shades, val corners: Corners, val w: Int, val h: Int, val density: Float)

        private val kept = object : LruCache<Key, ShadowPicture>(KEEP_BYTES) {
            override fun sizeOf(key: Key, value: ShadowPicture) = value.picture.allocationByteCount
        }

        /** The shadows of a paper [w] by [h] dp. All that are large enough share one picture. */
        fun of(shades: Shades, corners: Corners, w: Float, h: Float, density: Float): ShadowPicture {
            val key = Key(shades, corners, w.roundToInt().coerceAtMost(LARGE), h.roundToInt().coerceAtMost(LARGE), density)
            return kept[key] ?: ShadowPicture(shades, corners, if (key.w == LARGE) w else key.w.toFloat(), if (key.h == LARGE) h else key.h.toFloat(), density).also { kept.put(key, it) }
        }

        /** Lets them go. What is on the screen has its own by itself. */
        fun forget() = kept.evictAll()

        /** From this size on the shadows of a paper only get longer. */
        private const val LARGE = 90
    }
}

// ---- paper ----

/** The grey pictures of paper are a little darker than white on average. This much lighter they give a paper the colour it is said to have. */
private const val TEXTURE_LIGHT = 1.037f

/** What is counted for the tests: how often a paper was drawn since the app began. */
internal object PaperStats {
    @Volatile var drawn = 0
}

/** A paper cut out with scissors: a little askew, no point further than 3.5 from where it belongs, always the same for the same [id]. */
@Immutable
data class Cut(val id: Int) {
    constructor(id: String) : this(id.hashCode())

    /** The corners of a paper [w] by [h] dp from the upper left one around, and every point along its edges. */
    internal fun points(w: Float, h: Float): Pair<List<Offset>, List<Offset>> {
        val chance = Chance(id)
        fun off(by: Float) = (chance.next() - 0.5f) * by
        // How far each corner is cut off, downwards or upwards at the ends of the upper and the lower edge, sidewards at those of the others.
        val a = off(3f) + 2f
        val b = off(3f) + 2f
        val c = off(3f) + 2f
        val d = off(3f) + 2f
        val corners = listOf(Offset(d, a), Offset(w - c, b), Offset(w - a, h - d), Offset(b, h - b))
        val points = ArrayList<Offset>(24)
        // From corner to corner the hand shakes a little.
        fun edge(steps: Int, from: Offset, to: Offset, shake: Float, upright: Boolean) {
            for (i in 0 until steps) {
                val t = i / steps.toFloat()
                val by = if (i == 0) 0f else off(shake)
                points += Offset(from.x + (to.x - from.x) * t + if (upright) by else 0f, from.y + (to.y - from.y) * t + if (upright) 0f else by)
            }
        }
        edge(5, corners[0], corners[1], 0.7f, upright = false)
        edge(6, corners[1], corners[2], 0.6f, upright = true)
        edge(5, corners[2], corners[3], 0.7f, upright = false)
        edge(6, corners[3], corners[0], 0.6f, upright = true)
        return corners to points
    }
}

/**
 * Draws a sheet of [kind] behind what is here, as large as it is, with its shadows around it: they reach beyond it, so
 * nothing may clip it. [colour] is what the texture is multiplied with where it is not the usual one, [light] false for
 * a paper that has its light from somewhere else. The light falls on what is written as well, unless it is not [over] it.
 */
@Composable
fun Modifier.paper(
    kind: Paper = Paper.WHITE,
    corners: Corners = Corners(kind.corner.value),
    colour: Color = Color.Unspecified,
    shades: Shades? = Shades.PAPER,
    cut: Cut? = null,
    light: Boolean = true,
    over: Boolean = true,
): Modifier {
    val density = LocalDensity.current.density
    val fibres = rememberFibres(kind, if (colour == Color.Unspecified) kind.colour(byNight()) else colour, density)
    return drawWithCache {
        val w = size.width
        val h = size.height
        val shape = Path()
        // The shadows of a paper that is cut askew are pulled into its shape.
        val pulled = cut?.let {
            val (corner, edge) = it.points(w / density, h / density)
            edge.forEachIndexed { i, p -> if (i == 0) shape.moveTo(p.x * density, p.y * density) else shape.lineTo(p.x * density, p.y * density) }
            shape.close()
            Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, FloatArray(8) { i -> (if (i % 2 == 0) corner[i / 2].x else corner[i / 2].y) * density }, 0, 4) }
        }
        if (cut == null) outline(shape, w, h, corners, density)
        val shadow = if (shades == null || w <= 0f || h <= 0f) null else ShadowPicture.of(shades, if (cut == null) corners else Corners(0f), w / density, h / density, density)
        val glow = if (light) Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = lightOver(w, h) } else null
        onDrawWithContent {
            PaperStats.drawn++
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                if (shadow != null) {
                    val saved = canvas.save()
                    if (pulled != null) canvas.concat(pulled)
                    shadow.draw(canvas, w, h)
                    canvas.restoreToCount(saved)
                }
                canvas.drawPath(shape, fibres)
                if (glow != null && !over) canvas.drawPath(shape, glow)
            }
            drawContent()
            if (glow != null && over) drawIntoCanvas { it.nativeCanvas.drawPath(shape, glow) }
        }
    }
}

/** The texture of a paper of this [kind] in its colour. */
@Composable
private fun rememberFibres(kind: Paper, stained: Color, density: Float): Paint {
    val resources = LocalContext.current.resources
    return remember(resources, density, kind, stained) {
        val tile = Pieces.get(resources, kind.texture, density)
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(PAPER_WIDE * density / tile.width, PAPER_WIDE * density / tile.width) }) }
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(stained.red * TEXTURE_LIGHT, stained.green * TEXTURE_LIGHT, stained.blue * TEXTURE_LIGHT, 1f) })
        }
    }
}

/** So far beyond a line of a long sheet its neighbours are assumed to go on, in dp: further than any shadow reaches. */
private const val SHEET_GOES_ON = 60f

/**
 * One line of a sheet that may be longer than the screen: what is here lies on its part of the sheet. The [first] one has the upper edge of the sheet and
 * the [last] one the lower, between them it goes on above and below. [from] says how much of the sheet is above this line, in dp, so that its
 * fibres go on from line to line. A list of any length lies on one paper this way and is as lazy as before.
 */
@Composable
fun Modifier.onSheet(from: Float, first: Boolean = false, last: Boolean = false, kind: Paper = Paper.WHITE): Modifier {
    val density = LocalDensity.current.density
    val fibres = rememberFibres(kind, kind.colour(byNight()), density)
    return drawWithCache {
        val w = size.width
        val h = size.height
        val beyond = SHEET_GOES_ON * density
        val top = if (first) 0f else -beyond
        val high = (if (last) h else h + beyond) - top
        val shadow = if (w <= 0f || h <= 0f) null else ShadowPicture.of(Shades.PAPER, Corners(kind.corner.value), w / density, high / density, density)
        // Light from the left, the same on every line, so that it does not begin anew with each.
        val glow = Paint().apply {
            shader = LinearGradient(
                0f, 0f, w, 0f, intArrayOf(Color.White.copy(alpha = 0.16f).toArgb(), Color.White.copy(alpha = 0f).toArgb(), Color(80, 50, 20).copy(alpha = 0f).toArgb(), Color(80, 50, 20).copy(alpha = 0.07f).toArgb()),
                floatArrayOf(0f, 0.3f, 0.66f, 1f), Shader.TileMode.CLAMP,
            )
        }
        onDrawBehind {
            PaperStats.drawn++
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                if (shadow != null) {
                    val saved = canvas.save()
                    canvas.clipRect(-beyond, if (first) -beyond else 0f, w + beyond, if (last) h + beyond else h)
                    canvas.translate(0f, top)
                    shadow.draw(canvas, w, high)
                    canvas.restoreToCount(saved)
                }
                val above = from * density
                canvas.translate(0f, -above)
                canvas.drawRect(0f, above, w, above + h, fibres)
                canvas.translate(0f, above)
                canvas.drawRect(0f, 0f, w, h, glow)
            }
        }
    }
}

/** Light from the upper left on a paper [w] by [h] pixels, and a little shade in the corner across. */
private fun lightOver(w: Float, h: Float): Shader {
    val reach = (w + h) / 4f
    return LinearGradient(
        w / 2f - reach, h / 2f - reach, w / 2f + reach, h / 2f + reach,
        intArrayOf(Color.White.copy(alpha = 0.28f).toArgb(), Color.White.copy(alpha = 0f).toArgb(), Color(80, 50, 20).copy(alpha = 0f).toArgb(), Color(80, 50, 20).copy(alpha = 0.10f).toArgb()),
        floatArrayOf(0f, 0.26f, 0.66f, 1f), Shader.TileMode.CLAMP,
    )
}

/** By how much a paper that lies about is turned, in degrees: up to one, always the same for the same [id]. */
fun tiltOf(id: Int): Float = (id.toLong().absoluteValue % 21 - 10) / 10f * 0.9f

fun tiltOf(id: String): Float = tiltOf(id.hashCode())

// ---- tacks ----

/** How a paper is held. */
enum class Tacked {
    NOT,

    /** One in the middle of its upper edge. */
    MIDDLE,

    /** Two, in its upper corners. */
    CORNERS,
}

/** A tack counts as 15 wide with its light, which makes it this much smaller than its piece. */
private const val TACK_SCALE = 0.94f

/** Where the middle of its head is on the piece, in dp. */
private const val TACK_X = 12f
private const val TACK_Y = 11f

/** A tack of brass. What is measured is its head, 13 across. Its shadow goes beyond that. */
@Composable
fun Tack(modifier: Modifier = Modifier, scale: Float = TACK_SCALE) {
    Box(
        modifier.layout { measurable, _ ->
            val head = (TACK_HEAD * scale).dp.roundToPx()
            val piece = measurable.measure(Constraints())
            layout(head, head) { piece.place((head / 2f - TACK_X * scale * density).roundToInt(), (head / 2f - TACK_Y * scale * density).roundToInt()) }
        },
    ) { Piece("tack", scale = scale) }
}

private const val TACK_HEAD = 14f

// ---- slips ----

/**
 * A slip of paper with [content] on it, in the colours of ink. It is as large as what is on it, with [padding] around.
 * [tilt] turns it by so many degrees (see [tiltOf]), [corner] says how round it is, [tack] what holds it, [cut] that it was cut out with
 * scissors, [colour] that it is dyed. What reaches over its edge is only cut off when it [clips]. The light on it makes what is written at its upper left a
 * little paler, as on a photograph; on a paper with much to read it only falls on the paper itself ([toRead]).
 *
 * It is a layer of its own: while it scrolls it is moved, and nothing of it is drawn again.
 */
@Composable
fun Slip(
    modifier: Modifier = Modifier,
    kind: Paper = Paper.WHITE,
    tilt: Float = 0f,
    corner: Dp = kind.corner,
    tack: Tacked = Tacked.NOT,
    cut: Cut? = null,
    colour: Color = Color.Unspecified,
    padding: PaddingValues = PaddingValues(0.dp),
    clips: Boolean = false,
    toRead: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    PaperTheme(kind) {
        Box(modifier.graphicsLayer { rotationZ = tilt }, propagateMinConstraints = true) {
            Box(Modifier.paper(kind, Corners(corner.value), colour, cut = cut, over = !toRead).then(if (clips) Modifier.clip(RoundedCornerShape(corner)) else Modifier).padding(padding), contentAlignment = contentAlignment, content = content)
            // The tacks lie over the paper and the light on it, and take no room there.
            if (tack != Tacked.NOT) Box(Modifier.matchParentSize()) {
                if (tack == Tacked.MIDDLE) Tack(Modifier.align(Alignment.TopCenter).offset(y = (-3).dp))
                else {
                    Tack(Modifier.align(Alignment.TopStart).offset(8.dp, 7.dp))
                    Tack(Modifier.align(Alignment.TopEnd).offset((-8).dp, 8.dp))
                }
            }
        }
    }
}

/** From the edge of the screen to a slip of a page, between two of them, and from the edge of a slip to what is on it. */
internal val PAGE_SIDE = 14.dp
internal val PAGE_BETWEEN = 14.dp
internal val SLIP_INSIDE = 18.dp

/**
 * What was a titled card: a white slip that lies straight on the desk, as wide as the page, with a small heading over
 * its [content]. A column of them has 14 between two.
 */
@Composable
fun SlipSection(
    title: String?,
    modifier: Modifier = Modifier,
    kind: Paper = Paper.WHITE,
    tack: Tacked = Tacked.NOT,
    content: @Composable ColumnScope.() -> Unit,
) {
    Slip(modifier.padding(horizontal = PAGE_SIDE, vertical = PAGE_BETWEEN / 2).fillMaxWidth(), kind, tack = tack, padding = PaddingValues(SLIP_INSIDE), toRead = true) {
        Column(Modifier.fillMaxWidth()) {
            if (title != null) SmallHeading(title, Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

/**
 * The first slip of a page without a picture of its own: it carries the [title] of the page, printed in green, far
 * enough to the right that the ribbon hangs beside it.
 */
@Composable
fun TitleSlip(title: String, modifier: Modifier = Modifier, kind: Paper = Paper.WHITE, content: @Composable ColumnScope.() -> Unit = {}) {
    val scene = LocalSceneScroll.current
    Slip(modifier.onPlaced { scene?.titled(it) }.padding(horizontal = PAGE_SIDE, vertical = PAGE_BETWEEN / 2).fillMaxWidth(), kind, padding = PaddingValues(SLIP_INSIDE), toRead = true) {
        Column(Modifier.fillMaxWidth()) {
            PageTitle(title, Modifier.padding(start = 62.dp - PAGE_SIDE - SLIP_INSIDE, bottom = 10.dp))
            content()
        }
    }
}

// ---- what they lie on ----

/** How far a page has been scrolled. The desk and the wall read it while they are placed: they are moved with the papers, not drawn again. */
@Stable
class SceneScroll {
    /** In pixels, from the top. */
    var at by mutableFloatStateOf(0f)

    /** How far the page is from its beginning, as far as fingers have moved it. */
    private var past by mutableFloatStateOf(0f)

    /** For a page that is not only scrolled by fingers: it knows itself how far it is from its beginning, in pixels. */
    var from by mutableStateOf<(() -> Float)?>(null)

    /** How much of the page has gone under the status bar: nothing at rest, at its beginning. */
    val gone: Float get() = from?.invoke() ?: past

    /** The page itself, by which it is measured where something lies on it. */
    internal var page: LayoutCoordinates? = null

    /** How far from the left edge of the page the slip with its title begins, in pixels: on a wide screen the papers stand in the middle. The ribbon hangs there. */
    internal var titleAt by mutableIntStateOf(0)
        private set

    internal fun titled(slip: LayoutCoordinates) {
        titleAt = page?.takeIf { it.isAttached }?.localPositionOf(slip, Offset.Zero)?.x?.roundToInt() ?: 0
    }

    /** Around everything that scrolls, it hears of every bit that did. */
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            at -= consumed.y
            // Pulled down further than it goes, it is at its beginning, whatever moved it before.
            past = if (available.y > 0f) 0f else (past - consumed.y).coerceAtLeast(0f)
            return Offset.Zero
        }
    }
}

/** The scroll of the page that is composed, for what stands on it. */
val LocalSceneScroll = compositionLocalOf<SceneScroll?> { null }

/** Tells the page how far this [list] is from its beginning, also when something else than a finger scrolls it. */
@Composable
fun FollowsList(list: LazyListState) {
    val scene = LocalSceneScroll.current ?: return
    DisposableEffect(scene, list) {
        val from = { if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat() }
        scene.from = from
        onDispose { if (scene.from === from) scene.from = null }
    }
}

@Composable
fun rememberSceneScroll(): SceneScroll = remember { SceneScroll() }

/** The tile of the desk begins this far to the left of the screen, so that its joints are where the pictures have them. */
private const val DESK_LEFT = -35f

/** The wood of the desk is a little quieter than it was rendered: how strong its colours are, and how light it is. */
private const val DESK_COLOUR_DAY = 0.86f
private const val DESK_COLOUR_NIGHT = 0.82f
private const val DESK_LIGHT_NIGHT = 0.92f

/** The top of the desk the papers lie on. It moves with them, by what was [scrolled], and goes on in every direction. */
@Composable
fun Desk(modifier: Modifier = Modifier, scrolled: () -> Float = { 0f }) {
    val resources = LocalContext.current.resources
    val night = byNight()
    val density = LocalDensity.current.density
    val desk = remember(resources, night, density) {
        val quieter = ColorMatrix().apply {
            setSaturation(if (night) DESK_COLOUR_NIGHT else DESK_COLOUR_DAY)
            if (night) postConcat(ColorMatrix().apply { setScale(DESK_LIGHT_NIGHT, DESK_LIGHT_NIGHT, DESK_LIGHT_NIGHT, 1f) })
        }
        PieceDrawing(resources, "desk", night, Color.Unspecified, density, ColorMatrixColorFilter(quieter))
    }
    Scene(modifier, Parts.getValue("desk").height * density, scrolled) {
        drawWithCache { onDrawBehind { drawIntoCanvas { desk.draw(it.nativeCanvas, size.width, size.height, along = DESK_LEFT * density) } } }
    }
}

/** The wall the reader chose, plain and close: it stands right behind the furniture and moves with it, by what was [scrolled]. */
@Composable
fun PlainWall(modifier: Modifier = Modifier, wall: WallFace = LocalWall.current, scrolled: () -> Float = { 0f }) {
    val density = LocalDensity.current.density
    val paint = rememberWallPaint(wall, density)
    Scene(modifier, wall.tile * density, scrolled) { drawWithCache { onDrawBehind { drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) } } } }
}

/**
 * The picture of a wall is read away from the main thread, unless it is there already, as it is for who comes from another
 * page. Until then it is the wall before it, or its plain colour.
 */
@Composable
private fun rememberWallPaint(wall: WallFace, density: Float): Paint {
    val resources = LocalContext.current.resources
    fun paint(): Paint {
        val picture = WallTiles.get(resources, wall.picture).asAndroidBitmap()
        return Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(picture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(wall.tile * density / picture.width, wall.tile * density / picture.width) }) }
        }
    }
    var painted by remember { mutableStateOf<Pair<Any, Paint>?>(null) }
    val asked: Any = Triple(resources, wall, density)
    val known = remember(asked) { if (wall.picture in WallTiles.kept) paint() else null }
    LaunchedEffect(asked) {
        ShelfStats.working.incrementAndGet()
        try {
            painted = asked to (known ?: withContext(Dispatchers.Default) { paint() })
        } finally {
            ShelfStats.working.decrementAndGet()
        }
    }
    return known ?: painted?.second ?: remember(wall) { Paint().apply { color = wall.plain.toArgb() } }
}

/** Something that repeats every [tile] pixels downwards, drawn once a tile higher than the place it is seen in and then only moved. */
@Composable
private fun Scene(modifier: Modifier, tile: Float, scrolled: () -> Float, draw: Modifier.() -> Modifier) {
    Box(modifier.clipToBounds()) {
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + ceil(tile).toInt()))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeWithLayer(0, 0) { translationY = -wrap(scrolled(), tile) } }
                }
                .draw(),
        )
    }
}
