package ch.schmidtbit.shelfmark.ui.components

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// The light of the shelf: pure functions and numbers, the same as on the website (light.js in
// tools/render/reference, tested against light-cases.json there). A candle, a lamp, the old
// computer, the fairy lights and the fireworks light what stands around them. How a light looks on
// a surface is worked out per point (LightWork.kt), away from the main thread and only when the
// shelf or a light changes, and kept as a picture. Lengths are in dp, x to the right, y down and z
// towards the reader: the front of the bookcase is z = 0, the wall behind it z = -186.

// ---- the space ----

/** How deep the bookcase is, and how far in front of it the eye is: 1.7 metres, as one dp is 1.45 millimetres. */
internal const val CASE_DEPTH = 186f
internal const val EYE_AWAY = 1192f

/** Books and ornaments stand this far back from the front edge of their board, and a book is this deep. */
internal const val STAND_BACK = 18f
internal const val BOOK_DEPTH = 97f

/** Where the eye is, in the plane of the front of the bookcase. */
@Immutable
internal data class Eye(val x: Float, val y: Float)

/** Seen from the eye, something at depth [z] shrinks towards the eye by this factor. */
internal fun scaleAt(z: Float): Float = EYE_AWAY / (EYE_AWAY - z)

/** Where the point ([x], [y], [z]) is seen from [eye]. */
internal fun project(eye: Eye, x: Float, y: Float, z: Float): Offset {
    val s = scaleAt(z)
    return Offset(eye.x + (x - eye.x) * s, eye.y + (y - eye.y) * s)
}

// ---- how much light ----

/** How much brighter light makes a surface: one that gets L more light than the room gives is 1 + [GAIN] x L times as bright. */
internal const val GAIN = 2.2f

/** No light picture is stronger than this, so that white never burns out. */
internal const val LIGHT_CEILING = 0.74f

/** What color-dodge needs to brighten a surface as [light] does. */
internal fun gain(light: Float): Float = minOf(LIGHT_CEILING, 1f - 1f / (1f + GAIN * max(0f, light)))

/** How much light reaches a surface [r] away from a light that reaches [far]. */
internal fun falloff(r: Float, far: Float): Float = (1f + (r / far) * (r / far)).pow(-1.5f)

/** What a light is, for where it arrives. */
internal enum class LightKind {
    /** A flame, and the screen of the old computer. */
    BARE,

    /** A lamp: its shade cuts its light into a cone up and one down. */
    SHADED,

    /** A bulb of the fairy lights. */
    BULB,

    /** A burst of the fireworks, between the wall and the books. */
    FIRE,

    /** The light of a burst that the room behind the reader throws back. */
    BOUNCE,
}

/** The colour of a light, each part from 0 to 1. */
@Immutable
internal data class LightColour(val r: Float, val g: Float, val b: Float) {
    /** This light, [k] as strong, as a colour to tint a picture with. */
    fun tint(k: Float): Color = Color((r * k).coerceIn(0f, 1f), (g * k).coerceIn(0f, 1f), (b * k).coerceIn(0f, 1f))
}

/** A light at a point in space. [at] is its place among the things of its row, for one that stands there. */
@Immutable
internal data class LightSource(
    val x: Float, val y: Float, val z: Float, val far: Float,
    val colour: LightColour, val k: Float, val kind: LightKind, val at: Int = -1,
)

/** How far a glint has to turn to the eye to be seen at all, for every shine from 0 to 255: saves working out those that are not. */
private val GlintFrom = FloatArray(256) { i -> exp(-9f / (6f + 70f * i / 255f)) }

/**
 * One point of a surface under one light: [out] gets how much of the light comes back dull,
 * coloured by the surface, and how much as a glint towards the [eye]. The point is at ([px], [py],
 * [pz]), its unit normal ([nx], [ny], [nz]), and it shines [shine], from 0 to 1.
 */
internal fun lightAt(
    px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, shine: Float,
    light: LightSource, eye: Eye, out: FloatArray,
) {
    var lx = light.x - px
    var ly = light.y - py
    var lz = light.z - pz
    val r2 = lx * lx + ly * ly + lz * lz
    val r = max(sqrt(r2), 1e-3f)
    lx /= r
    ly /= r
    lz /= r
    val q = 1f + r2 / (light.far * light.far)
    val f = 1f / (q * sqrt(q))
    val d = nx * lx + ny * ly + nz * lz
    out[0] = max(0f, (d + 0.06f) / 1.06f) * f
    out[1] = 0f
    val strength = shine * shine * f * 2.2f
    if (d <= 0f || strength < 0.0005f) return
    var hx = eye.x - px
    var hy = eye.y - py
    var hz = EYE_AWAY - pz
    val e = sqrt(hx * hx + hy * hy + hz * hz)
    hx = hx / e + lx
    hy = hy / e + ly
    hz = hz / e + lz
    val s = (nx * hx + ny * hy + nz * hz) / max(sqrt(hx * hx + hy * hy + hz * hz), 1e-3f)
    if (s <= GlintFrom[(shine * 255f).toInt().coerceIn(0, 255)]) return
    out[1] = strength * exp((6f + 70f * shine) * ln(minOf(1f, s)))
}

// ---- what stands on a board, and where light gets to ----

/**
 * Something that stands on a board: a book by its spine ([spine]), a book or a cover that shows its
 * front, or an ornament ([kind]). [x] is from the left edge of the screen. [lean] is how many
 * degrees it leans to the left, on its lower left corner, and [deep] how far back it reaches. A
 * book that is [away] is only an outline of itself: light goes through it.
 */
@Immutable
internal data class Standing(
    val x: Float, val w: Float, val h: Float,
    val kind: OrnamentKind? = null, val spine: SpineFace? = null, val lean: Float = 0f, val away: Boolean = false, val deep: Float = BOOK_DEPTH,
) {
    val right: Float get() = x + w
    val middle: Float get() = x + w / 2f
    val isBook: Boolean get() = kind == null

    /** Whether light has to go around it: a book, and a tall ornament for what is on the wall behind. */
    val blocks: Boolean get() = !away && (isBook || h > LOW_DP)
}

/** Ornaments up to this height do not keep light from the wall, and nothing this low keeps it from its neighbours. */
internal const val LOW_DP = 60f

/**
 * The part of the wall that a light at [light] sees between and over the [items] beside it: the
 * outline of its wedge, from the board at [foot] up to the [ceiling], between [left] and [right].
 */
internal fun sees(light: Offset, items: List<Standing>, left: Float, right: Float, ceiling: Float, foot: Float): List<Offset> {
    fun side(dir: Int): List<Offset> {
        val edge = if (dir < 0) left else right
        val near = items.filter { if (dir < 0) it.right <= light.x + 1f else it.x >= light.x - 1f }.sortedBy { dir * it.x }
        val first = near.firstOrNull() ?: return listOf(Offset(edge, foot), Offset(edge, ceiling))
        val points = mutableListOf(Offset(if (dir < 0) first.right else first.x, foot))
        // Outwards from the light, the steepest edge so far is the one it just looks over.
        var steep = Float.NEGATIVE_INFINITY
        for (item in near) {
            val top = foot - item.h
            for (x in if (dir < 0) floatArrayOf(item.right, item.x) else floatArrayOf(item.x, item.right)) {
                val slope = (light.y - top) / max(1f, abs(x - light.x))
                if (slope > steep) {
                    steep = slope
                    points += Offset(x, top)
                }
            }
        }
        val y = light.y - steep * abs(edge - light.x)
        if (y < ceiling) {
            points += Offset(light.x + dir * (light.y - ceiling) / steep, ceiling)
        } else {
            points += Offset(edge, y)
            points += Offset(edge, ceiling)
        }
        return points
    }
    return side(-1) + side(1).reversed()
}

/** A thing on the floor of a compartment, seen from above: from [x0] to [x1], and from [d0] to [d1] behind the front edge. */
@Immutable
internal data class Footprint(val x0: Float, val x1: Float, val d0: Float, val d1: Float)

/** Where a thing stands on the floor: a book all of its depth, an ornament the middle of it. */
internal fun Standing.footprint(): Footprint =
    if (isBook) Footprint(x, right, STAND_BACK, STAND_BACK + deep)
    else Footprint(x + w * 0.12f, x + w * 0.88f, STAND_BACK + 6f, STAND_BACK + 6f + minOf(44f, w * 0.7f))

/**
 * The shadows of [boxes] on the floor, seen from above: x and depth, 0 the front edge. Each box
 * throws the quads that its four sides cut out of the light at [light], [far] long. Every quad runs
 * the same way round, so that together they are one shape without holes.
 */
internal fun shadows(light: Offset, boxes: List<Footprint>, far: Float = 700f): List<List<Offset>> = boxes.flatMap { b ->
    val corners = listOf(Offset(b.x0, b.d0), Offset(b.x1, b.d0), Offset(b.x1, b.d1), Offset(b.x0, b.d1))
    fun away(p: Offset): Offset {
        val dx = p.x - light.x
        val dy = p.y - light.y
        val length = hypot(dx, dy).takeIf { it > 0f } ?: 1f
        return Offset(p.x + dx / length * far, p.y + dy / length * far)
    }
    corners.indices.map { i ->
        val p = corners[i]
        val q = corners[(i + 1) % 4]
        listOf(p, q, away(q), away(p)).turning()
    } + listOf(corners.turning())
}

/** These points in the order that turns to the right on the screen. */
private fun List<Offset>.turning(): List<Offset> {
    var area = 0f
    forEachIndexed { i, p -> this[(i + 1) % size].let { q -> area += p.x * q.y - q.x * p.y } }
    return if (area < 0f) reversed() else this
}

// ---- what gives light ----

private val FlameColour = LightColour(1f, 0.64f, 0.33f)
private val LampColours = LightColour(1f, 0.78f, 0.52f)
private val ScreenColour = LightColour(0.42f, 1f, 0.52f)

/** A light stands a little higher than its picture says, as its foot is a little back on the board. */
internal const val LIGHT_HIGHER_DP = 6f

/**
 * The light that ornament [kind] gives, standing with its left edge at [x] on a floor at [floor],
 * [counts] of its strength, or null for one that gives none. [at] is its place in its row.
 */
internal fun lampOf(kind: OrnamentKind, at: Int, x: Float, floor: Float, counts: Float): LightSource? {
    val spec = ornamentSpec(kind)
    fun light(point: Offset, z: Float, far: Float, colour: LightColour, k: Float, of: LightKind) =
        LightSource(x + point.x, floor - spec.height + point.y - LIGHT_HIGHER_DP, z, far, colour, k * counts, of, at)
    return when (kind) {
        OrnamentKind.CANDLE -> light(spec.flame, 6f, 150f, FlameColour, 1.35f, LightKind.BARE)
        OrnamentKind.LAMP -> light(spec.bulb, 6f, 160f, LampColours, 1.25f, LightKind.SHADED)
        OrnamentKind.COMPUTER -> light(spec.screen, 34f, 74f, ScreenColour, 0.75f, LightKind.BARE)
        else -> null
    }
}

/** What stands on one board of a bookcase [width] wide. */
@Immutable
internal data class LitRow(val items: List<Standing>, val width: Float) {
    /** The things that give light, by their place in the row. */
    val lit: List<Int> = items.indices.filter { items[it].kind?.let { kind -> ornamentSpec(kind).own != null } == true }

    /** The light of the thing at [at], on a floor at [floor]. */
    fun lamp(at: Int, floor: Float, counts: Float): LightSource = lampOf(items[at].kind!!, at, items[at].x, floor, counts)!!

    /** A flame is never still: what it lights follows it. */
    fun flame(at: Int): Boolean = items[at].kind == OrnamentKind.CANDLE
}

/** Whether a book stands between a light at [x] and [item], so that none of it gets there. */
internal fun LitRow.hides(x: Float, item: Standing): Boolean =
    items.any { it !== item && it.isBook && !it.away && it.h > LOW_DP && if (x < item.middle) it.x > x && it.x < item.x else it.x < x && it.x > item.x }

/** How strongly the light of [lamp] falls on the ornament [item], from 0 to 1. */
internal fun lightOn(item: Standing, lamp: LightSource): Float =
    minOf(1f, lamp.k * 0.85f * falloff(max(0f, abs(item.middle - lamp.x) - item.w / 2f), 62f))

// ---- the room ----

/** How bright the room is that the bookcase stands in: a veil of [Night], one less this, lies over its wood, its books and its ornaments. */
internal fun roomLight(wallDark: Boolean, night: Boolean): Float = when {
    // The lights are off, it is midnight: the fireworks light the room.
    night -> 0.48f
    wallDark -> 0.78f
    else -> 1f
}

/** The dark of a room at night. */
internal val Night = Color(6, 7, 16)

/** How much of [Night] lies over the wall itself while there are fireworks. */
internal fun nightOnWall(wallDark: Boolean): Float = if (wallDark) 0.30f else 0.60f

/** In daylight a candle does little: on a light wall every light counts this much. */
internal fun lampsCount(wallDark: Boolean, night: Boolean): Float = if (wallDark || night) 1f else 0.32f

/** This colour of something in the bookcase, in a room [room] bright. */
internal fun Color.inRoom(room: Float): Color = if (room >= 1f) this else mix(this, Night, 1f - room).copy(alpha = alpha)

/** Whether there are fireworks behind the shelves, so that the room is dark. */
@Composable
internal fun isNight(): Boolean = LocalFireworks.current != null

@Composable
internal fun roomLight(): Float = roomLight(LocalWall.current.dark, isNight())

// ---- how strong a light is at a moment ----

/** The most a flame gives, of what it gives on average. The picture of what it lights is worked out this strong. */
internal const val FLICKER_MAX = 1.10f

/** How often a flame dips, at the most once in this many seconds, for how long and how far. */
private const val DIP_EVERY_S = 6.7f
private const val DIP_S = 0.25f
private const val DIP_DEPTH = 0.18f

/**
 * How strongly a flame burns [t] seconds on, 1 on average: two uneven waves, and now and then a
 * dip to 0.82 over a quarter of a second. [seed] gives every candle a life of its own.
 */
internal fun flicker(t: Float, seed: Int): Float {
    val turn = (seed and 0xff) * 0.7f
    val waves = 1f + 0.06f * sin(2f * PI.toFloat() * t / 2.3f + turn) + 0.04f * sin(2f * PI.toFloat() * t / 0.47f + 1.7f * turn)
    val shifted = t + turn
    val number = (shifted / DIP_EVERY_S).toInt()
    val begins = number * DIP_EVERY_S + 1f + 4f * (number * 0.618034f % 1f)
    val into = (shifted - begins) / DIP_S
    val dip = if (into in 0f..1f) sin(PI.toFloat() * into).let { it * it } else 0f
    return waves * (1f - DIP_DEPTH * dip)
}

/** How the lights come up when a shelf appears, from 0 to 1, once its books have found their place. Read it while drawing. */
internal val LocalLightUp = staticCompositionLocalOf<() -> Float> { { 1f } }

/** How strong the light of the thing at [at] in [row] is, at each moment, from 0 to 1. A lamp and a screen are steady: theirs never changes. */
@Composable
internal fun strengthOf(row: LitRow, at: Int): () -> Float {
    val time = LocalShelfTime.current
    val up = LocalLightUp.current
    val motion = LocalMotion.current
    val flame = row.flame(at)
    val seed = at + row.items[at].x.toInt()
    return remember(flame, seed, time, up, motion) {
        when {
            !flame -> up
            motion -> { -> up() * flicker(time(), seed) / FLICKER_MAX }
            else -> { -> up() / FLICKER_MAX }
        }
    }
}

// ---- pictures of light, laid over the shelf ----

/** Counts what the shelf does again, for the tests that hold it to doing nothing twice. */
internal object ShelfStats {
    /** How often the light of a compartment was worked out, and how many are being worked out now, or a wall is being read. */
    val worked = AtomicInteger()

    /** How often that was done on the main thread, which has frames to draw: never. */
    @Volatile var workedOnMain = 0
    val working = AtomicInteger()

    /** How often a layer of light was drawn, and how often the strength of one was set. */
    @Volatile var lightsDrawn = 0
    @Volatile var strengthsSet = 0

    /** How many compartments had their shades blurred. */
    val shaded = AtomicInteger()

    /** How often a picture of a whole wall was read where frames are drawn: never. */
    @Volatile var wallsOnMain = 0

    /** How often the clock of the shelf has ticked. */
    @Volatile var ticks = 0

    /** How often a compartment, a spine, a cover or an ornament was composed. */
    @Volatile var composed = 0

    /** How many spines had their words set, on the screen and for their relief, and how often text was laid out for that. */
    val wordsSet = AtomicInteger()
    val wordsLaid = AtomicInteger()

    /** How many of them were laid out where frames are drawn. */
    @Volatile var wordsOnMain = 0

    /** How many line calls the fireworks took in one frame, at the most. */
    @Volatile var lineCalls = 0
}

/**
 * How the pictures of light are laid over what they light: with this [blend] ([frame] is what it is
 * called before Android 10), [share] of their strength, and lifted where the blend wants them lighter
 * than they are worked out.
 */
internal class LightMix private constructor(val blend: BlendMode, val share: Float, private val frame: PorterDuff.Mode?, lifted: Boolean = false) {
    /** What makes no light, black, becomes the middle grey that overlay leaves alone, and light what is above it. */
    private val lift: FloatArray? = if (lifted) floatArrayOf(0.8f, 0f, 0f, 0f, 127.5f, 0f, 0.8f, 0f, 0f, 127.5f, 0f, 0f, 0.8f, 0f, 127.5f, 0f, 0f, 0f, 1f, 0f) else null

    /** For a layer of light. */
    val filter: ColorFilter? = lift?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }

    /** The same for a picture of light that is drawn with a [paint]. */
    fun on(paint: Paint) {
        if (frame != null) paint.xfermode = PorterDuffXfermode(frame) else if (Build.VERSION.SDK_INT >= 29) paint.blendMode = android.graphics.BlendMode.COLOR_DODGE
        lift?.let { paint.colorFilter = ColorMatrixColorFilter(it) }
    }

    companion object {
        /**
         * The one place that decides it. Android 10 and newer brighten with color-dodge, which gives
         * everything more of its own colour, as light does. Android 9 has no dodge, but overlay, which
         * does so up to twice as light. Android 8 draws overlay only without the help of the graphics
         * chip; there is screen, which adds white, and so there is little of it.
         */
        fun of(sdk: Int): LightMix = when {
            sdk >= 29 -> LightMix(BlendMode.ColorDodge, 1f, frame = null)
            sdk == 28 -> LightMix(BlendMode.Overlay, 1f, PorterDuff.Mode.OVERLAY, lifted = true)
            else -> LightMix(BlendMode.Screen, 0.35f, PorterDuff.Mode.SCREEN)
        }

        /** The one of this phone. */
        val here: LightMix = of(Build.VERSION.SDK_INT)
    }
}
