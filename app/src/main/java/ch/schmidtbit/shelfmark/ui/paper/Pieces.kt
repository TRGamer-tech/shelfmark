package ch.schmidtbit.shelfmark.ui.paper

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import kotlin.math.roundToInt

// The pieces: wood, brass, leather, the open book, rendered by tools/render/library.py, each once by
// day and once at night. How large each is and where one can write on it is in Parts.kt, which the
// packing script writes. Here they are read, tinted, made longer in the middle or repeated.

/** The pictures of every piece, by day and at night. */
private val Pictures: Map<String, IntArray> = mapOf(
    "blind" to intArrayOf(R.drawable.lib_blind_day, R.drawable.lib_blind_night),
    "case_foot" to intArrayOf(R.drawable.lib_case_foot_day, R.drawable.lib_case_foot_night),
    "case_glow" to intArrayOf(R.drawable.lib_case_glow_day, R.drawable.lib_case_glow_night),
    "case_head" to intArrayOf(R.drawable.lib_case_head_day, R.drawable.lib_case_head_night),
    "case_row_0" to intArrayOf(R.drawable.lib_case_row_0_day, R.drawable.lib_case_row_0_night),
    "case_row_1" to intArrayOf(R.drawable.lib_case_row_1_day, R.drawable.lib_case_row_1_night),
    "case_row_2" to intArrayOf(R.drawable.lib_case_row_2_day, R.drawable.lib_case_row_2_night),
    "cat_row_0" to intArrayOf(R.drawable.lib_cat_row_0_day, R.drawable.lib_cat_row_0_night),
    "cat_row_1" to intArrayOf(R.drawable.lib_cat_row_1_day, R.drawable.lib_cat_row_1_night),
    "cat_row_2" to intArrayOf(R.drawable.lib_cat_row_2_day, R.drawable.lib_cat_row_2_night),
    "cat_row_3" to intArrayOf(R.drawable.lib_cat_row_3_day, R.drawable.lib_cat_row_3_night),
    "cat_row_4" to intArrayOf(R.drawable.lib_cat_row_4_day, R.drawable.lib_cat_row_4_night),
    "cat_row_5" to intArrayOf(R.drawable.lib_cat_row_5_day, R.drawable.lib_cat_row_5_night),
    "cat_strip" to intArrayOf(R.drawable.lib_cat_strip_day, R.drawable.lib_cat_strip_night),
    "cat_top_0" to intArrayOf(R.drawable.lib_cat_top_0_day, R.drawable.lib_cat_top_0_night),
    "cat_top_1" to intArrayOf(R.drawable.lib_cat_top_1_day, R.drawable.lib_cat_top_1_night),
    "cat_top_2" to intArrayOf(R.drawable.lib_cat_top_2_day, R.drawable.lib_cat_top_2_night),
    "cat_top_3" to intArrayOf(R.drawable.lib_cat_top_3_day, R.drawable.lib_cat_top_3_night),
    "desk" to intArrayOf(R.drawable.lib_desk_day, R.drawable.lib_desk_night),
    "holder" to intArrayOf(R.drawable.lib_holder_day, R.drawable.lib_holder_night),
    "knob" to intArrayOf(R.drawable.lib_knob_day, R.drawable.lib_knob_night),
    "leather" to intArrayOf(R.drawable.lib_leather_day, R.drawable.lib_leather_night),
    "leather_gold" to intArrayOf(R.drawable.lib_leather_gold_day, R.drawable.lib_leather_gold_night),
    "lying_0" to intArrayOf(R.drawable.lib_lying_0_day, R.drawable.lib_lying_0_night),
    "lying_1" to intArrayOf(R.drawable.lib_lying_1_day, R.drawable.lib_lying_1_night),
    "lying_2" to intArrayOf(R.drawable.lib_lying_2_day, R.drawable.lib_lying_2_night),
    "lying_3" to intArrayOf(R.drawable.lib_lying_3_day, R.drawable.lib_lying_3_night),
    "lying_4" to intArrayOf(R.drawable.lib_lying_4_day, R.drawable.lib_lying_4_night),
    "lying_5" to intArrayOf(R.drawable.lib_lying_5_day, R.drawable.lib_lying_5_night),
    "lying_6" to intArrayOf(R.drawable.lib_lying_6_day, R.drawable.lib_lying_6_night),
    "lying_7" to intArrayOf(R.drawable.lib_lying_7_day, R.drawable.lib_lying_7_night),
    "lying_8" to intArrayOf(R.drawable.lib_lying_8_day, R.drawable.lib_lying_8_night),
    "lying_9" to intArrayOf(R.drawable.lib_lying_9_day, R.drawable.lib_lying_9_night),
    "lying_10" to intArrayOf(R.drawable.lib_lying_10_day, R.drawable.lib_lying_10_night),
    "lying_11" to intArrayOf(R.drawable.lib_lying_11_day, R.drawable.lib_lying_11_night),
    "lying_gold_0" to intArrayOf(R.drawable.lib_lying_gold_0_day, R.drawable.lib_lying_gold_0_night),
    "lying_gold_1" to intArrayOf(R.drawable.lib_lying_gold_1_day, R.drawable.lib_lying_gold_1_night),
    "lying_gold_2" to intArrayOf(R.drawable.lib_lying_gold_2_day, R.drawable.lib_lying_gold_2_night),
    "lying_gold_3" to intArrayOf(R.drawable.lib_lying_gold_3_day, R.drawable.lib_lying_gold_3_night),
    "lying_gold_4" to intArrayOf(R.drawable.lib_lying_gold_4_day, R.drawable.lib_lying_gold_4_night),
    "lying_gold_5" to intArrayOf(R.drawable.lib_lying_gold_5_day, R.drawable.lib_lying_gold_5_night),
    "lying_gold_6" to intArrayOf(R.drawable.lib_lying_gold_6_day, R.drawable.lib_lying_gold_6_night),
    "lying_gold_7" to intArrayOf(R.drawable.lib_lying_gold_7_day, R.drawable.lib_lying_gold_7_night),
    "lying_gold_8" to intArrayOf(R.drawable.lib_lying_gold_8_day, R.drawable.lib_lying_gold_8_night),
    "lying_gold_9" to intArrayOf(R.drawable.lib_lying_gold_9_day, R.drawable.lib_lying_gold_9_night),
    "lying_gold_10" to intArrayOf(R.drawable.lib_lying_gold_10_day, R.drawable.lib_lying_gold_10_night),
    "lying_gold_11" to intArrayOf(R.drawable.lib_lying_gold_11_day, R.drawable.lib_lying_gold_11_night),
    "lying_shadow" to intArrayOf(R.drawable.lib_lying_shadow_day, R.drawable.lib_lying_shadow_night),
    "marker" to intArrayOf(R.drawable.lib_marker_day, R.drawable.lib_marker_night),
    "open_body" to intArrayOf(R.drawable.lib_open_body_day, R.drawable.lib_open_body_night),
    "open_top" to intArrayOf(R.drawable.lib_open_top_day, R.drawable.lib_open_top_night),
    "press" to intArrayOf(R.drawable.lib_press_day, R.drawable.lib_press_night),
    "ribbon" to intArrayOf(R.drawable.lib_ribbon_day, R.drawable.lib_ribbon_night),
    "rim" to intArrayOf(R.drawable.lib_rim_day, R.drawable.lib_rim_night),
    "seal" to intArrayOf(R.drawable.lib_seal_day, R.drawable.lib_seal_night),
    "side_left" to intArrayOf(R.drawable.lib_side_left_day, R.drawable.lib_side_left_night),
    "side_right" to intArrayOf(R.drawable.lib_side_right_day, R.drawable.lib_side_right_night),
    "tack" to intArrayOf(R.drawable.lib_tack_day, R.drawable.lib_tack_night),
    "year_case" to intArrayOf(R.drawable.lib_year_case_day, R.drawable.lib_year_case_night),
    "year_panel" to intArrayOf(R.drawable.lib_year_panel_day, R.drawable.lib_year_panel_night),
)

/** The names of the pieces there are pictures for, for the tests. */
internal val pictured: Set<String> get() = Pictures.keys

/** How much stays as it is at the left and at the right of a piece whose middle gets longer or shorter. */
private val Ends: Map<String, Pair<Float, Float>> = mapOf(
    "holder" to (24f to 24f),
    "press" to (16f to 16f),
    "leather" to (28f to 28f),
    "leather_gold" to (28f to 28f),
    "open_top" to (60f to 40f),
    "open_body" to (60f to 40f),
)

/** Pieces that close at their upper and lower edge go on downwards, the rim sideways, the desk both ways. */
private val GoOnDown = setOf("side_left", "side_right", "year_panel", "open_body", "desk")
private val GoOnAcross = setOf("rim", "desk")

/** What is solid of the things one presses, without their shadow: this is what gives way. */
private val Bodies: Map<String, Place> = mapOf(
    "holder" to Place(1f, 6f, 163f, 51.6f),
    "press" to Place(5f, 6f, 121f, 29.6f),
    "leather" to Place(7f, 9.5f, 203f, 56f),
    "leather_gold" to Place(7f, 9.5f, 203f, 56f),
    "knob" to Place(4f, 4f, 46f, 46f),
)

// ---- the pictures ----

/**
 * The pictures of the pieces, each decoded once, as fine as it is drawn: never in a frame, never
 * for a piece that comes back. What is not on the screen any more goes when there is too much of it.
 */
internal object Pieces {
    private const val KEEP_BYTES = 32 * 1024 * 1024

    private data class Key(@param:DrawableRes val picture: Int, val target: Int)

    /** How many pixels wide each picture comes, as far as it was asked. */
    private val comes = HashMap<Int, Int>()

    private val kept = object : LruCache<Key, Bitmap>(KEEP_BYTES) {
        override fun sizeOf(key: Key, value: Bitmap) = value.allocationByteCount
    }

    /** How many were decoded so far, for the tests. */
    @Volatile var decoded = 0
        private set

    /** The picture of the piece called [name] for a place that has [px] pixels to the dp. It is never made larger than it comes: the screen does that. */
    fun get(resources: Resources, name: String, night: Boolean, px: Float): Bitmap {
        val picture = Pictures.getValue(name)[if (night) 1 else 0]
        return get(resources, picture, Parts.getValue(name).width, px)
    }

    fun get(resources: Resources, texture: Texture, px: Float): Bitmap = get(resources, texture.picture, PAPER_WIDE, px)

    /** A small picture that is repeated as it comes: the grain of leather, the worn places of a stamp. Everything that wears it shares one. */
    fun tile(resources: Resources, @DrawableRes picture: Int): Bitmap = ownWidth(resources, picture).let { keep(resources, picture, it, it) }

    private fun get(resources: Resources, @DrawableRes picture: Int, width: Float, px: Float): Bitmap {
        val own = ownWidth(resources, picture)
        val asked = (width * px).roundToInt()
        // On a screen that is less fine than the picture it is made as small as it is drawn while it is read.
        return keep(resources, picture, own, if (asked < own * 0.97f) asked else own)
    }

    private fun keep(resources: Resources, @DrawableRes picture: Int, own: Int, target: Int): Bitmap {
        val key = Key(picture, target)
        synchronized(kept) { kept[key] }?.let { return it }
        val image = decode(resources, picture, own, target)
        return synchronized(kept) { kept[key] ?: image.also { kept.put(key, it) } }
    }

    private fun ownWidth(resources: Resources, @DrawableRes picture: Int): Int = synchronized(comes) { comes.getOrPut(picture) { widthOf(resources, picture) } }

    private fun widthOf(resources: Resources, @DrawableRes picture: Int): Int =
        BitmapFactory.Options().apply {
            inScaled = false
            inJustDecodeBounds = true
            BitmapFactory.decodeResource(resources, picture, this)
        }.outWidth

    private fun decode(resources: Resources, @DrawableRes picture: Int, own: Int, target: Int): Bitmap {
        decoded++
        val options = BitmapFactory.Options().apply {
            inScaled = target != own
            if (inScaled) {
                inDensity = own
                inTargetDensity = target
            }
        }
        return BitmapFactory.decodeResource(resources, picture, options)
    }

    /** Reads what a page is made of before it opens, away from the main thread, so that no frame waits for it. */
    fun prepare(resources: Resources, names: Collection<String>, night: Boolean, px: Float) = names.forEach { get(resources, it, night, px) }

    /** How much of it is kept now. */
    val bytes: Int get() = synchronized(kept) { kept.size() }

    /** Lets everything go. What is on the screen has its pictures by itself. */
    fun forget() {
        synchronized(kept) { kept.evictAll() }
        decoded = 0
    }
}

/** A tile of paper is this wide and this high. */
internal const val PAPER_WIDE = 360f

// ---- drawing ----

/** What multiplies a white [part] so that all of it together has this [colour]. Its shadow stays a shadow. */
private fun tinting(part: Part, night: Boolean, colour: Color): ColorFilter {
    val (r, g, b) = (if (night) part.night else part.day) ?: listOf(1f, 1f, 1f)
    return ColorMatrixColorFilter(
        floatArrayOf(
            colour.red / r, 0f, 0f, 0f, 0f,
            0f, colour.green / g, 0f, 0f, 0f,
            0f, 0f, colour.blue / b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

/** Leather and silk do not simply take on a colour (see [Finish]). */
private fun filterOf(name: String, part: Part, night: Boolean, tint: Color): ColorFilter = when (name) {
    "leather" -> tinting(part, night, Finish.leather(night).of(tint) / GRAIN_LIGHT)
    "ribbon" -> tinting(part, night, Finish.silk(night).of(tint))
    else -> tinting(part, night, tint)
}

private operator fun Color.div(by: Float) = Color((red / by).coerceAtMost(1f), (green / by).coerceAtMost(1f), (blue / by).coerceAtMost(1f))

/**
 * The grain of leather, the one the spines of the books have: on a white piece it is hardly seen, so it is laid over it once more, this strong. What it
 * takes of the light on average is given to the colour beforehand.
 */
private const val GRAIN_STRONG = 0.5f
private const val GRAIN_LIGHT = 1f - GRAIN_STRONG * 0.152f

/** A tile of it is this wide, and the corners of the label are this round. */
private const val GRAIN_TILE = 40f
private const val LEATHER_ROUND = 7.5f

private class Grain(resources: Resources, private val px: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        val tile = Pieces.tile(resources, R.drawable.shelf_spine_leather)
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(GRAIN_TILE * px / tile.width, GRAIN_TILE * px / tile.width) }) }
        val rest = (1f - GRAIN_STRONG) * 255f
        colorFilter = ColorMatrixColorFilter(floatArrayOf(GRAIN_STRONG, 0f, 0f, 0f, rest, 0f, GRAIN_STRONG, 0f, 0f, rest, 0f, 0f, GRAIN_STRONG, 0f, rest, 0f, 0f, 0f, 1f, 0f))
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    }
    private val place = RectF()

    fun draw(canvas: Canvas, w: Float, part: Part) {
        val pad = part.places.getValue("pad")
        place.set(pad.left * px, pad.top * px, w - (part.width - pad.right) * px, pad.bottom * px)
        canvas.drawRoundRect(place, LEATHER_ROUND * px, LEATHER_ROUND * px, paint)
    }
}

/** A piece called [name] ready to be drawn, [px] pixels to one of its dp. [over] is laid on it in place of a tint. */
internal class PieceDrawing(resources: Resources, private val name: String, night: Boolean, tint: Color, private val px: Float, over: ColorFilter? = null) {
    private val part = Parts.getValue(name)
    private val picture = Pieces.get(resources, name, night, px)

    /** Pixels of the picture to one dp of the piece. */
    private val fine = picture.width / part.width
    private val filter = if (tint == Color.Unspecified) over else filterOf(name, part, night, tint)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter }
    private val grain = if (name == "leather") Grain(resources, px) else null
    private val from = Rect()
    private val to = RectF()

    /** From where to where of the piece goes from where to where of a place [w] pixels wide. */
    private inline fun slices(w: Float, draw: (srcFrom: Float, srcTo: Float, dstFrom: Float, dstTo: Float) -> Unit) {
        val ends = Ends[name]
        if (ends == null || w <= (ends.first + ends.second) * px) return draw(0f, part.width, 0f, w)
        val (left, right) = ends
        draw(0f, left, 0f, left * px)
        draw(left, part.width - right, left * px, w - right * px)
        draw(part.width - right, part.width, w - right * px, w)
    }

    /** For a piece that goes on: paint with the slice of it, which begins at [along] and [down]. */
    private fun going(w: Float, along: Float, down: Float): List<Pair<Paint, RectF>> {
        val all = ArrayList<Pair<Paint, RectF>>(3)
        fun slice(srcFrom: Float, scale: Float, dstFrom: Float, dstTo: Float) {
            val shader = BitmapShader(picture, if (name in GoOnAcross) Shader.TileMode.REPEAT else Shader.TileMode.CLAMP, if (name in GoOnDown) Shader.TileMode.REPEAT else Shader.TileMode.CLAMP)
            shader.setLocalMatrix(
                Matrix().apply {
                    setScale(scale, px * part.height / picture.height)
                    postTranslate(dstFrom - srcFrom * fine * scale + along, down)
                },
            )
            all += Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader; colorFilter = filter } to RectF(dstFrom, 0f, dstTo, 0f)
        }
        if (name in GoOnAcross) slice(0f, px / fine, 0f, w)
        else slices(w) { srcFrom, srcTo, dstFrom, dstTo -> slice(srcFrom, (dstTo - dstFrom) / ((srcTo - srcFrom) * fine), dstFrom, dstTo) }
        return all
    }

    private var ready: Pair<Triple<Float, Float, Float>, List<Pair<Paint, RectF>>>? = null

    /** Draws it into a place [w] by [h]. One that goes on begins [along] and [down] from the corner. */
    fun draw(canvas: Canvas, w: Float, h: Float, along: Float = 0f, down: Float = 0f) {
        if (name in GoOnDown || name in GoOnAcross) {
            val where = Triple(w, along, down)
            val (_, slices) = ready?.takeIf { it.first == where } ?: (where to going(w, along, down)).also { ready = it }
            slices.forEach { (paint, place) -> canvas.drawRect(place.left, 0f, place.right, h, paint) }
            return
        }
        slices(w) { srcFrom, srcTo, dstFrom, dstTo ->
            from.set((srcFrom * fine).roundToInt(), 0, (srcTo * fine).roundToInt(), picture.height)
            to.set(dstFrom, 0f, dstTo, h)
            canvas.drawBitmap(picture, from, to, paint)
        }
        grain?.draw(canvas, w, part)
    }

    /** The same while it is pressed: what is solid of it moves [by] pixels down, onto its shadow, which stays where it is. */
    fun drawPressed(canvas: Canvas, w: Float, h: Float, by: Float) {
        val body = Bodies[name] ?: return draw(canvas, w, h)
        val right = w - (part.width - body.right) * px
        val around = canvas.save()
        canvas.clipOutRect(body.left * px, body.top * px, right, body.bottom * px)
        draw(canvas, w, h)
        canvas.restoreToCount(around)
        val moved = canvas.save()
        canvas.translate(0f, by)
        canvas.clipRect(body.left * px, body.top * px, right, body.bottom * px)
        draw(canvas, w, h)
        canvas.restoreToCount(moved)
    }
}

/** How far a thing gives way when it is pressed. */
internal const val GIVES_DP = 1f

/**
 * Lays a piece behind what is drawn here, over all of its size, [scale] times as large as it is. A place that is wider
 * than the piece gets one whose middle is longer, one that is higher gets it again and again, where the piece is made
 * for that. White pieces take on the colour [tint]. With [over] another piece of the same size lies on it, untinted.
 * While it is [pressed] it gives way.
 */
@Composable
fun Modifier.piece(name: String, tint: Color = Color.Unspecified, scale: Float = 1f, over: String? = null, pressed: () -> Boolean = { false }): Modifier {
    val resources = LocalContext.current.resources
    val night = byNight()
    val px = LocalDensity.current.density * scale
    val drawings = remember(resources, night, px, name, tint, over) {
        listOfNotNull(PieceDrawing(resources, name, night, tint, px), over?.let { PieceDrawing(resources, it, night, Color.Unspecified, px) })
    }
    return drawWithCache {
        onDrawBehind {
            drawIntoCanvas { canvas ->
                val down = pressed()
                drawings.forEach { if (down) it.drawPressed(canvas.nativeCanvas, size.width, size.height, GIVES_DP.dp.toPx()) else it.draw(canvas.nativeCanvas, size.width, size.height) }
            }
        }
    }
}

/** One piece at its size, [scale] times as large. White ones take on the colour [tint]. */
@Composable
fun Piece(name: String, modifier: Modifier = Modifier, tint: Color = Color.Unspecified, scale: Float = 1f, over: String? = null) {
    val part = Parts.getValue(name)
    Spacer(modifier.size((part.width * scale).dp, (part.height * scale).dp).piece(name, tint, scale, over))
}

// ---- furniture ----

/** On a label the letters of the reader's size grow up to this much: it is as large as it is. */
internal const val LARGEST_TYPE = 1.3f

/** Furniture is drawn at one scale, all of it: as wide as the screen, up to this much larger than on a screen of 360. */
private const val LARGEST_FURNITURE = 1.25f

/** Whether what is drawn already stands on a piece of furniture, whose measures are larger than the others. */
private val LocalOnFurniture = staticCompositionLocalOf { false }

/** How much larger furniture is than on a screen of 360: all of it by the same, so that every piece fits every other. */
@Composable
fun furnitureScale(): Float {
    if (LocalOnFurniture.current) return 1f
    val width = LocalWindowInfo.current.containerSize.width / LocalDensity.current.density
    return if (width <= 0f) 1f else (width / 360f).coerceAtMost(LARGEST_FURNITURE)
}

/** Everything in it is measured in the measures of the furniture: its dp and its letters grow with [scale]. */
@Composable
fun OnFurniture(scale: Float = furnitureScale(), content: @Composable () -> Unit) {
    val here = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(here.density * scale, here.fontScale.coerceAtMost(LARGEST_TYPE)),
        LocalOnFurniture provides true,
        content = content,
    )
}

/** What stands on a piece of furniture finds its place there by name. */
@Stable
class FurnitureScope internal constructor(val part: Part, box: BoxScope) : BoxScope by box {
    /** Exactly on the place called [name] (see Parts.kt). */
    fun Modifier.at(name: String): Modifier = at(part.places.getValue(name))

    fun Modifier.at(place: Place): Modifier = offset(place.left.dp, place.top.dp).size((place.right - place.left).dp, (place.bottom - place.top).dp)
}

/** A whole piece of furniture and what stands on it, [scale] times as large as on a screen of 360. */
@Composable
fun Furniture(name: String, modifier: Modifier = Modifier, tint: Color = Color.Unspecified, scale: Float = furnitureScale(), content: @Composable FurnitureScope.() -> Unit = {}) {
    val part = Parts.getValue(name)
    Box(modifier) {
        OnFurniture(scale) {
            Box(Modifier.size(part.width.dp, part.height.dp).piece(name, tint)) { FurnitureScope(part, this).content() }
        }
    }
}
