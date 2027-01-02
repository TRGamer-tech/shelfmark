package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Looper
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.theme.WallFace
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// The workshop of the light: how the light of a candle, a lamp or a burst falls on every point of a
// compartment, on its wall, its wood and its books, against the relief of what they are made of
// (scene.js in tools/render/reference puts the same together as one still picture). A normal map
// says for every point of a material which way it faces and how much it shines, so a flame finds the
// weave of the cloth, the creases of the leather, the pores of the wood and the embossed leaves.
// All of it happens away from the main thread, once for a shelf and its lights, and the pictures
// are kept in the flat measures of each surface: scrolling only puts them in perspective. A frame
// never comes in here.

// ---- the relief of the materials ----

/** The normal maps, each with how many of its pixels make a dp: red and green the lean to the right and down, blue the shine. */
internal enum class Relief(@param:DrawableRes val picture: Int, val fine: Float) {
    BOARDS(R.drawable.shelf_timber_boards_normal, 1.5f),
    FACES(R.drawable.shelf_timber_faces_normal, 1.5f),
    PANELS(R.drawable.shelf_timber_panels_normal, 1.5f),
    CLOTH(R.drawable.shelf_spine_cloth_normal, 4f),
    LEATHER(R.drawable.shelf_spine_leather_normal, 6.4f),
    PAPER(R.drawable.shelf_spine_paper_normal, 4f),
}

internal class ReliefMap(val width: Int, val height: Int, val points: IntArray)

/** The maps, read once when the first light needs them: three megabytes, and one more for the wall, of which only the one that hangs is kept. */
internal object ReliefMaps {
    private val read = HashMap<Int, ReliefMap>()
    private var wall = 0

    fun get(resources: Resources, relief: Relief): ReliefMap = read(resources, relief.picture)

    fun ofWall(resources: Resources, @DrawableRes picture: Int): ReliefMap = synchronized(read) {
        if (wall != picture) read.remove(wall)
        wall = picture
        read(resources, picture)
    }

    /** Lets them go. The next light reads them again, away from the main thread as ever. */
    fun letGo() = synchronized(read) {
        read.clear()
        wall = 0
    }

    private fun read(resources: Resources, @DrawableRes picture: Int): ReliefMap = synchronized(read) {
        read.getOrPut(picture) {
            val map = BitmapFactory.decodeResource(resources, picture, BitmapFactory.Options().apply { inScaled = false })
            val points = IntArray(map.width * map.height)
            map.getPixels(points, 0, map.width, 0, 0, map.width, map.height)
            ReliefMap(map.width, map.height, points).also { map.recycle() }
        }
    }
}

/** What a byte of red or green says of the lean, from -1 to 1. */
private val LeanOf = FloatArray(256) { it / 127.5f - 1f }

// ---- one surface ----

private val RIGHT = floatArrayOf(1f, 0f, 0f)
private val LEFT = floatArrayOf(-1f, 0f, 0f)
private val DOWN = floatArrayOf(0f, 1f, 0f)
private val UP = floatArrayOf(0f, -1f, 0f)
private val NEAR = floatArrayOf(0f, 0f, 1f)
private val AWAY = floatArrayOf(0f, 0f, -1f)

/**
 * A surface that light falls on: [w] by [h] dp, seen as [across] by [down] points. Its corner is at
 * [origin], [u] and [v] are its directions and [n] the way it faces, each x, y and z.
 */
private abstract class Surface(
    val w: Float, val h: Float, val across: Int, val down: Int,
    val origin: FloatArray, val u: FloatArray, val v: FloatArray, val n: FloatArray,
    /** The angle over which a round back turns from one edge to the other. */
    val bend: Float = 0f,
) {
    /** The lean to the right and down and the shine at ([a], [b]) dp from the corner. */
    abstract fun relief(a: Float, b: Float, out: FloatArray)
}

/** Puts the point of [map] at ([x], [y]) into [out]. */
private fun read(map: ReliefMap, x: Int, y: Int, out: FloatArray) {
    val p = map.points[y * map.width + x]
    out[0] = LeanOf[(p shr 16) and 0xff]
    out[1] = LeanOf[(p shr 8) and 0xff]
    out[2] = (p and 0xff) / 255f
}

/** How far away, squared, a light still shows at all. */
private fun reachOf(light: LightSource): Float = (((light.k * 560f).toDouble().pow(2.0 / 3.0) - 1.0).coerceAtLeast(0.0) * light.far * light.far).toFloat()

/**
 * Works out what [lights] do to [surface]: a picture of [gain], ready to be laid over it, or null
 * when none of it can be seen. [mask] says for each light how much of it arrives at each point.
 */
private fun shade(surface: Surface, order: LightOrder, lights: List<LightSource> = order.lights, mask: (LightSource) -> FloatArray? = { null }): IntArray? {
    if (lights.isEmpty()) return null
    val across = surface.across
    val down = surface.down
    val red = FloatArray(across * down)
    val green = FloatArray(across * down)
    val blue = FloatArray(across * down)
    val lean = FloatArray(3)
    val back = FloatArray(2)
    val o = surface.origin
    val u = surface.u
    val v = surface.v
    val bent = surface.bend != 0f
    val eye = order.eye
    val glints = order.glints
    var most = 0f
    for (light in lights) {
        val arrives = mask(light)
        val reach = reachOf(light)
        for (j in 0 until down) {
            val b = (j + 0.5f) / down * surface.h
            for (i in 0 until across) {
                val at = j * across + i
                val share = if (arrives == null) 1f else arrives[at]
                if (share < 0.004f) continue
                val a = (i + 0.5f) / across * surface.w
                var ux = u[0]
                var uy = u[1]
                var uz = u[2]
                var nx = surface.n[0]
                var ny = surface.n[1]
                var nz = surface.n[2]
                var behind = 0f
                if (bent) {
                    val turn = (a / surface.w - 0.5f) * surface.bend
                    val c = cos(turn)
                    val s = sin(turn)
                    ux = c
                    uy = 0f
                    uz = -s
                    nx = s
                    ny = 0f
                    nz = c
                    behind = -(1f - c) * surface.w * 0.5f
                }
                val x = o[0] + a * u[0] + b * v[0]
                val y = o[1] + a * u[1] + b * v[1]
                val z = o[2] + a * u[2] + b * v[2] + behind
                val dx = light.x - x
                val dy = light.y - y
                val dz = light.z - z
                if (dx * dx + dy * dy + dz * dz > reach) continue
                surface.relief(a, b, lean)
                val tx = lean[0]
                val ty = lean[1]
                val tz = sqrt(max(0f, 1f - tx * tx - ty * ty))
                lightAt(
                    x, y, z,
                    tx * ux + ty * v[0] + tz * nx, tx * uy + ty * v[1] + tz * ny, tx * uz + ty * v[2] + tz * nz,
                    if (glints) lean[2] else 0f, light, eye, back,
                )
                val k = (back[0] + back[1]) * light.k * share
                if (k > most) most = k
                red[at] += light.colour.r * k
                green[at] += light.colour.g * k
                blue[at] += light.colour.b * k
            }
        }
    }
    if (most < 0.004f) return null
    return IntArray(across * down) { i ->
        (0xff shl 24) or ((gain(red[i]) * 255f + 0.5f).toInt() shl 16) or ((gain(green[i]) * 255f + 0.5f).toInt() shl 8) or (gain(blue[i]) * 255f + 0.5f).toInt()
    }
}

/** What [lights] do to something small that faces ([nx], [ny], [nz]) at ([x], [y], [z]): one colour for all of it. */
private fun shadeSmall(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, order: LightOrder, lights: List<LightSource>): Int {
    var r = 0f
    var g = 0f
    var b = 0f
    val back = FloatArray(2)
    for (light in lights) {
        lightAt(x, y, z, nx, ny, nz, 0.2f, light, order.eye, back)
        val k = (back[0] + back[1]) * light.k
        r += light.colour.r * k
        g += light.colour.g * k
        b += light.colour.b * k
    }
    return Color(gain(r), gain(g), gain(b)).toArgb()
}

// ---- where light arrives ----

/** Fills [polygons], each by its strength, added up, on a sheet of [across] by [down] points that is [w] by [h] dp. */
private fun fill(across: Int, down: Int, w: Float, h: Float, polygons: List<Pair<List<Offset>, Float>>): FloatArray {
    val sheet = Bitmap.createBitmap(across, down, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.scale(across / w, down / h)
    val paint = Paint().apply {
        isAntiAlias = true
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    for ((points, strength) in polygons) {
        paint.color = Color.White.copy(alpha = strength).toArgb()
        canvas.drawPath(outlineOf(points), paint)
    }
    val pixels = IntArray(across * down).also { sheet.getPixels(it, 0, across, 0, 0, across, down) }
    sheet.recycle()
    return FloatArray(pixels.size) { (pixels[it] ushr 24) / 255f }
}

private fun outlineOf(points: List<Offset>) = Path().apply {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    close()
}

/** Softens [values] by about [rx] points across and [ry] down: two passes of a sliding mean each way, close to a bell curve. */
internal fun soften(values: FloatArray, across: Int, down: Int, rx: Float, ry: Float) {
    fun slide(count: Int, length: Int, step: Int, stride: Int, radius: Int) {
        if (radius < 1) return
        val line = FloatArray(length)
        for (n in 0 until count) {
            val start = n * stride
            for (i in 0 until length) line[i] = values[start + i * step]
            var sum = 0f
            for (i in -radius..radius) sum += line[i.coerceIn(0, length - 1)]
            for (i in 0 until length) {
                values[start + i * step] = sum / (2 * radius + 1)
                sum += line[(i + radius + 1).coerceAtMost(length - 1)] - line[(i - radius).coerceAtLeast(0)]
            }
        }
    }
    // Two means of radius r spread as a bell curve of about 0.82 r does.
    repeat(2) {
        slide(down, across, 1, across, (rx * 1.22f).roundToInt())
        slide(across, down, across, 1, (ry * 1.22f).roundToInt())
    }
}

/** The things in the row of [order] that [light] has to go around. */
private fun beside(order: LightOrder, light: LightSource) = order.row?.items.orEmpty().filterIndexed { i, item -> i != light.at && item.blocks }

/** How much of [light] gets to each point of the wall, [across] by [down]: only what it sees between and over the things beside it. */
private fun onWall(order: LightOrder, light: LightSource, across: Int, down: Int): FloatArray? {
    when (light.kind) {
        LightKind.FIRE -> return null
        // The books keep most of what comes back from the room.
        LightKind.BOUNCE -> return FloatArray(across * down) { 0.2f }
        LightKind.BULB -> return FloatArray(across * down)
        else -> Unit
    }
    val left = BOARD_INSET_DP
    // A flame is not a point: it sees from three places side by side, which softens the edge.
    val wedges = listOf(-3f to 0.30f, 0f to 0.40f, 3f to 0.30f).map { (aside, share) ->
        sees(Offset(light.x + aside, light.y), beside(order, light), left, order.width - left, 0f, order.floor).map { Offset(it.x - left, it.y) } to share
    }
    val mask = fill(across, down, order.wide, order.floor, wedges)
    val fine = across / order.wide
    soften(mask, across, down, 3f * fine, 3f * fine)
    if (light.kind == LightKind.SHADED) {
        // The shade cuts the light into a cone up and a cone down.
        val x = light.x - left
        val cones = fill(
            across, down, order.wide, order.floor,
            listOf(
                listOf(
                    Offset(x - 13f, light.y - 28f), Offset(x - 120f, 0f), Offset(x + 120f, 0f), Offset(x + 13f, light.y - 28f),
                    Offset(x + 24f, light.y + 12f), Offset(x + 90f, order.floor), Offset(x - 90f, order.floor), Offset(x - 24f, light.y + 12f),
                ) to 1f,
            ),
        )
        soften(cones, across, down, 13f * fine, 13f * fine)
        for (i in mask.indices) mask[i] *= cones[i]
    }
    return mask
}

/** How much of [light] gets to each point of the floor, seen from above: the books throw shadows, the ornaments lighter ones. */
private fun onFloor(order: LightOrder, light: LightSource, across: Int, deep: Int): FloatArray? {
    if (light.kind == LightKind.BULB) return null
    val sheet = Bitmap.createBitmap(across, deep, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(if (light.kind == LightKind.BOUNCE) 0xff555555.toInt() else -1)
    canvas.scale(across / order.wide, deep / CASE_DEPTH)
    val paint = Paint().apply { isAntiAlias = true }
    val left = BOARD_INSET_DP
    order.row?.items?.forEachIndexed { i, item ->
        if (i == light.at || item.away) return@forEachIndexed
        val foot = item.footprint().let { it.copy(x0 = it.x0 - left, x1 = it.x1 - left) }
        // A light above a low thing throws a short shadow, one beside a tall thing a long one.
        val far = if (item.h < order.floor - light.y) 60f else 700f
        for ((aside, dark) in listOf(-4f to 0.34f, 0f to 0.50f, 4f to 0.90f)) {
            paint.color = Color.Black.copy(alpha = dark * if (item.isBook) 1f else 0.6f).toArgb()
            val shadow = Path().apply { fillType = Path.FillType.WINDING }
            shadows(Offset(light.x + aside - left, -light.z), listOf(foot), far).forEach { shadow.addPath(outlineOf(it)) }
            canvas.drawPath(shadow, paint)
        }
    }
    val pixels = IntArray(across * deep).also { sheet.getPixels(it, 0, across, 0, 0, across, deep) }
    sheet.recycle()
    val mask = FloatArray(pixels.size) { (pixels[it] and 0xff) / 255f }
    soften(mask, across, deep, 2.2f * across / order.wide, 2.2f * deep / CASE_DEPTH)
    return mask
}

/** How much of [light] gets to each point of a side at [edge], [deep] by [down]: over the things beside the light, and nothing below their horizon. */
private fun onSide(order: LightOrder, light: LightSource, edge: Float, deep: Int, down: Int): FloatArray? {
    when (light.kind) {
        LightKind.FIRE, LightKind.BULB -> return null
        LightKind.BOUNCE -> return FloatArray(deep * down) { 0.267f }
        else -> Unit
    }
    val horizon = sees(Offset(light.x, light.y), beside(order, light), BOARD_INSET_DP, order.width - BOARD_INSET_DP, 0f, order.floor)
        .filter { abs(it.x - edge) < 0.6f }.maxOfOrNull { it.y }
    val mask = FloatArray(deep * down)
    if (horizon == null) return mask
    for (j in 0 until down) if ((j + 0.5f) / down * order.floor < horizon) mask.fill(1f, j * deep, (j + 1) * deep)
    soften(mask, deep, down, 0f, 5f * down / order.floor)
    return mask
}

// ---- the order, and what comes back ----

/**
 * What the workshop has to know of a compartment: the [row] in it, how [width] wide the bookcase
 * is and how far down the [floor], the [wall] behind it and where on that the back of it begins
 * ([wallAt]), its [number] in the bookcase, which picks its wood, the lights, and whether to work out the [glints]. Two orders that are equal give the same pictures.
 */
@Immutable
internal data class LightOrder(
    val row: LitRow?, val width: Float, val floor: Float, val wall: WallFace, val wallAt: Float, val number: Int,
    val lights: List<LightSource>, val density: Float, val glints: Boolean = true,
) {
    val wide: Float get() = width - 2 * BOARD_INSET_DP

    /** For the glints the eye is taken to stand still, above the middle of the board: they are a matter of the light, not of scrolling. */
    val eye: Eye get() = Eye(width / 2f, floor - GLINT_EYE_DP)
}

/** How high above its board the eye is taken to be for the glints: as if every row stood at 0.62 of a screen 700 dp high, and the eye at 0.30. */
private const val GLINT_EYE_DP = (STILL_AT - EYE_AT) * 700f

/** What light does to one thing in a row: its front as a picture, and its side and its top as one colour each. */
internal class LitThing(val front: Bitmap?, val side: Int, val top: Int)

/** What the lights of an order do to its compartment: a picture for each surface, in flat measures, or null where nothing shows. */
internal class LightSet(
    val wall: Bitmap?, val ceiling: Bitmap?, val floor: Bitmap?, val left: Bitmap?, val right: Bitmap?, val board: Bitmap?,
    val things: List<LitThing?>,
) {
    val bytes: Int = (listOf(wall, ceiling, floor, left, right, board) + things.map { it?.front }).sumOf { it?.allocationByteCount ?: 0 }
}

/** How many points of a light picture make a dp: along the wall and the wood, into its depth, on the front of a board and on a spine. */
private const val FINE = 1f
private const val FINE_DEPTH = 0.5f
private const val FINE_SIDE_DEPTH = 0.26f
private const val FINE_BOARD = 1.5f
private const val FINE_SPINE = 2f

/** Works out the light of compartments, away from the main thread, and keeps what it worked out as long as there is room. */
@Stable
internal class LightWorkshop(private val resources: Resources, private val fonts: FontFamily.Resolver) {

    /** The light of [order], from the cabinet or worked out now. With [keep] false it is not kept: a burst never comes again. */
    suspend fun work(order: LightOrder, keep: Boolean = true): LightSet {
        LightCabinet[order]?.let { return it }
        ShelfStats.working.incrementAndGet()
        try {
            val set = withContext(Dispatchers.Default) { make(order) }
            ShelfStats.worked.incrementAndGet()
            if (keep) LightCabinet[order] = set
            return set
        } finally {
            ShelfStats.working.decrementAndGet()
        }
    }

    suspend fun make(order: LightOrder): LightSet = coroutineScope {
        if (Looper.myLooper() == Looper.getMainLooper()) ShelfStats.workedOnMain++
        val still = order.lights.filter { it.kind != LightKind.BULB }
        val wide = order.wide
        val across = (wide * FINE).roundToInt()
        val down = (order.floor * FINE).roundToInt().coerceAtLeast(1)
        val deep = (CASE_DEPTH * FINE_DEPTH).roundToInt()
        val left = BOARD_INSET_DP
        val right = order.width - BOARD_INSET_DP

        val wall = async {
            // Nothing falls on an open sky.
            // The night sky has no relief: no light falls on it.
            val relief = order.wall.normal
            if (relief == null || order.wall.open || still.isEmpty()) return@async null
            val map = ReliefMaps.ofWall(resources, relief)
            val fine = map.width / order.wall.tile
            // Every embossed leaf lies on its printed one: the relief begins where the picture of the wall does.
            val surface = object : Surface(wide, order.floor, across, down, floatArrayOf(left, 0f, -CASE_DEPTH), RIGHT, DOWN, NEAR) {
                override fun relief(a: Float, b: Float, out: FloatArray) {
                    read(map, ((left + a) * fine).toInt().mod(map.width), ((order.wallAt + b) * fine).toInt().mod(map.height), out)
                    out[2] += order.wall.shine
                }
            }
            picture(across, down, shade(surface, order, still) { onWall(order, it, across, down) })
        }
        fun flat(y: Float, facing: FloatArray, cut: WoodCut) = object : Surface(wide, CASE_DEPTH, across, deep, floatArrayOf(left, y, 0f), RIGHT, AWAY, facing) {
            val map = ReliefMaps.get(resources, Relief.FACES)
            val strip = map.height / WoodSheet.FACES.strips
            override fun relief(a: Float, b: Float, out: FloatArray) =
                read(map, ((cut.along + a) * Relief.FACES.fine).toInt().mod(map.width), cut.strip * strip + (b / CASE_DEPTH * (strip - 1)).toInt(), out)
        }
        val ceiling = async { picture(across, deep, shade(flat(0f, DOWN, ceilingCut(order.number)), order)) }
        val floor = async {
            picture(across, deep, shade(flat(order.floor, UP, floorCut(order.number)), order) { onFloor(order, it, across, deep) })
        }
        fun side(isLeft: Boolean) = async {
            val map = ReliefMaps.get(resources, Relief.PANELS)
            val cut = sideCut(order.number, isLeft)
            val strip = map.width / WoodSheet.PANELS.strips
            val edge = if (isLeft) left else right
            val points = (CASE_DEPTH * FINE_SIDE_DEPTH).roundToInt()
            val surface = object : Surface(CASE_DEPTH, order.floor, points, down, floatArrayOf(edge, 0f, 0f), AWAY, DOWN, if (isLeft) RIGHT else LEFT) {
                override fun relief(a: Float, b: Float, out: FloatArray) =
                    read(map, cut.strip * strip + (a / CASE_DEPTH * (strip - 1)).toInt(), ((cut.along + b) * Relief.PANELS.fine).toInt().mod(map.height), out)
            }
            picture(points, down, shade(surface, order) { onSide(order, it, edge, points, down) })
        }
        val sides = listOf(side(true), side(false))
        val board = async {
            val map = ReliefMaps.get(resources, Relief.BOARDS)
            val cut = boardCut(order.number)
            val strip = map.height / WoodSheet.BOARDS.strips
            val w = (wide * FINE_BOARD).roundToInt()
            val h = (BOARD_FRONT_DP * FINE_SPINE).roundToInt()
            val surface = object : Surface(wide, BOARD_FRONT_DP, w, h, floatArrayOf(left, order.floor, 0f), RIGHT, DOWN, NEAR) {
                override fun relief(a: Float, b: Float, out: FloatArray) {
                    read(map, ((cut.along + a) * Relief.BOARDS.fine).toInt().mod(map.width), cut.strip * strip + (b * Relief.BOARDS.fine).toInt().coerceAtMost(strip - 1), out)
                    // Its edges are rounded over two dp.
                    val round = if (b < 2f) -(2f - b) * 0.42f else if (b > BOARD_FRONT_DP - 2f) (b - BOARD_FRONT_DP + 2f) * 0.42f else 0f
                    out[1] = (out[1] + round).coerceIn(-0.95f, 0.95f)
                }
            }
            picture(w, h, shade(surface, order, order.lights.filter { it.kind != LightKind.FIRE }))
        }
        val press = LetterPress(fonts, Density(order.density))
        val things = order.row?.items.orEmpty().map { item ->
            async {
                ensureActive()
                if (item.isBook) book(order, item, press) else null
            }
        }
        LightSet(wall.await(), ceiling.await(), floor.await(), sides[0].await(), sides[1].await(), board.await(), things.map { it.await() })
    }

    /** One book: its round back against its material, its raised bands and its letters, or its flat cover, and its side and its top. */
    private fun book(order: LightOrder, item: Standing, press: LetterPress): LitThing {
        val top = order.floor - item.h
        val fine = if (item.spine != null) FINE_SPINE else FINE
        val across = (item.w * fine).roundToInt().coerceAtLeast(1)
        val down = (item.h * fine).roundToInt().coerceAtLeast(1)
        val origin = floatArrayOf(item.x, top, -STAND_BACK)
        val surface = if (item.spine != null) spine(item, item.spine, across, down, origin, press) else object : Surface(item.w, item.h, across, down, origin, RIGHT, DOWN, NEAR) {
            override fun relief(a: Float, b: Float, out: FloatArray) {
                out[0] = 0f
                out[1] = 0f
                out[2] = COVER_SHINE
            }
        }
        val front = picture(across, down, shade(surface, order))
        val toRight = item.middle < order.width / 2f
        val still = order.lights.filter { it.kind != LightKind.BULB }
        // Its side gets what no other book keeps from it.
        val open = still.filter { light ->
            light.kind == LightKind.FIRE || light.kind == LightKind.BOUNCE ||
                beside(order, light).none { o -> o !== item && if (toRight) o.x > item.x && o.x < light.x else o.x < item.x && o.x > light.x }
        }
        return LitThing(
            front,
            side = shadeSmall(if (toRight) item.right else item.x, top + item.h * 0.5f, -60f, if (toRight) 1f else -1f, 0f, 0f, order, open),
            top = shadeSmall(item.middle, top, -60f, 0f, -1f, 0f, order, still),
        )
    }

    private fun spine(item: Standing, face: SpineFace, across: Int, down: Int, origin: FloatArray, press: LetterPress): Surface {
        val material = when (face.style) {
            SpineStyle.CLOTH -> Relief.CLOTH
            SpineStyle.LEATHER -> Relief.LEATHER
            else -> Relief.PAPER
        }
        val map = ReliefMaps.get(resources, material)
        val words = press.words(face, item.w, item.h)
        val letters = press.letters(words, across, down, item.w, item.h)
        val bands = if (face.style == SpineStyle.LEATHER) FloatArray(RaisedBands.size) { RaisedBands[it] * item.h } else FloatArray(0)
        val gold = words.gold
        return object : Surface(item.w, item.h, across, down, origin, RIGHT, DOWN, NEAR, bend = 2f) {
            override fun relief(a: Float, b: Float, out: FloatArray) {
                read(map, (a * material.fine).toInt().mod(map.width), (b * material.fine).toInt().mod(map.height), out)
                if (face.style == SpineStyle.JACKET) out[2] = 0.62f
                for (band in bands) {
                    val d = (b - band) / 2.6f
                    if (d > -1.4f && d < 1.4f) {
                        out[1] += sin(d.coerceIn(-1f, 1f) * PI.toFloat() / 2f) * 0.62f * (1f - abs(d) / 1.4f + 0.3f)
                        out[2] = max(out[2], 0.5f)
                    }
                }
                val i = (a / item.w * across).toInt()
                val j = (b / item.h * down).toInt()
                if (i in 1 until across - 1 && j in 1 until down - 1) {
                    val here = j * across + i
                    val ink = letters[here]
                    if (ink > 0.02f || letters[here + 1] > 0.02f || letters[here + across] > 0.02f) {
                        // Foil is pressed in: its edges turn to the light. Ink lies flat.
                        if (gold) {
                            out[0] += (letters[here + 1] - letters[here - 1]) * 0.38f
                            out[1] += (letters[here + across] - letters[here - across]) * 0.38f
                        }
                        out[2] = out[2] * (1f - ink) + (if (gold) 0.97f else 0.3f) * ink
                    }
                }
                out[0] = out[0].coerceIn(-0.9f, 0.9f)
                out[1] = out[1].coerceIn(-0.9f, 0.9f)
                val steep = out[0] * out[0] + out[1] * out[1]
                if (steep > 0.9f) {
                    val less = sqrt(0.9f / steep)
                    out[0] *= less
                    out[1] *= less
                }
            }
        }
    }

    private fun picture(width: Int, height: Int, points: IntArray?): Bitmap? =
        points?.let { Bitmap.createBitmap(it, width, height, Bitmap.Config.ARGB_8888).apply { prepareToDraw() } }
}

/** The laminated cover of a book that shows its front shines a little, as the spine of a paperback does. */
private const val COVER_SHINE = 0.34f

/**
 * The light that was worked out, kept up to [KEEP_BYTES], the oldest going first: enough for what
 * is on the screen of a phone and a good way around it, so that scrolling back finds its light.
 */
internal object LightCabinet {
    const val KEEP_BYTES = 16 * 1024 * 1024

    private val kept = object : LruCache<LightOrder, LightSet>(KEEP_BYTES) {
        override fun sizeOf(key: LightOrder, value: LightSet) = value.bytes.coerceAtLeast(1)
    }

    operator fun get(order: LightOrder): LightSet? = kept[order]
    operator fun set(order: LightOrder, set: LightSet) {
        kept.put(order, set)
    }

    val bytes: Int get() = kept.size()
    fun clear() = kept.evictAll()
}

// ---- the letters of a spine ----

/** What is written on a spine: enough to set it again, away from the main thread, exactly as it is drawn. */
@Immutable
internal data class SpineFace(val title: String, val authors: String, val style: SpineStyle) {
    /** Its colour and its ink, which follow from its title. */
    fun look(): SpineLook = spineLook(bookColor(title), style)
}

/** Sets the words of spines and presses them, for their relief. It has measurers of its own: the one on the screen belongs to the main thread. */
private class LetterPress(private val fonts: FontFamily.Resolver, private val density: Density) {

    fun words(face: SpineFace, width: Float, height: Float): SpineWords =
        setWords(TextMeasurer(fonts, density, LayoutDirection.Ltr, cacheSize = 0), density, face, face.look(), width, height)

    /** How much ink or foil is at each point of a spine of [width] by [height] dp, on [across] by [down] points. */
    fun letters(words: SpineWords, across: Int, down: Int, width: Float, height: Float): FloatArray {
        val sheet = ImageBitmap(across, down)
        // As the text on the screen: a dp is so many pixels there, and so many points here.
        val px = density.density
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(sheet), Size(across.toFloat(), down.toFloat())) {
            fun put(laid: TextLayoutResult, middle: Float) = withTransform({
                scale(across / (width * px), down / (height * px), Offset.Zero)
                translate(width * px / 2f, middle * px)
                rotate(90f, Offset.Zero)
            }) {
                drawText(laid, color = Color.White, topLeft = Offset(-laid.size.width / 2f, -laid.size.height / 2f), shadow = Shadow.None)
            }
            put(words.title, words.titleMiddle)
            words.name?.let { put(it, words.nameMiddle) }
        }
        val pixels = IntArray(across * down).also { sheet.asAndroidBitmap().getPixels(it, 0, across, 0, 0, across, down) }
        return FloatArray(pixels.size) { (pixels[it] ushr 24) / 255f }
    }
}
