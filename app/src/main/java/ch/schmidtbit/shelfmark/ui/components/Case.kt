package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import kotlin.math.abs
import kotlin.math.roundToInt

// The bookcase as a real space (see section 1 of tools/render/reference/README.md). You stand in
// front of it, a grown adult, and look down on most of its shelves. Every compartment is an open
// box, 186 dp deep, with a ceiling, a floor, two sides and the wall behind it, each seen in true
// perspective from where your eye is: as the shelves scroll by, a board goes from showing its top
// to showing its underside. The corners all come from one function, so that every edge meets its
// neighbour. Nothing here is laid out: scrolling only draws again. Lengths are in dp.

// ---- where the eye is ----

/** The eye is this far down the visible height: an adult looks down on most shelves. */
internal const val EYE_AT = 0.30f

/** Without movement every row is seen as if its board stood this far down the visible height. */
internal const val STILL_AT = 0.62f

/** The visible height where there is no list to say so, in dp. */
private const val USUAL_HEIGHT = 700f

/** Where the eye is on the screen, how high the part of the bookcase is that is seen, and where the bookcase begins, all in pixels. */
@Stable
internal class Perspective {
    var eye by mutableFloatStateOf(Float.NaN)
    var height by mutableFloatStateOf(0f)

    /** The lower edge of the crown on the screen. The wall hangs from there. */
    var crown by mutableFloatStateOf(Float.NaN)

    /** Whether a piece of the bookcase has said where that is since the shelves were scrolled the last time. */
    var told = false
}

/** The eye of the bookcase that is drawn, or null where there is no list to walk along. */
internal val LocalPerspective = staticCompositionLocalOf<Perspective?> { null }

/** The list of a bookcase tells [perspective] where the eye is. */
internal fun Modifier.eyeOf(perspective: Perspective): Modifier = onGloballyPositioned { list ->
    perspective.height = list.size.height.toFloat()
    perspective.eye = list.positionInRoot().y + list.size.height * EYE_AT
}

/**
 * How high the pieces of a bookcase are, from its crown down, in pixels: worked out beforehand and
 * put right by what is measured. So every compartment knows how far below the crown it is, though
 * those above it are not on the screen, and the wall behind it goes on where it should.
 */
@Stable
internal class Stack(heights: List<Int>) {
    private val heights = heights.toIntArray()
    private val sums = IntArray(heights.size + 1)
    private var changes by mutableIntStateOf(0)

    init { add() }

    private fun add() { for (i in heights.indices) sums[i + 1] = sums[i] + heights[i] }

    fun measured(number: Int, height: Int) {
        if (number !in heights.indices || heights[number] == height || height <= 0) return
        heights[number] = height
        add()
        changes++
    }

    /** How high piece [number] is. */
    fun high(number: Int): Int = heights[number]

    /** How far below the crown piece [number] begins. */
    fun below(number: Int): Int {
        changes
        return sums[number.coerceIn(0, sums.size - 1)]
    }
}

/** Where a piece of the bookcase is on the screen, kept up while the list scrolls. Only drawing reads it: nothing is composed again. */
@Stable
internal class Sight(val perspective: Perspective?, val moving: Boolean) {
    /** Its top on the screen and its size, in pixels. */
    var top by mutableFloatStateOf(Float.NaN)
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)

    /**
     * Where the eye is, in dp from the top left corner of this piece, whose board is [floor] down.
     * Without movement it is frozen above every board alike.
     */
    fun eye(floor: Float, density: Float): Eye {
        val middle = width / density / 2f
        val seen = perspective
        if (!moving || seen == null || seen.eye.isNaN() || top.isNaN()) {
            val visible = if (seen == null || seen.height <= 0f) USUAL_HEIGHT else seen.height / density
            return Eye(middle, floor - (STILL_AT - EYE_AT) * visible)
        }
        return Eye(middle, (seen.eye - top) / density)
    }

    /**
     * Where the picture of the wall is at the top edge of the back of this piece, in dp from where
     * it begins, when the piece is [below] the crown. While everything moves the wall is as deep
     * behind it as the case is and keeps pace with its back; standing still it moves with the shelves.
     */
    fun wallAt(below: Float, floor: Float, density: Float): Float =
        if (moving) below else (below + project(eye(floor, density), 0f, 0f, -CASE_DEPTH).y) / scaleAt(-CASE_DEPTH)
}

@Composable
internal fun rememberSight(): Sight {
    val perspective = LocalPerspective.current
    val moving = LocalMotion.current && perspective != null
    return remember(perspective, moving) { Sight(perspective, moving) }
}

/** Keeps [sight] up to date, and the [stack] and the wall with it, for the piece with this [number] in the bookcase. */
internal fun Modifier.watchedBy(sight: Sight, stack: Stack? = null, number: Int = 0): Modifier = onGloballyPositioned {
    sight.top = it.positionInRoot().y
    sight.width = it.size.width.toFloat()
    sight.height = it.size.height.toFloat()
    if (stack != null) {
        stack.measured(number, it.size.height)
        sight.perspective?.let {
            it.crown = sight.top - stack.below(number)
            it.told = true
        }
    }
}

// ---- the wall moves ----

/**
 * The scroll of the shelves in front of the wall, and the eye that sees both. The wall hangs
 * behind the bookcase and moves with it, a little slower, as what is further away does.
 */
@Stable
class WallScroll {
    internal val perspective = Perspective()

    /** While no piece of the bookcase is there to say where it is, the wall follows the scroll itself. */
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // A piece that is there has said it by now, for this very step.
            if (!perspective.crown.isNaN() && !perspective.told) perspective.crown += consumed.y
            perspective.told = false
            return Offset.Zero
        }
    }
}

/** The scroll of the shelves in front of the wall, or null where the wall does not move. */
val LocalWallScroll = staticCompositionLocalOf<WallScroll?> { null }

/** [value] brought into 0 until [period]. */
internal fun wrap(value: Float, period: Float): Float = if (period <= 0f) value else ((value % period) + period) % period

// ---- the box ----

/**
 * The corners of a compartment [width] wide with its floor [floor] below its ceiling, as they are
 * seen from [eye]. Its front is the opening between the side panels; its back is where the wall
 * begins. Every face takes its corners from here, so that no edge can miss its neighbour.
 */
@Immutable
internal class CaseShape(val eye: Eye, width: Float, val floor: Float) {
    val left = BOARD_INSET_DP
    val right = width - BOARD_INSET_DP
    val wide = right - left

    /** The back, where the wall shows. */
    val backTopLeft = project(eye, left, 0f, -CASE_DEPTH)
    val backTopRight = project(eye, right, 0f, -CASE_DEPTH)
    val backBottomLeft = project(eye, left, floor, -CASE_DEPTH)
    val backBottomRight = project(eye, right, floor, -CASE_DEPTH)

    /** A face less than this high is an edge, and is not drawn. */
    val ceilingShows: Boolean get() = backTopLeft.y > THIN
    val floorShows: Boolean get() = backBottomLeft.y < floor - THIN

    /** The ceiling and the floor: along their front edge, then back along the wall. */
    val ceilingFace = listOf(Offset(left, 0f), Offset(right, 0f), backTopRight, backTopLeft)
    val floorFace = listOf(Offset(left, floor), Offset(right, floor), backBottomRight, backBottomLeft)

    /** The sides: from their upper corner at the front into the depth, down, and back to the front. */
    val leftFace = listOf(Offset(left, 0f), backTopLeft, backBottomLeft, Offset(left, floor))
    val rightFace = listOf(Offset(right, 0f), backTopRight, backBottomRight, Offset(right, floor))

    /** How much higher than the edge of the board things stand that stand [STAND_BACK] behind it: less than nothing above the eye, where the board hides their feet. */
    val lift: Float = floor - project(eye, 0f, floor, -STAND_BACK).y

    private companion object {
        const val THIN = 0.7f
    }
}

/** How much smaller the back of a thing [deep] dp deep is than its front, seen from the eye. */
internal fun backScale(deep: Float): Float = scaleAt(-STAND_BACK - deep) / scaleAt(-STAND_BACK)

// ---- the wood ----

/** The three pictures of timber, 3 pixels to the dp: how many strips each holds, one below or beside the other. */
internal enum class WoodSheet(@param:DrawableRes val picture: Int, val strips: Int) {
    /** The front edges of boards, 16 dp high. */
    BOARDS(R.drawable.shelf_timber_boards, 6),

    /** Tops and undersides, stretched over the depth of the case. */
    FACES(R.drawable.shelf_timber_faces, 3),

    /** Sides, their grain upwards. */
    PANELS(R.drawable.shelf_timber_panels, 2),
}

private const val WOOD_FINE = 3f

/** Decoded once for the whole app and kept: the bookcase is on nearly every screen that has books. */
internal object Timber {
    private val sheets = arrayOfNulls<Bitmap>(WoodSheet.entries.size)

    /** All of it, before the first board is drawn: that one waits for what is being read then, and reads nothing itself. */
    fun prepare(resources: Resources) = WoodSheet.entries.forEach { get(resources, it) }

    fun get(resources: Resources, sheet: WoodSheet): Bitmap = synchronized(sheets) {
        sheets[sheet.ordinal] ?: BitmapFactory.decodeResource(resources, sheet.picture, BitmapFactory.Options().apply { inScaled = false }).also { sheets[sheet.ordinal] = it }
    }
}

/** Which strip of a sheet a piece of wood is sawn from, and how far along it begins, in dp. */
@Immutable
internal data class WoodCut(val strip: Int, val along: Float)

// Neighbouring boards are sawn from other strips, the same on the website: by the number of the
// compartment, counted from the crown.

internal fun ceilingCut(number: Int) = WoodCut((number + 1) % 3, 90f * number / WOOD_FINE)
internal fun floorCut(number: Int) = WoodCut(number % 3, (90f * number + 200f) / WOOD_FINE)
internal fun sideCut(number: Int, isLeft: Boolean) = WoodCut(if (isLeft) 0 else 1, (60f + 700 * number % 1200) / WOOD_FINE)
internal fun boardCut(number: Int) = WoodCut((number * 2 + 2) % 6, (170f * number + 40f) / WOOD_FINE)

/** How light the pictures of timber are on average: the wood is lifted by its inverse. */
internal const val TIMBER_MEAN = 0.86f

/** The wood of the bookcase, in a dark and in a light theme. */
internal fun caseWood(dark: Boolean): Color = if (dark) Color(168, 108, 72) else Color(222, 170, 116)

/** What multiplies the timber: its wood in a room [room] bright, under the veil of the night. */
private fun woodFilter(wood: Color, room: Float) = veiled(wood.red / TIMBER_MEAN, wood.green / TIMBER_MEAN, wood.blue / TIMBER_MEAN, room)

/** A colour filter that multiplies with ([r], [g], [b]) and lays the veil of the night over it. */
private fun veiled(r: Float, g: Float, b: Float, room: Float): ColorMatrixColorFilter {
    val veil = (1f - room) * 255f
    return ColorMatrixColorFilter(
        floatArrayOf(
            r * room, 0f, 0f, 0f, Night.red * veil,
            0f, g * room, 0f, 0f, Night.green * veil,
            0f, 0f, b * room, 0f, Night.blue * veil,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

/** What the bookcase of a screen shares, made once: its timber and the light of its room. */
@Stable
internal class CaseLook(private val resources: Resources, val wood: Color, val room: Float) {
    private val filter = woodFilter(wood, room)

    /** A light tone in the light of the room, for edges that catch it. */
    fun lit(r: Int, g: Int, b: Int, alpha: Float): Int = Color(r, g, b).inRoom(room).copy(alpha = alpha).toArgb()
    fun dark(alpha: Float): Int = Color.Black.copy(alpha = alpha).toArgb()

    /** What shows between two faces that meet, which is hardly a line: wood in shade. */
    val seam: Int = lerpDark(wood.inRoom(room), 0.45f).toArgb()

    /** Paint with the timber of [sheet], whose pixels [place] puts on the flat face it is drawn on. */
    private fun paint(sheet: WoodSheet, place: Matrix): Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(Timber.get(resources, sheet), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(place) }
        colorFilter = filter
    }

    /** A face [CASE_DEPTH] deep, its grain along the board: x along, y into the depth. */
    fun face(cut: WoodCut): Paint = paint(WoodSheet.FACES, Matrix().apply {
        setTranslate(-cut.along * WOOD_FINE, -(192f * cut.strip + 1f))
        postScale(1f / WOOD_FINE, CASE_DEPTH / 190f)
    })

    /** A side [CASE_DEPTH] deep, its grain upwards: x into the depth, y down. */
    fun side(cut: WoodCut): Paint = paint(WoodSheet.PANELS, Matrix().apply {
        setTranslate(-(96f * cut.strip + 1f), -cut.along * WOOD_FINE)
        postScale(CASE_DEPTH / 94f, 1f / WOOD_FINE)
    })

    /** The front of a board [high] dp high. */
    fun board(cut: WoodCut, high: Float = BOARD_FRONT_DP): Paint = paint(WoodSheet.BOARDS, Matrix().apply {
        setTranslate(-cut.along * WOOD_FINE, -48f * cut.strip)
        postScale(1f / WOOD_FINE, high / 48f)
    })

    /** The front of an outer side, [PANEL_DP] wide, one piece of timber from the crown to the floor: this part begins [below] dp under the crown. */
    fun panel(isLeft: Boolean, below: Float): Paint = paint(WoodSheet.PANELS, Matrix().apply {
        setTranslate(-(20f + if (isLeft) 0f else 96f), -(60f + below * WOOD_FINE))
        postScale(1f / WOOD_FINE, 1f / WOOD_FINE)
    })
}

@Composable
internal fun rememberCaseLook(): CaseLook {
    val dark = LocalShelfColors.current.dark
    val room = roomLight()
    val resources = LocalContext.current.resources
    return remember(dark, room, resources) { CaseLook(resources, caseWood(dark), room) }
}

private fun across(from: Float, to: Float, vararg stops: Pair<Float, Int>) =
    LinearGradient(from, 0f, to, 0f, IntArray(stops.size) { stops[it].second }, FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP)

private fun down(from: Float, to: Float, vararg stops: Pair<Float, Int>) =
    LinearGradient(0f, from, 0f, to, IntArray(stops.size) { stops[it].second }, FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP)

private fun shaded(shader: Shader) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }

/** Puts what is drawn on a flat face into perspective, onto its four corners on the screen: true perspective, the grain runs to the vanishing point. */
internal class Placer {
    private val matrix = Matrix()
    private val from = FloatArray(8)
    private val to = FloatArray(8)

    /** The matrix that puts the corners of a flat face [w] by [h], from its upper left one around, onto [corners]. */
    fun matrix(w: Float, h: Float, corners: List<Offset>): Matrix? {
        from[2] = w
        from[4] = w
        from[5] = h
        from[7] = h
        for (i in 0..3) {
            to[2 * i] = corners[i].x
            to[2 * i + 1] = corners[i].y
        }
        return matrix.takeIf { it.setPolyToPoly(from, 0, to, 0, 4) }
    }

    inline fun on(canvas: Canvas, w: Float, h: Float, corners: List<Offset>, draw: () -> Unit) {
        val placed = matrix(w, h, corners) ?: return
        val saved = canvas.save()
        canvas.concat(placed)
        draw()
        canvas.restoreToCount(saved)
    }
}

/** Draws in dp. */
internal inline fun DrawScope.scaledToDp(draw: DrawScope.() -> Unit) = scale(density, density, Offset.Zero) { draw() }

/** Draws in dp on the canvas underneath. */
internal inline fun DrawScope.inDp(crossinline draw: (Canvas) -> Unit) = drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    val saved = native.save()
    native.scale(density, density)
    draw(native)
    native.restoreToCount(saved)
}

// ---- the soft shadows of the room ----

/** How fine the pictures of soft shadows are, in points to the dp. */
private const val SOFT_FINE = 0.5f

/** A picture that is only shade, from how much light is [left] at each point, 1 all of it. */
private fun shadePicture(across: Int, down: Int, left: FloatArray): Bitmap =
    Bitmap.createBitmap(IntArray(across * down) { ((1f - left[it]).coerceIn(0f, 1f) * 255f).roundToInt() shl 24 }, across, down, Bitmap.Config.ARGB_8888)

/** The room's shade on the wall of a compartment, as a picture [wide] by [floor]: darker along its edges, and the soft shadows of the books to their right. */
private fun wallShade(row: LitRow?, wide: Float, floor: Float, room: Float): Bitmap {
    val across = (wide * SOFT_FINE).roundToInt().coerceAtLeast(1)
    val down = (floor * SOFT_FINE).roundToInt().coerceAtLeast(1)
    val books = FloatArray(across * down)
    row?.items?.forEach { book ->
        if (!book.isBook || book.away) return@forEach
        val x0 = ((book.x + 16f - BOARD_INSET_DP) * SOFT_FINE).roundToInt().coerceIn(0, across)
        val x1 = ((book.right + 16f - BOARD_INSET_DP) * SOFT_FINE).roundToInt().coerceIn(x0, across)
        for (y in ((floor - book.h + 14f) * SOFT_FINE).roundToInt().coerceIn(0, down) until down) books.fill(1f, y * across + x0, y * across + x1)
    }
    soften(books, across, down, 8f * SOFT_FINE, 8f * SOFT_FINE)
    // The gradients are as long as they are seen, so a little longer on the wall itself.
    val far = scaleAt(-CASE_DEPTH)
    fun edge(distance: Float, reach: Float, dark: Float) = 1f - dark * (1f - distance * far / reach).coerceIn(0f, 1f)
    val left = FloatArray(across * down) { i ->
        val x = (i % across + 0.5f) / SOFT_FINE
        val y = (i / across + 0.5f) / SOFT_FINE
        0.88f * edge(y, 46f, 0.50f) * edge(x, 32f, 0.32f) * edge(wide - x, 36f, 0.44f) * edge(floor - y, 18f, 0.42f) * (1f - 0.50f * room * books[i])
    }
    return shadePicture(across, down, left)
}

/** The soft shadows of what stands on a floor, seen from above, a little to the right of each thing. */
private fun floorShade(row: LitRow?, wide: Float): Bitmap? {
    val items = row?.items?.filter { !it.away }.orEmpty()
    if (items.isEmpty()) return null
    val across = (wide * SOFT_FINE).roundToInt().coerceAtLeast(1)
    val deep = (CASE_DEPTH * SOFT_FINE).roundToInt()
    val left = FloatArray(across * deep) { 1f }
    items.forEach { item ->
        val foot = item.footprint()
        // It begins a little before the thing and slants to the right the further back it is.
        for (y in 0 until deep) {
            val d = (y + 0.5f) / SOFT_FINE
            if (d < foot.d0 - 7f || d > foot.d1) continue
            val u = (d - foot.d0 + 7f) / (foot.d1 - foot.d0 + 7f)
            val x0 = ((foot.x0 - 1f + 5f * u - BOARD_INSET_DP) * SOFT_FINE).roundToInt().coerceIn(0, across)
            val x1 = ((foot.x1 + 6f + 7f * u - BOARD_INSET_DP) * SOFT_FINE).roundToInt().coerceIn(x0, across)
            for (x in x0 until x1) left[y * across + x] *= 0.40f
        }
    }
    soften(left, across, deep, 3f * SOFT_FINE, 8f * SOFT_FINE)
    return shadePicture(across, deep, left)
}

/** The shades of a compartment: on its wall, where it has one, and on its floor, where something stands. */
internal class CaseShades(val wall: Bitmap?, val floor: Bitmap?) {
    val bytes: Int get() = (wall?.allocationByteCount ?: 0) + (floor?.allocationByteCount ?: 0)
}

/**
 * The shades of the compartments that were seen last, and of those that come next (see [Bookcase]). They are blurred point by point, which takes longer than all
 * the rest of a compartment, and the frame it comes into sight with waits for it. So that is done once, and where it can be away from the main thread.
 */
internal object SoftShades {
    /** Some thirty compartments on a phone. */
    private const val KEEP_BYTES = 5 * 1024 * 1024

    private data class Key(val row: LitRow?, val wide: Float, val floor: Float, val room: Float, val open: Boolean)

    private val kept = object : LruCache<Key, CaseShades>(KEEP_BYTES) {
        override fun sizeOf(key: Key, value: CaseShades) = value.bytes.coerceAtLeast(1)
    }

    /** The shades of a compartment with this [row], [wide] between its sides and with its [floor] so far down, in a [room] so bright. Nothing shades an [open] wall. */
    fun of(row: LitRow?, wide: Float, floor: Float, room: Float, open: Boolean): CaseShades {
        val key = Key(row, wide, floor, room, open)
        return kept[key] ?: CaseShades(if (open) null else wallShade(row, wide, floor, room), floorShade(row, wide)).also {
            ShelfStats.shaded.incrementAndGet()
            kept.put(key, it)
        }
    }

    fun clear() = kept.evictAll()
}

// ---- drawing a compartment ----

/**
 * Everything of a compartment that never changes, worked out once: its paints, its shades and its
 * size. The compartment has this [number] in its bookcase and begins [below] dp under its crown. Behind
 * an [open] wall is no inside of a bookcase: nothing shades it.
 */
internal class CaseDrawing(look: CaseLook, row: LitRow?, number: Int, below: Float, private val width: Float, private val height: Float, open: Boolean) {
    private val floor = height - BOARD_FRONT_DP
    private val wide = width - 2 * BOARD_INSET_DP
    private val placer = Placer()
    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val area = RectF()

    private val ceiling = look.face(ceilingCut(number))
    private val ceilingShade = shaded(down(0f, CASE_DEPTH, 0f to look.dark(0.40f), 1f to look.dark(0.72f)))
    private val floorWood = look.face(floorCut(number))
    private val floorLight = shaded(down(0f, CASE_DEPTH, 0f to look.lit(255, 238, 210, 0.10f), 0.35f to look.dark(0.10f), 1f to look.dark(0.52f)))
    private val leftWood = look.side(sideCut(number, true))
    private val leftShade = shaded(across(0f, CASE_DEPTH, 0f to look.dark(0.24f), 1f to look.dark(0.58f)))
    private val rightWood = look.side(sideCut(number, false))
    private val rightShade = shaded(across(0f, CASE_DEPTH, 0f to look.lit(255, 236, 205, 0.06f), 1f to look.dark(0.42f)))
    private val seam = Paint().apply { color = look.seam }
    private val shades = SoftShades.of(row, wide, floor, look.room, open)
    private val wallShade = shades.wall
    private val floorShadows = shades.floor
    private val panels = Panels(look, below)

    private fun opening(canvas: Canvas) = canvas.clipRect(BOARD_INSET_DP, 0f, width - BOARD_INSET_DP, floor)

    private fun face(canvas: Canvas, w: Float, h: Float, corners: List<Offset>, wood: Paint, shade: Paint, shadows: Bitmap? = null) = placer.on(canvas, w, h, corners) {
        canvas.drawRect(0f, 0f, w, h, wood)
        canvas.drawRect(0f, 0f, w, h, shade)
        if (shadows != null) picture(canvas, shadows, 0f, 0f, w, h)
    }

    private fun picture(canvas: Canvas, picture: Bitmap, left: Float, top: Float, right: Float, bottom: Float, paint: Paint = smooth) {
        area.set(left, top, right, bottom)
        canvas.drawBitmap(picture, null, area, paint)
    }

    /** The box behind what stands in it, and the outer sides beside it: cut to its opening, so that no side can cover a board. */
    fun back(canvas: Canvas, eye: Eye) {
        val shape = CaseShape(eye, width, floor)
        val saved = canvas.save()
        opening(canvas)
        val a = shape.backTopLeft
        val b = shape.backBottomRight
        if (wallShade != null) picture(canvas, wallShade, a.x, a.y, b.x, b.y)
        // Under the seams of the faces lies wood, not the wall: where two of them meet nothing shines through.
        canvas.drawRect(0f, 0f, width, a.y + SEAM, seam)
        canvas.drawRect(0f, b.y - SEAM, width, height, seam)
        canvas.drawRect(0f, 0f, a.x + SEAM, height, seam)
        canvas.drawRect(b.x - SEAM, 0f, width, height, seam)
        if (shape.ceilingShows) face(canvas, wide, CASE_DEPTH, shape.ceilingFace, ceiling, ceilingShade)
        if (shape.floorShows) face(canvas, wide, CASE_DEPTH, shape.floorFace, floorWood, floorLight, floorShadows)
        face(canvas, CASE_DEPTH, floor, shape.leftFace, leftWood, leftShade)
        face(canvas, CASE_DEPTH, floor, shape.rightFace, rightWood, rightShade)
        canvas.restoreToCount(saved)
        panels.draw(canvas, width, height)
    }

    private companion object {
        /** How far the wood under the seams reaches under the faces. */
        const val SEAM = 0.6f
    }
}

/** Puts what a light does to a compartment together, from the pictures of its faces. */
internal class LightDrawing(private val row: LitRow?, private val width: Float, private val height: Float) {
    private val floor = height - BOARD_FRONT_DP
    private val wide = width - 2 * BOARD_INSET_DP
    private val placer = Placer()
    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val area = RectF()

    fun fits(width: Float, height: Float): Boolean = width == this.width && height == this.height

    private fun picture(canvas: Canvas, picture: Bitmap, left: Float, top: Float, right: Float, bottom: Float, paint: Paint = smooth) {
        area.set(left, top, right, bottom)
        canvas.drawBitmap(picture, null, area, paint)
    }

    /**
     * What a light does to all of it, as one picture from the back to the front: the wall, the
     * faces, the books from the outside towards the middle, and the edge of the board. Laid over the
     * finished compartment it brightens each thing by the light that falls on it. An ornament has
     * its light already (see [OrnamentView]), so it keeps this one off: [silhouette] is its shape. The
     * light of a burst on the [wall] is laid there before (see [Fireworks]), under its stars. The
     * light on a book that is [pulled] out goes with it.
     */
    fun draw(canvas: Canvas, eye: Eye, set: LightSet, wall: Boolean, silhouette: (Standing) -> Bitmap?, pulled: Pulled? = null) {
        val shape = CaseShape(eye, width, floor)
        val saved = canvas.save()
        canvas.clipRect(BOARD_INSET_DP, 0f, width - BOARD_INSET_DP, floor)
        val a = shape.backTopLeft
        val b = shape.backBottomRight
        if (wall && set.wall != null) picture(canvas, set.wall, a.x, a.y, b.x, b.y)
        fun lit(picture: Bitmap?, w: Float, h: Float, corners: List<Offset>) {
            if (picture != null) placer.on(canvas, w, h, corners) { picture(canvas, picture, 0f, 0f, w, h) }
        }
        if (shape.ceilingShows) lit(set.ceiling, wide, CASE_DEPTH, shape.ceilingFace)
        if (shape.floorShows) lit(set.floor, wide, CASE_DEPTH, shape.floorFace)
        lit(set.left, CASE_DEPTH, floor, shape.leftFace)
        lit(set.right, CASE_DEPTH, floor, shape.rightFace)
        if (row != null) things(canvas, row, shape, set, silhouette, pulled)
        canvas.restoreToCount(saved)
        if (set.board != null) picture(canvas, set.board, BOARD_INSET_DP, floor, width - BOARD_INSET_DP, height)
    }

    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ghost = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = (AWAY_ALPHA * 255f).roundToInt() }
    private val unlit = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(android.graphics.Color.BLACK, PorterDuff.Mode.SRC_IN) }
    private val outline = Path()

    /** From the outside towards the middle: what is nearer to the eye covers what is further away. */
    private val order: List<Int> = row?.items?.indices?.sortedByDescending { abs(row.items[it].middle - width / 2f) }.orEmpty()

    private fun things(canvas: Canvas, row: LitRow, shape: CaseShape, set: LightSet, silhouette: (Standing) -> Bitmap?, pulled: Pulled?) {
        val foot = floor - shape.lift
        for (i in order) {
            val item = row.items[i]
            if (!item.isBook) {
                val spec = ornamentSpec(item.kind!!)
                val x = item.x + spec.at.x
                val y = foot - item.h + spec.at.y
                silhouette(item)?.let { picture(canvas, it, x, y, x + spec.size.width, y + spec.size.height, unlit) }
                continue
            }
            val lit = set.things.getOrNull(i) ?: continue
            val saved = canvas.save()
            val out = pulled?.by(i) ?: 0f
            if (out != 0f) canvas.translate(0f, -out)
            if (item.lean != 0f) canvas.rotate(-item.lean, item.x, foot)
            val top = foot - item.h
            if (!item.away) {
                val block = BlockShape(shape.eye.copy(y = shape.eye.y + out), item.x, top, item.w, item.h, item.deep)
                flat.color = lit.side
                canvas.drawPath(outline.around(block.side), flat)
                if (block.topShows) {
                    flat.color = lit.top
                    canvas.drawPath(outline.around(block.top), flat)
                }
            }
            if (lit.front != null) {
                picture(canvas, lit.front, item.x, top, item.right, foot, if (item.away) ghost else smooth)
            } else if (!item.away) {
                flat.color = android.graphics.Color.BLACK
                canvas.drawRect(item.x, top, item.right, foot, flat)
            }
            canvas.restoreToCount(saved)
        }
    }
}

/** This path, around [corners]. */
private fun Path.around(corners: List<Offset>): Path = apply {
    rewind()
    corners.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    close()
}

/** The front edge of a board [high] dp high: timber with a light upper edge and a dark lower one. */
internal class BoardPaint(look: CaseLook, cut: WoodCut, private val high: Float) {
    private val wood = look.board(cut, high)
    private val light = shaded(
        down(
            0f, high, 0f to look.lit(255, 242, 220, 0.38f), 0.09f to look.lit(255, 242, 220, 0.10f), 0.30f to 0,
            0.80f to look.dark(0.16f), 1f to look.dark(0.55f),
        ),
    )

    fun draw(canvas: Canvas, x: Float, y: Float, wide: Float) {
        val saved = canvas.save()
        canvas.translate(x, y)
        canvas.drawRect(0f, 0f, wide, high, wood)
        canvas.drawRect(0f, 0f, wide, high, light)
        canvas.restoreToCount(saved)
    }
}

/** The fronts of the two outer sides of the bookcase, one piece of timber each from the crown to the floor. The part drawn begins [below] dp under the crown. */
private class Panels(look: CaseLook, below: Float) {
    private val wood = listOf(look.panel(true, below), look.panel(false, below))
    private val light = listOf(0.02f, 0.14f).map { dark ->
        shaded(across(0f, PANEL_DP, 0f to look.lit(255, 240, 215, 0.30f), 0.08f to look.dark(dark), 0.85f to look.dark(dark + 0.05f), 1f to look.dark(0.45f)))
    }

    fun draw(canvas: Canvas, width: Float, height: Float) {
        for (side in 0..1) {
            val saved = canvas.save()
            canvas.translate(if (side == 0) CASE_MARGIN_DP else width - CASE_MARGIN_DP - PANEL_DP, 0f)
            canvas.drawRect(0f, 0f, PANEL_DP, height, wood[side])
            canvas.drawRect(0f, 0f, PANEL_DP, height, light[side])
            canvas.restoreToCount(saved)
        }
    }
}

/** The crown, [CROWN_DP] high, reaching a little over the sides. */
internal class CrownDrawing(look: CaseLook) {
    private val wood = look.board(WoodCut(0, 0f), CROWN_DP)
    private val light = shaded(down(0f, CROWN_DP, 0f to look.lit(255, 242, 220, 0.40f), 0.2f to 0, 1f to look.dark(0.42f)))

    fun draw(canvas: Canvas, width: Float) {
        val left = CASE_MARGIN_DP - CROWN_OVERHANG_DP
        val saved = canvas.save()
        canvas.translate(left, 0f)
        canvas.drawRect(0f, 0f, width - 2 * left, CROWN_DP, wood)
        canvas.drawRect(0f, 0f, width - 2 * left, CROWN_DP, light)
        canvas.restoreToCount(saved)
    }
}

/** The foot of the bookcase: its plinth, set back between the sides and in shade, the sides down to the floor, and a soft shadow on the wall below. */
internal class PlinthDrawing(look: CaseLook, number: Int, below: Float) {
    private val board = BoardPaint(look, boardCut(number), PLINTH_DP)
    private val dark = Paint().apply { color = look.dark(PLINTH_DARK) }
    private val overhang = shaded(down(0f, PLINTH_SET_BACK_DP, 0f to look.dark(0.25f), 1f to 0))
    private val shadow = shaded(down(PLINTH_DP, PLINTH_DP + FLOOR_SHADOW_DP, 0f to look.dark(0.22f), 1f to 0))
    private val panels = Panels(look, below)

    fun draw(canvas: Canvas, width: Float) {
        val right = width - BOARD_INSET_DP
        canvas.drawRect(CASE_MARGIN_DP, PLINTH_DP, width - CASE_MARGIN_DP, PLINTH_DP + FLOOR_SHADOW_DP, shadow)
        board.draw(canvas, BOARD_INSET_DP, 0f, right - BOARD_INSET_DP)
        canvas.drawRect(BOARD_INSET_DP, 0f, right, PLINTH_DP, dark)
        canvas.drawRect(BOARD_INSET_DP, 0f, right, PLINTH_SET_BACK_DP, overhang)
        panels.draw(canvas, width, PLINTH_DP)
    }
}

// ---- a book as a block ----

/**
 * The faces of a book that are seen besides its front: the side that looks to the middle of the
 * bookcase, where the [eye] is, and its top when that is below the eye. Its front has its upper left
 * corner at ([x], [y]) and is [w] by [h]; it is [deep] deep.
 */
internal class BlockShape(private val eye: Eye, x: Float, y: Float, w: Float, h: Float, deep: Float) {
    private val back = backScale(deep)
    private fun deeper(x: Float, y: Float) = Offset(eye.x + (x - eye.x) * back, eye.y + (y - eye.y) * back)

    private val left = x + 0.4f
    private val right = x + w - 0.4f

    /** Whether its right side is seen: it stands left of the middle. */
    val toRight = x + w / 2f < eye.x
    val edge = if (toRight) right else left

    /** Where the side ends at the back. */
    val edgeBack: Float = deeper(edge, y).x
    val side = listOf(Offset(edge, y), Offset(edge, y + h), deeper(edge, y + h), deeper(edge, y))

    val topShows = y > eye.y
    val top = listOf(Offset(left, y), Offset(right, y), deeper(right, y), deeper(left, y))

    /** The pages between the two covers, seen from above, a little within their edges. */
    val pages = listOf(
        Offset(left + 1.6f, y - 0.9f), Offset(right - 1.6f, y - 0.9f),
        deeper(right - 1.6f, y).let { it.copy(y = it.y + 0.6f) }, deeper(left + 1.6f, y).let { it.copy(y = it.y + 0.6f) },
    )
}

/** The pages of a closed book from above, a leaf every [PAGE_DP], light in the middle of the paper and dim where they begin and end. */
private const val PAGE_DP = 2.2f

/**
 * How many points of the picture of the pages make a leaf at [density] pixels to the dp: no more
 * than the screen has for it at the back of a book. The line between two leaves is one of them, and
 * a finer one would fall between the pixels here and there and look dotted.
 */
private fun pageFine(density: Float): Int = (PAGE_DP * density * backScale(BOOK_DEPTH)).toInt().coerceIn(3, 8)

private val pagePictures = arrayOfNulls<Bitmap>(9)

private fun pagePicture(fine: Int): Bitmap = pagePictures[fine] ?: run {
    val down = 64
    val front = Color(140, 126, 98)
    val light = Color(222, 209, 178)
    val back = Color(168, 153, 122)
    Bitmap.createBitmap(
        IntArray(fine * down) { i ->
            val v = (i / fine + 0.5f) / down
            val paper = if (v < 0.2f) mix(front, light, v / 0.2f) else mix(light, back, (v - 0.2f) / 0.8f)
            // The wider the line between two leaves, the softer it is: it takes as much light on every screen.
            (if (i % fine == 0) mix(paper, Color(90, 74, 50), 0.0475f * fine) else paper).toArgb()
        },
        fine, down, Bitmap.Config.ARGB_8888,
    )
}.also { pagePictures[fine] = it }

/**
 * Draws the side and the top of a book in [colour] around its front, which is [w] by [h] and has its
 * corner at 0, 0. The eye is [eyeX] to its right, the screen has [density] pixels to the dp. With
 * [leaves] the book shows its cover, not its spine.
 */
internal class BlockDrawing(colour: Color, room: Float, private val w: Float, private val h: Float, private val deep: Float, private val eyeX: Float, density: Float, leaves: Boolean = false) {
    private val placer = Placer()
    private val outline = Path()
    private val seen = BlockShape(Eye(eyeX, 0f), 0f, 0f, w, h, deep)

    // The right side of a book that shows its cover is its leaves. A spine has a cover on either side.
    private val sideColour = if (leaves && seen.toRight) Color(222, 209, 178) else colour
    private fun part(of: Color, bright: Float) = Color(of.red * bright, of.green * bright, of.blue * bright).toArgb()
    private val side = shaded(across(seen.edge, if (seen.edgeBack == seen.edge) seen.edge + 1f else seen.edgeBack, 0f to part(sideColour, 0.62f * room), 1f to part(sideColour, 0.26f * room)))
    private val cover = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = part(colour, 0.70f * room) }
    private val pages = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        // Those of a book that shows its cover lie the other way, too close together to be told apart.
        val picture = pagePicture(if (leaves) 1 else pageFine(density))
        shader = BitmapShader(picture, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(PAGE_DP / picture.width, deep / picture.height) })
        }
        if (room < 1f) colorFilter = veiled(1f, 1f, 1f, room)
    }

    fun draw(canvas: Canvas, eyeY: Float) {
        val block = BlockShape(Eye(eyeX, eyeY), 0f, 0f, w, h, deep)
        canvas.drawPath(outline.around(block.side), side)
        if (!block.topShows) return
        canvas.drawPath(outline.around(block.top), cover)
        val wide = w - 4f
        if (wide > 1f) placer.on(canvas, wide, deep, block.pages) { canvas.drawRect(0f, 0f, wide, deep, pages) }
    }
}

/** The shapes of the ornaments in [row], as their pictures have them. */
@Composable
internal fun rememberSilhouettes(row: LitRow?): (Standing) -> Bitmap? {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current.density
    return remember(row, resources, density) { { item: Standing -> item.kind?.let { OrnamentPictures.get(resources, it, Pass.ROOM, density).asAndroidBitmap() } } }
}
