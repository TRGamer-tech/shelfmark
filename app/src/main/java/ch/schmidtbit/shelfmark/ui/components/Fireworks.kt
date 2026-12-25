package ch.schmidtbit.shelfmark.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// The fireworks of the New Year (see tools/render/reference and "The festive season" in
// supabase/README.md). They are real shells, computed and not drawn: stars leave the middle of a
// burst evenly over a ball and are slowed by the air while they fall, and where a star is follows
// from a formula, so nothing is remembered from frame to frame. They burst inside the bookcase, close
// to the wall and behind the books, and light all of it (see Lights.kt). Measures are in dp.

// ---- one shell ----

/** The three kinds of shell, with the numbers of light-cases.json. */
internal enum class Shell(
    val stars: Int, val speed: Float, val drag: Float, val fall: Float, val burn: Float,
    /** Every star draws a trail this many seconds long, in [pieces] pieces. */
    val tail: Float, val pieces: Int,
    val from: LightColour, val to: LightColour, val width: Float, val spread: Float,
    /** The youngest pieces of a trail that also have a wide, faint glow around them. */
    val glowing: Int,
) {
    /** Gold, with long trails that hang down like the boughs on the wall. */
    WILLOW(84, 205f, 1.75f, 62f, 3.4f, 1.05f, 12, of255(255, 226, 160), of255(232, 128, 40), 1.15f, 0.10f, 4),

    /** A red ball. */
    PEONY(110, 330f, 2.7f, 46f, 1.7f, 0.20f, 4, of255(255, 246, 238), of255(255, 52, 62), 1.7f, 0.05f, 2),

    /** Silver that turns blue. */
    CROWN(90, 300f, 2.35f, 50f, 2.3f, 0.50f, 8, of255(240, 248, 255), of255(96, 170, 255), 1.3f, 0.06f, 2),
    ;

    /** How many line calls one burst takes: one for each age of the trails, and one for each that glows. */
    val calls: Int get() = pieces + glowing

    /** The colour of its light on everything around it. */
    val light: LightColour by lazy { mixed(from, to, 0.55f) }

}

private fun of255(r: Int, g: Int, b: Int) = LightColour(r / 255f, g / 255f, b / 255f)

internal fun mixed(a: LightColour, b: LightColour, t: Float) = LightColour(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t)

private fun LightColour.toColour(alpha: Float) = Color(r, g, b, alpha.coerceIn(0f, 1f))

/** How long the light of a burst takes to come up, in seconds. */
internal const val RISE_S = 0.09f

/** The light of a burst [t] seconds after it began. */
internal fun glow(shell: Shell, t: Float): Float =
    if (t < 0f) 0f else minOf(1f, t / RISE_S) * (0.45f * exp(-7f * t) + 0.55f * (1f - t / shell.burn).coerceAtLeast(0f).pow(1.35f))

/** How far a star has come after [t] seconds, for every dp a second it left with: the air slows it. */
internal fun flown(shell: Shell, t: Float): Float = (1f - exp(-shell.drag * t)) / shell.drag

/** How far a star has fallen after [t] seconds, in dp. */
internal fun fallen(shell: Shell, t: Float): Float = 1.9f * shell.fall * (t - flown(shell, t)) / shell.drag

/** Where a star that left with [v] is [t] seconds after the burst, from its middle. */
internal fun star(shell: Shell, v: Offset, t: Float): Offset = v * flown(shell, t) + Offset(0f, fallen(shell, t))

/** A small random number generator that gives the same numbers on the website. */
private class Dice(seed: Int) {
    private var state = seed
    fun next(): Float {
        state += 0x6d2b79f5
        var t = (state xor (state ushr 15)) * (1 or state)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296f
    }
}

/** The stars of one burst: how fast each leaves the middle, how long it burns, and when it gutters. */
internal class Stars(shell: Shell, seed: Int) {
    val count = shell.stars
    val vx = FloatArray(count)
    val vy = FloatArray(count)
    val burn = FloatArray(count)
    val phase = FloatArray(count)

    init {
        val dice = Dice(seed)
        // Spread evenly over a ball, then shaken.
        for (i in 0 until count) {
            val z = 1f - 2f * (i + 0.5f) / count
            val angle = i * 2.39996f + (dice.next() - 0.5f) * 0.35f
            val around = sqrt(1f - z * z)
            val speed = shell.speed * (1f - shell.spread * 2f * dice.next())
            vx[i] = cos(angle) * around * speed
            vy[i] = z * speed * 0.98f
            burn[i] = shell.burn * (0.72f + 0.28f * dice.next())
            phase[i] = dice.next() * 2f * PI.toFloat()
        }
    }

    /** Whether star [i] shows [t] seconds after the burst: near its end it gutters, then it is out. */
    fun shows(i: Int, t: Float): Boolean = t <= burn[i] && (t <= 0.62f * burn[i] || sin(t * 38f + phase[i]) >= -0.2f)
}

// ---- when and where they burst ----

/** Never more bursts than this at once, and never two that begin closer together than this, in seconds. */
internal const val MAX_BURSTS = 3
internal const val MIN_GAP_S = 1.2f
private const val MAX_GAP_S = 2.3f

/** The first burst comes this long after the fireworks appear. */
private const val FIRST_S = 1.4f

/** A burst is announced this long before it begins, so that what it lights is worked out by then, and is held back at most this long if it is not. */
internal const val ANNOUNCED_S = 1.1f
private const val HELD_BACK_S = 0.8f

/** The bursts are between the wall and the books, this far behind the front of the bookcase. */
internal const val BURST_Z = -140f

/**
 * What a burst lights is worked out for this much of its glow, and shown at full strength while it
 * glows more: its first moment is as bright as a picture can be anyway, and a picture made for that
 * would lose the colour of its light as it fades.
 */
internal const val BURST_GLOW = 0.35f

/** What a burst lights reaches this far above and below it. */
private const val BURST_REACH_DP = 420f

/** What and when a burst is, before it has a place. */
internal data class PlannedBurst(val number: Int, val start: Float, val shell: Shell, val seed: Int, val turn: Float)

/**
 * The fireworks of a day, in the order they burst: the same whenever they are asked for, from the
 * [seed] of the day alone. Of any three in a row at most one is a willow, whose long trails take
 * the most to draw.
 */
internal class FireworkPlan(private val seed: Int) {
    private val bursts = ArrayList<PlannedBurst>()

    operator fun get(number: Int): PlannedBurst {
        while (bursts.size <= number) bursts += next(bursts.size)
        return bursts[number]
    }

    private fun next(n: Int): PlannedBurst {
        val dice = Dice(seed * 31 + n * 7919)
        val shell = when (n % MAX_BURSTS) {
            0 -> if (n == 0 || dice.next() < 0.75f) Shell.WILLOW else Shell.CROWN
            1 -> Shell.PEONY
            else -> if (dice.next() < 0.7f) Shell.CROWN else Shell.PEONY
        }
        var start = FIRST_S
        if (n > 0) start = bursts[n - 1].start + MIN_GAP_S + (MAX_GAP_S - MIN_GAP_S) * dice.next()
        // The burst that had this place before has gone out before this one is announced: never more than three at once.
        if (n >= MAX_BURSTS) bursts[n - MAX_BURSTS].let { start = maxOf(start, it.start + HELD_BACK_S + it.shell.burn + ANNOUNCED_S) }
        return PlannedBurst(n, start, shell, seed * 17 + n, dice.next())
    }
}

/**
 * A burst in the bookcase: [x] from the left edge of the screen and [y] below its crown, in dp, at
 * [BURST_Z]. It stays there while the shelves scroll, so what it lights is worked out once.
 */
@Stable
internal class Burst(val shell: Shell, val x: Float, val y: Float, seed: Int, planned: Float) {
    val stars by lazy(LazyThreadSafetyMode.NONE) { Stars(shell, seed) }

    /** When it begins, on the clock of the shelf. It is put off a little while its light is still being worked out. */
    var start by mutableFloatStateOf(planned)

    private val waiting = AtomicInteger()
    val ready: Boolean get() = waiting.get() == 0
    fun waitFor() { waiting.incrementAndGet() }
    fun isThere() { waiting.decrementAndGet() }

    /** Its light in a compartment when it glows as [k] says: from where it is, and thrown back by the room behind the reader. None where it is too far away. */
    fun lights(room: LightRoom, k: Float = BURST_GLOW): List<LightSource> {
        val down = y - room.below
        if (down < -BURST_REACH_DP || down > room.floor + BURST_REACH_DP) return emptyList()
        return listOf(
            LightSource(x, down, BURST_Z, 170f, shell.light, 7f * k, LightKind.FIRE),
            LightSource(x, down, 260f, 330f, shell.light, 1.25f * k, LightKind.BOUNCE),
        )
    }
}

/** Where the bursts stand still when nothing is to move, three to every so many dp of bookcase, each at its best moment: gold on the right, red on the left below it, silver and blue on the right again. */
private class StillBurst(val shell: Shell, val across: Float, val down: Float, val moment: Float, val seed: Int)

private const val STILL_ROUND_DP = 720f
private val StillBursts by lazy {
    listOf(StillBurst(Shell.WILLOW, 0.72f, 120f, 1.5f, 5), StillBurst(Shell.PEONY, 0.26f, 350f, 0.55f, 9), StillBurst(Shell.CROWN, 0.78f, 585f, 0.70f, 21))
}

/**
 * The fireworks that are on now, for everything they light. A burst takes one of three places and
 * keeps it until it is out. What it lights listens to its place alone, which changes when the next
 * burst is announced, and asks for its strength as time goes by.
 */
@Stable
internal class FireworkShow(seed: Int, private val time: () -> Float, private val moving: Boolean, private val pace: Pace) {
    val plan = FireworkPlan(seed)
    private val places = Array(MAX_BURSTS) { mutableStateOf<Burst?>(null) }

    /** Bursts stand still without movement, and where drawing them moving takes too long. */
    val still: Boolean get() = !moving || pace.stillFireworks

    /** What the burst in each place does to the wall of each compartment, drawn under its stars. */
    val onWall: List<SnapshotStateMap<Place, LightSet>> = List(MAX_BURSTS) { mutableStateMapOf() }

    /** The compartments that are there now: a burst looks for a gap among them where it can be seen. */
    val rooms: MutableSet<Place> = LinkedHashSet()

    /** The width of the wall, in dp, and how the bookcase is seen. */
    var width = 0f
    var perspective: Perspective? = null

    private var began = Float.NaN
    private var next = 0
    private var last: Place? = null

    fun at(place: Int): Burst? = places[place].value

    /** How long ago [burst] began, less than nothing while it is only announced. */
    fun age(burst: Burst): Float = staged?.age ?: (time() - burst.start)

    /** How strong the light of the burst at [place] is now, of its strongest. */
    fun strength(place: Int): Float {
        val burst = at(place) ?: return 0f
        return (glow(burst.shell, age(burst)) / BURST_GLOW).coerceIn(0f, 1f)
    }

    /** The same for the pictures of the ornaments, which are made for all the light they can take. */
    fun strengthOnThings(place: Int): Float {
        val burst = at(place) ?: return 0f
        return (ON_THINGS * glow(burst.shell, age(burst))).coerceIn(0f, 1f)
    }

    /** Announces the bursts that come next, lets those begin whose time it is, and takes away those that are out. */
    fun advance(density: Float) {
        if (width <= 0f || still) return
        staged?.let { return stage(it, density) }
        val now = time()
        if (began.isNaN() || now < began) {
            began = now
            next = 0
            places.forEach { it.value = null }
        }
        places.forEachIndexed { i, place ->
            val burst = place.value ?: return@forEachIndexed
            if (now > burst.start + burst.shell.burn) place.value = null
            // Its light is not worked out yet: it waits a moment, and the ones after it with it.
            else if (now >= burst.start && now < burst.start + 0.05f && !burst.ready && now < began + plan[numbers[i]].start + HELD_BACK_S) burst.start = now + 0.06f
        }
        while (began + plan[next].start - ANNOUNCED_S <= now) {
            val planned = plan[next]
            val i = next % MAX_BURSTS
            // The third place stays empty where two are enough.
            if (places[i].value == null && now <= began + planned.start && !(pace.halfFireworks && i == 2)) {
                numbers[i] = next
                places[i].value = place(planned, began + planned.start, density)
            }
            next++
        }
    }

    private val numbers = IntArray(MAX_BURSTS)

    /** Where a burst can be seen: in the widest gap of a compartment that is on the screen, not the one of the burst before it. */
    private fun place(planned: PlannedBurst, start: Float, density: Float): Burst {
        val seen = perspective
        val inSight = rooms.filter { room ->
            if (seen == null || seen.eye.isNaN()) return@filter true
            val top = seen.eye - EYE_AT * seen.height
            val middle = room.sight.top + room.sight.height * 0.4f
            middle > top + 40f * density && middle < top + seen.height - 60f * density
        }.sortedBy { it.number }
        val open = inSight.filter { it != last }.ifEmpty { inSight }
        if (open.isEmpty()) return Burst(planned.shell, width * (0.2f + 0.6f * planned.turn), 150f, planned.seed, start)
        val room = open[(planned.turn * open.size).toInt().coerceAtMost(open.size - 1)]
        last = room
        val floor = room.floor(density)
        val gap = widestGap(room.row, width)
        val x = (gap.start + gap.endInclusive) / 2f + (planned.turn - 0.5f) * 0.4f * (gap.endInclusive - gap.start)
        // Where nothing stands it burns in the middle, else over the books.
        val y = if (gap.endInclusive - gap.start > 60f) 0.42f * floor else 0.26f * floor
        return Burst(planned.shell, x, room.below(density) + y, planned.seed, start)
    }

    private fun stage(one: StagedBurst, density: Float) {
        val seen = perspective ?: return
        if (places[0].value != null || seen.crown.isNaN()) return
        places[0].value = Burst(one.shell, one.x * width, (one.y * density - seen.crown) / density, one.seed, 0f)
    }

    /** The light of the bursts that stand still, in the compartment [room]. */
    fun standing(room: LightRoom): List<LightSource> =
        standing(room.below - BURST_REACH_DP, room.below + room.floor + BURST_REACH_DP).flatMap { (burst, moment) -> burst.lights(room, glow(burst.shell, moment)) }

    /** The bursts that stand still between [from] and [to], in dp below the crown, with the moment each stands at. */
    fun standing(from: Float, to: Float): List<Pair<Burst, Float>> {
        val first = floor(from / STILL_ROUND_DP).toInt() - 1
        val rounds = ceil(to / STILL_ROUND_DP).toInt()
        return (first..rounds).flatMap { round ->
            StillBursts.map { Burst(it.shell, it.across * width, round * STILL_ROUND_DP + it.down, it.seed, 0f) to it.moment }
        }.filter { it.first.y in from..to }
    }

    companion object {
        /** What an ornament gets of a burst, of all it can take. */
        private const val ON_THINGS = 5.25f

        /** For a picture of one moment: this burst alone, for good. Only tests set it. */
        @Volatile var staged: StagedBurst? = null
    }
}

/** One burst at a known place and moment: [x] a part of the width, [y] in dp from the top of the screen. */
internal class StagedBurst(val shell: Shell, val x: Float, val y: Float, val age: Float, val seed: Int = 5)

/** The widest gap between the things of a row that are taller than half a book, between the sides of a bookcase [width] wide. */
internal fun widestGap(row: LitRow?, width: Float): ClosedFloatingPointRange<Float> {
    var from = BOARD_INSET_DP + 8f
    val end = width - from
    var best = from..from
    row?.items?.filter { it.h > LOW_DP + 12f && !it.away }?.sortedBy { it.x }?.forEach { item ->
        if (item.x - from > best.endInclusive - best.start) best = from..item.x
        from = maxOf(from, item.right)
    }
    if (end - from > best.endInclusive - best.start) best = from..end
    // Nothing but a wall of books: over the middle of them.
    return if (best.endInclusive - best.start < 24f) (width * 0.25f)..(width * 0.75f) else best
}

/** The fireworks behind the shelves, or null when there are none. Where there are, the room is dark. */
internal val LocalFireworks = staticCompositionLocalOf<FireworkShow?> { null }

/** The fireworks of the day with [seed] on the clock of the shelf. */
@Composable
internal fun rememberFireworks(seed: Int): FireworkShow {
    val time = LocalShelfTime.current
    val motion = LocalMotion.current
    val pace = LocalPace.current
    return remember(seed, time, motion, pace) { FireworkShow(seed, time, motion, pace) }
}

// ---- on the wall ----

/** What draws the bursts: its arrays and its paint are used again for every frame. */
internal class FireworkPainter {
    private val lines = FloatArray(Shell.entries.maxOf { it.stars } * 4)
    private val flown = FloatArray(Shell.entries.maxOf { it.pieces } + 1)
    private val fallen = FloatArray(flown.size)
    private val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.PLUS else xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }

    private val light = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.COLOR_DODGE else xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val area = RectF()

    /** How many line calls the last frame took. */
    var calls = 0

    /** Lays the [picture] of what a burst does to the wall of the compartment at [place] over it, [strength] of it. [top] is where this drawing is on the screen. */
    fun wall(scope: DrawScope, picture: Bitmap, place: Place, top: Float, strength: Float) = with(scope) {
        val sight = place.sight
        if (sight.top.isNaN() || sight.top > top + size.height || sight.top + sight.height < top) return@with
        val width = sight.width / density
        val floor = place.floor(density)
        val shape = CaseShape(sight.eye(floor, density), width, floor)
        light.alpha = (strength.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        inDp { canvas ->
            canvas.translate(0f, (sight.top - top) / density)
            canvas.clipRect(BOARD_INSET_DP, 0f, width - BOARD_INSET_DP, floor)
            area.set(shape.backTopLeft.x, shape.backTopLeft.y, shape.backBottomRight.x, shape.backBottomRight.y)
            canvas.drawBitmap(picture, null, area, light)
        }
    }

    private val smoke = Shell.entries.associateWith {
        Brush.radialGradient(0f to mixed(it.from, it.to, 0.5f).toColour(1f), 0.6f to it.to.toColour(0.35f), 1f to it.to.toColour(0f), center = Offset.Zero, radius = 1f)
    }
    private val flash = Shell.entries.associateWith {
        Brush.radialGradient(0f to Color(255, 250, 235), 0.3f to it.from.toColour(0.5f), 1f to it.from.toColour(0f), center = Offset.Zero, radius = 1f)
    }

    /**
     * The stars of [shell] around ([x], [y]), [t] seconds after they burst. All pieces of the trails
     * that are of the same age are one call: a thin bright line, and for the youngest a wide faint
     * one around it. [every]: only every so many stars. [still]: without the flash.
     */
    fun DrawScope.burst(shell: Shell, stars: Stars, x: Float, y: Float, t: Float, every: Int = 1, still: Boolean = false) {
        if (t < 0f || t > shell.burn) return
        val px = density
        // Smoke, lit from inside.
        val haze = 0.16f * glow(shell, t)
        disc(smoke.getValue(shell), x, y + 14f * t * px, (60f + 26f * t) * px, haze)
        // How far the stars were at the ends of each piece of their trails.
        for (j in 0..shell.pieces) {
            val u = (t - shell.tail * j / shell.pieces).coerceAtLeast(0f)
            flown[j] = flown(shell, u) * px
            fallen[j] = fallen(shell, u) * px
        }
        val left = (1f - t / shell.burn).coerceAtLeast(0f).pow(0.55f)
        val hot = mixed(shell.from, shell.to, minOf(1f, t / (shell.burn * 0.55f)))
        drawIntoCanvas { canvas ->
            for (k in shell.pieces - 1 downTo 0) {
                if (t - shell.tail * k / shell.pieces <= 0f) continue
                var n = 0
                var i = 0
                while (i < stars.count) {
                    if (stars.shows(i, t)) {
                        lines[n++] = x + stars.vx[i] * flown[k + 1]
                        lines[n++] = y + stars.vy[i] * flown[k + 1] + fallen[k + 1]
                        lines[n++] = x + stars.vx[i] * flown[k]
                        lines[n++] = y + stars.vy[i] * flown[k] + fallen[k]
                    }
                    i += every
                }
                if (n == 0) continue
                val f = 1f - k.toFloat() / shell.pieces
                val colour = mixed(hot, shell.to, 1f - f * f)
                // The young end of a trail is round, a star. The rest has flat ends: round ones would lie on each other as beads.
                paint.strokeCap = if (k == 0) Paint.Cap.ROUND else Paint.Cap.BUTT
                if (k < shell.glowing) {
                    paint.strokeWidth = shell.width * 4.2f * (0.35f + 0.65f * f) * px
                    paint.color = colour.toColour(0.10f * f * f * left).toArgb()
                    canvas.nativeCanvas.drawLines(lines, 0, n, paint)
                    calls++
                }
                paint.strokeWidth = shell.width * (0.35f + 0.65f * f) * px
                paint.color = colour.toColour(0.95f * f * f * left).toArgb()
                canvas.nativeCanvas.drawLines(lines, 0, n, paint)
                calls++
            }
        }
        if (!still && t < FLASH_S) disc(flash.getValue(shell), x, y, 70f * px, 1f - t / FLASH_S)
    }

    private fun DrawScope.disc(brush: Brush, x: Float, y: Float, radius: Float, alpha: Float) = withTransform({
        translate(x, y)
        scale(radius, radius, Offset.Zero)
    }) { drawCircle(brush, 1f, Offset.Zero, alpha = alpha.coerceIn(0f, 1f), blendMode = BlendMode.Plus) }

    companion object {
        private const val FLASH_S = 0.22f
    }
}

/**
 * Fireworks behind the shelves, for the New Year: up to three real shells at a time at changing
 * places, one canvas for all of them. They burn between the wall and the books: books, boards and
 * sides are drawn over them. Two never begin within 1.2 seconds of each other, so there are always
 * fewer than three flashes in a second. Without movement they stand still. They are only drawn:
 * nothing in them is heard or can be tapped.
 */
@Composable
internal fun Fireworks(show: FireworkShow, modifier: Modifier = Modifier) {
    val painter = remember { FireworkPainter() }
    val density = LocalDensity.current.density
    val perspective = LocalWallScroll.current?.perspective
    val pace = LocalPace.current
    val top = remember { mutableFloatStateOf(0f) }
    val up = LocalLightUp.current
    show.perspective = perspective
    if (!show.still) {
        LaunchedEffect(show) { while (true) withFrameNanos { show.advance(density) } }
    }
    // A layer of its own, so that a burst repaints the fireworks and not the wall behind them.
    Canvas(
        modifier
            .testTag("fireworks")
            .onGloballyPositioned {
                top.floatValue = it.positionInRoot().y
                show.width = it.size.width / density
            }
            .graphicsLayer(),
    ) {
        painter.calls = 0
        val crown = perspective?.crown?.takeIf { !it.isNaN() } ?: return@Canvas
        val still = show.still
        // Seen from the eye as everything in the bookcase. Standing still it is as if from above every board.
        val eye = Eye(show.width / 2f, (perspective.eye - crown) / density)
        fun seen(burst: Burst): Offset {
            val at = if (still) Offset(project(eye, burst.x, 0f, BURST_Z).x, burst.y - STILL_HIGHER_DP) else project(eye, burst.x, burst.y, BURST_Z)
            return Offset(at.x * density, at.y * density + crown - top.floatValue)
        }
        // First the light on the wall, then the stars in front of it.
        for (slot in 0 until if (still) 1 else MAX_BURSTS) {
            val strength = (if (still) up() else show.strength(slot)) * LightShare
            if (strength <= 0f) continue
            show.onWall[slot].forEach { (place, set) -> set.wall?.let { painter.wall(this, it, place, top.floatValue, strength) } }
        }
        with(painter) {
            if (still) {
                val from = (top.floatValue - crown) / density
                show.standing(from - 260f, from + size.height / density + 260f).forEach { (burst, moment) ->
                    val at = seen(burst)
                    burst(burst.shell, burst.stars, at.x, at.y, moment, still = true)
                }
            } else {
                for (slot in 0 until MAX_BURSTS) {
                    val burst = show.at(slot) ?: continue
                    val at = seen(burst)
                    burst(burst.shell, burst.stars, at.x, at.y, show.age(burst), every = if (pace.halfFireworks) 2 else 1)
                }
            }
        }
        ShelfStats.lineCalls = maxOf(ShelfStats.lineCalls, painter.calls)
    }
}

/** Seen from the frozen eye, which is above every board, a burst in the middle of a compartment is this much higher than it is. */
private const val STILL_HIGHER_DP = 13f
