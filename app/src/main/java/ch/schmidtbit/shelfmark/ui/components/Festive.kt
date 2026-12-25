package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.animation.core.EaseOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.util.FestivePhase
import ch.schmidtbit.shelfmark.util.FestiveSeason
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The festive season on the shelf (see "The festive season" in supabase/README.md), in three
// phases: until 26 December fairy lights along the front edge of the boards, on 31 December and
// 1 January fireworks on the wall and confetti on the boards, and through all of it a little snow
// where the dust drifts the rest of the year. It is decoration and nothing else: no screen reader
// hears it, nothing in it can be tapped, and it stays off the books and their words. The lights
// hang from the front of a board; the snow and the fireworks are on the wall behind the bookcase,
// seen through its open back and beside it, never in front of what stands on it, and the confetti
// lies on the top of the boards, under the books. Snow, fireworks and confetti take their light or
// dark colours from the wall that hangs, not from the theme, so that they always show on it.

/**
 * The day, when the shelf is festive: in the season, and with the decoration switched on.
 * Null the rest of the year, and for a reader who switched it off.
 */
val LocalFestive = staticCompositionLocalOf<LocalDate?> { null }

/** The phase of the festive season the shelf is in, or null when it is not festive. */
@Composable
@ReadOnlyComposable
fun festivePhase(): FestivePhase? = LocalFestive.current?.let(FestiveSeason::phase)

/** A few soft, warm colours, as a string of lights has them. */
private val Bulbs = listOf(Color(0xFFFFE7AE), Color(0xFFFFBE69), Color(0xFFF59A8C), Color(0xFFB5D99C))

/** How far apart the wire is fastened to the board, and how deep it sags in between. */
private const val SPAN_DP = 76f
private const val SAG_DP = 5f

/** One bulb every this many dp along the board. */
private const val BULB_STEP_DP = 25.3f

/**
 * A string of lights along the front edge of a board. [top] is where the front of the board
 * begins, in this drawing's space; the wire is fastened just below it and the bulbs hang down
 * into the shadow under the board. They twinkle slowly and each in a time of its own, never
 * faster than twice a second. Without movement they glow and stand still.
 */
@Composable
fun FairyLights(top: Dp, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val time = LocalShelfTime.current
    // A layer of its own, so that a twinkle repaints the lights and not the board behind them.
    Canvas(modifier.testTag("fairyLights").graphicsLayer()) {
        val t = if (motion) time() else 0f
        val span = SPAN_DP.dp.toPx()
        val sag = SAG_DP.dp.toPx()
        val anchor = top.toPx() + 1.5.dp.toPx()
        // The wire hangs between the points it is fastened to, a flat curve each time.
        fun wireAt(x: Float): Float {
            val within = ((x % span) + span) % span / span
            return anchor + sag * 4f * within * (1f - within)
        }
        val wire = Path().apply {
            moveTo(0f, anchor)
            var x = 0f
            while (x < size.width) {
                quadraticTo(x + span / 2f, anchor + 2f * sag, x + span, anchor)
                x += span
            }
        }
        drawPath(wire, Color(0xFF2F3A2A).copy(alpha = 0.75f), style = Stroke(width = 1.2.dp.toPx()))
        val step = BULB_STEP_DP.dp.toPx()
        var i = 0
        var x = step / 2f
        while (x < size.width) {
            val colour = Bulbs[i % Bulbs.size]
            // Each bulb has a slow time of its own, between two and a half and five seconds for a
            // breath, and starts somewhere else in it: they never light up all at once.
            val seed = (i * 0.618034f) % 1f
            val period = 2.5f + 2.5f * ((i * 0.381966f + 0.17f) % 1f)
            val glow = if (motion) 0.62f + 0.38f * sin(2f * PI.toFloat() * (t / period + seed)) else 0.85f
            val y = wireAt(x)
            val socket = 2.dp.toPx()
            val bulbW = 4.4.dp.toPx()
            val bulbH = 6.dp.toPx()
            val bulbTop = y + socket
            val centre = Offset(x, bulbTop + bulbH / 2f)
            drawCircle(
                Brush.radialGradient(listOf(colour.copy(alpha = 0.42f * glow), Color.Transparent), center = centre, radius = 9.dp.toPx()),
                radius = 9.dp.toPx(),
                center = centre,
            )
            drawRect(Color(0xFF2F3A2A).copy(alpha = 0.85f), topLeft = Offset(x - bulbW * 0.3f, y), size = Size(bulbW * 0.6f, socket))
            drawOval(colour.copy(alpha = 0.55f + 0.45f * glow), topLeft = Offset(x - bulbW / 2f, bulbTop), size = Size(bulbW, bulbH))
            // A spark of light where the glass is thinnest.
            drawCircle(Color.White.copy(alpha = 0.55f * glow), radius = 0.9.dp.toPx(), center = Offset(x - bulbW * 0.15f, bulbTop + bulbH * 0.35f))
            i++
            x += step
        }
    }
}

/**
 * A little snow behind the shelf, in place of the dust in the lamplight. As restrained as the
 * dust: a few slow flakes. Without movement there is none. It is on the wall, so it moves with
 * the wall as the shelves scroll.
 */
@Composable
fun Snow(modifier: Modifier = Modifier) {
    if (!LocalMotion.current) return
    val time = LocalShelfTime.current
    val shift = rememberWallShift()
    // White is lost on a light wall: there the flakes are a cool grey that still reads as snow.
    val light = !LocalWall.current.dark
    val flake = if (light) Color(0xFF8FA3B8) else Color(0xFFF4F7FB)
    Canvas(modifier.testTag("snow")) {
        val t = time()
        repeat(FLAKES) { i ->
            val seed = i * 0.618034f
            val x0 = (seed * 7.13f) % 1f
            val y0 = (seed * 3.71f) % 1f
            // A whole screen in about half a minute to a minute: slow enough to be calm.
            val fall = 0.018f + ((seed * 5.3f) % 1f) * 0.016f
            val x = (x0 + 0.03f * sin(t * (0.35f + 0.1f * (i % 3)) + i * 1.7f)) * size.width
            val radius = (1.3f + (i % 4) * 0.4f).dp.toPx()
            val y = onWall((((y0 + t * fall) % 1f) + 1f) % 1f * size.height, shift(), size.height, radius)
            drawCircle(flake.copy(alpha = if (light) 0.5f else 0.65f), radius = radius, center = Offset(x, y))
        }
    }
}

private const val FLAKES = 18

/**
 * Where something at [y] on the wall is once the wall moved by [shift]: it goes round, as the
 * wall repeats, out of sight by [reach] at either end before it comes back at the other.
 */
internal fun onWall(y: Float, shift: Float, height: Float, reach: Float): Float = wrap(y + shift + reach, height + 2 * reach) - reach

// ---- the New Year ----

/**
 * The colours of the New Year, of the fireworks and the confetti: gold, rose, teal, and silver on
 * a dark wall or slate on a light one, in this order.
 */
internal fun newYearColours(dark: Boolean): List<Color> =
    if (dark) listOf(Color(0xFFF2C14E), Color(0xFFF08AA0), Color(0xFF6FD3C8), Color(0xFFE6E8F2))
    else listOf(Color(0xFFC9962A), Color(0xFFD0607A), Color(0xFF2F9C93), Color(0xFF7D86A0))

private const val GOLD = 0
private const val ROSE = 1
private const val TEAL = 2
private const val SILVER = 3

/** The rays of a burst, and how far from its middle each begins, in parts of its radius. */
internal const val RAYS = 14
private const val RAY_FROM = 0.3f

/** The smallest and the largest burst, by their radius in dp. */
internal const val BURST_MIN_DP = 28f
internal const val BURST_MAX_DP = 46f

/** A burst keeps this far from the edges of the wall with its middle, in dp. */
internal const val BURST_MARGIN_DP = 40f

/** How long a slot waits before its next burst, at least and at most, in seconds. */
internal const val WAIT_MIN_S = 0.8f
internal const val WAIT_MAX_S = 4f

/** A burst blooms, holds a moment and fades, in seconds: nothing of it changes faster than over half a second. */
internal const val BLOOM_S = 0.9f
internal const val HOLD_S = 0.4f
internal const val FADE_S = 1.6f
internal const val BURST_S = BLOOM_S + HOLD_S + FADE_S

/** How far the ends of the rays and the dots sink while a burst fades, in dp: a little gravity. */
private const val RAY_SINK_DP = 4f
private const val DOT_SINK_DP = 6f

/** Never more bursts than this at once. */
internal const val MAX_BURSTS = 5

/** How many bursts can show at once on a wall [widthDp] wide: three on a phone, five on a wider screen. */
internal fun fireworkSlots(widthDp: Float): Int = if (widthDp < 600f) 3 else MAX_BURSTS

/** How solid a burst is at its brightest, a little less on a light wall. */
internal fun burstPeak(dark: Boolean): Float = if (dark) 0.85f else 0.75f

/** How solid the bursts are that stand still. */
internal fun stillBurstAlpha(dark: Boolean): Float = if (dark) 0.55f else 0.45f

/**
 * One burst: where its middle is ([x] and [y], fractions from 0 to 1), how large ([radius] in
 * dp), its colour (an index into [newYearColours]) and how far its rays are turned, in radians.
 */
internal data class BurstLook(val x: Float, val y: Float, val radius: Float, val colour: Int, val turn: Float)

/**
 * The four bursts that stand still when nothing moves, at fractions of the whole wall: gold up
 * on the left, teal on the right, rose in the middle and silver or slate low on the right.
 */
internal val StillBursts = listOf(
    BurstLook(0.18f, 0.12f, 36f, GOLD, 0f),
    BurstLook(0.72f, 0.22f, 36f, TEAL, 0f),
    BurstLook(0.42f, 0.55f, 36f, ROSE, 0f),
    BurstLook(0.86f, 0.70f, 36f, SILVER, 0f),
)

/** How a burst stands at a moment: how solid (a part of its brightest), how far grown, and how far it has sunk (0 to 1). */
internal data class BurstState(val alpha: Float, val scale: Float, val fall: Float)

/**
 * A burst [age] seconds after it began: it grows from a quarter of its size and lights up over
 * [BLOOM_S], easing out, holds for [HOLD_S], then fades over [FADE_S] while it sinks, slowly at
 * first, as things fall. Null before it began and once it is gone.
 */
internal fun burstState(age: Float): BurstState? = when {
    age < 0f || age >= BURST_S -> null
    age < BLOOM_S -> EaseOut.transform(age / BLOOM_S).let { BurstState(it, 0.25f + 0.75f * it, 0f) }
    age < BLOOM_S + HOLD_S -> BurstState(1f, 1f, 0f)
    else -> ((age - BLOOM_S - HOLD_S) / FADE_S).let { BurstState(1f - it, 1f, it * it) }
}

/** Mixes a few numbers into one seed, so that neighbouring ones give quite different bursts. */
private fun seedOf(a: Int, b: Int, c: Int): Int {
    var h = a * -0x61c88647 + b * -0x7a143589 + c * -0x3d4d51c3
    h = h xor (h ushr 15)
    h *= 0x2c1b3c6d
    return h xor (h ushr 13)
}

/** How long burst [n] of [slot] waits before it comes, in seconds. */
internal fun burstWait(slot: Int, n: Int): Float = WAIT_MIN_S + (WAIT_MAX_S - WAIT_MIN_S) * Random(seedOf(slot, n, 1)).nextFloat()

/** Where burst [n] of [slot] is, how large, in which colour and how far turned. [seed] makes each day's fireworks its own. */
internal fun burstLook(seed: Int, slot: Int, n: Int): BurstLook {
    val random = Random(seedOf(seed, slot, n + 2))
    return BurstLook(
        x = random.nextFloat(),
        y = random.nextFloat(),
        radius = BURST_MIN_DP + (BURST_MAX_DP - BURST_MIN_DP) * random.nextFloat(),
        colour = random.nextInt(4),
        turn = random.nextFloat() * 2f * PI.toFloat() / RAYS,
    )
}

/**
 * When the bursts come. Each slot waits, shows one burst and waits again, on its own, and
 * which burst it shows when follows from the slot alone: the show is the same whenever it is
 * asked for at the same moment. Asked from one frame to the next, it goes on from where it was
 * instead of counting from the beginning.
 */
internal class FireworkTimes {
    private val number = IntArray(MAX_BURSTS)
    private val start = FloatArray(MAX_BURSTS)
    private val wait = FloatArray(MAX_BURSTS) { burstWait(it, 0) }

    /** How long the burst of [slot] has been going [t] seconds after the fireworks began, or less than zero while it waits. */
    fun age(slot: Int, t: Float): Float {
        if (t < start[slot]) {
            number[slot] = 0
            start[slot] = 0f
            wait[slot] = burstWait(slot, 0)
        }
        while (t >= start[slot] + wait[slot] + BURST_S) {
            start[slot] += wait[slot] + BURST_S
            number[slot]++
            wait[slot] = burstWait(slot, number[slot])
        }
        return t - start[slot] - wait[slot]
    }

    /** Which burst of [slot] it is, counted from 0, as of the last [age]. */
    fun number(slot: Int): Int = number[slot]
}

/** A middle [fraction] of the way across [length], at least [margin] from either end where there is room for it. */
internal fun burstWithin(fraction: Float, length: Float, margin: Float): Float =
    if (length <= 2f * margin) length / 2f else margin + fraction * (length - 2f * margin)

/**
 * Fireworks on the wall behind the shelves, for the New Year: a few bursts at a time at changing
 * places, each blooming slowly, holding a moment and fading while it sinks a little. Nothing
 * flashes and never more than five show at once. Without movement four quiet bursts stand still.
 * Like the snow it is behind everything on the shelves and only drawn: nothing in it is heard or
 * can be tapped. It is on the wall and moves with it as the shelves scroll.
 */
@Composable
fun Fireworks(modifier: Modifier = Modifier) {
    val dark = LocalWall.current.dark
    val colours = newYearColours(dark)
    val shift = rememberWallShift()
    if (!LocalMotion.current) {
        Canvas(modifier.testTag("fireworks")) {
            val alpha = stillBurstAlpha(dark)
            StillBursts.forEach { b ->
                val radius = b.radius.dp.toPx()
                burst(Offset(b.x * size.width, onWall(b.y * size.height, shift(), size.height, radius)), radius, colours[b.colour], b.turn, alpha, grow = 1f, fall = 0f)
            }
        }
        return
    }
    val time = LocalShelfTime.current
    // The fireworks count their time from when they appear, so every slot begins with a wait.
    // Read without listening: the clock moves the drawing, it never composes anything again.
    val origin = remember { Snapshot.withoutReadObservation { time() } }
    val times = remember { FireworkTimes() }
    val seed = LocalFestive.current?.toEpochDay()?.toInt() ?: 0
    val peak = burstPeak(dark)
    // A layer of its own, so that a burst repaints the fireworks and not the wall behind them.
    Canvas(modifier.testTag("fireworks").graphicsLayer()) {
        val t = time() - origin
        val margin = BURST_MARGIN_DP.dp.toPx()
        repeat(fireworkSlots(size.width / density)) { slot ->
            val state = burstState(times.age(slot, t)) ?: return@repeat
            val look = burstLook(seed, slot, times.number(slot))
            val radius = look.radius.dp.toPx()
            val centre = Offset(burstWithin(look.x, size.width, margin), onWall(burstWithin(look.y, size.height, margin), shift(), size.height, radius))
            burst(centre, radius, colours[look.colour], look.turn, peak * state.alpha, state.scale, state.fall)
        }
    }
}

/**
 * One burst around [centre]: [RAYS] rays from 0.3 of the way out to [radius], a dot at the end
 * of each, and a soft glow in the middle. [grow] is how far it has grown, [fall] how far the ends
 * of the rays and the dots have sunk, the dots a little further.
 */
private fun DrawScope.burst(centre: Offset, radius: Float, colour: Color, turn: Float, alpha: Float, grow: Float, fall: Float) {
    if (alpha <= 0f) return
    val raySink = RAY_SINK_DP.dp.toPx() * fall
    val dotSink = DOT_SINK_DP.dp.toPx() * fall
    val ink = colour.copy(alpha = alpha)
    val stroke = 1.5.dp.toPx()
    val dot = 2.dp.toPx()
    scale(grow, centre) {
        val glow = radius * 0.5f
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = 0.35f * alpha), colour.copy(alpha = 0f)), center = centre, radius = glow), radius = glow, center = centre)
        for (i in 0 until RAYS) {
            val angle = turn + i * 2f * PI.toFloat() / RAYS
            val dx = cos(angle)
            val dy = sin(angle)
            val end = Offset(centre.x + dx * radius, centre.y + dy * radius)
            drawLine(ink, Offset(centre.x + dx * RAY_FROM * radius, centre.y + dy * RAY_FROM * radius), end.copy(y = end.y + raySink), strokeWidth = stroke, cap = StrokeCap.Round)
            drawCircle(ink, radius = dot, center = end.copy(y = end.y + dotSink))
        }
    }
}

/** A strip of confetti is this long and this wide, a dot this round, in dp. */
private const val STRIP_LONG_DP = 4f
private const val STRIP_WIDE_DP = 2.5f
private const val DOT_DP = 1.5f

/** How far a piece may reach over the front edge of the board, in dp. */
internal const val CONFETTI_OVERHANG_DP = 2f

/**
 * One piece of confetti on a board, in dp: its middle [along] the board and [down] from the back
 * of the board's top face, a strip turned by [angle] degrees or a dot, and its colour, an index
 * into [newYearColours] or 4 for white.
 */
internal data class ConfettiPiece(val along: Float, val down: Float, val strip: Boolean, val angle: Float, val colour: Int) {
    /** How far the piece reaches up and down from its middle. */
    val reach: Float get() = if (strip) confettiReach(angle) else DOT_DP
}

/** How far a strip turned by [angle] degrees reaches up and down from its middle, in dp. */
private fun confettiReach(angle: Float): Float {
    val radians = Math.toRadians(angle.toDouble())
    return (0.5 * (STRIP_LONG_DP * abs(sin(radians)) + STRIP_WIDE_DP * abs(cos(radians)))).toFloat()
}

/** How many pieces lie on a board [lengthDp] long: about fourteen for every 360 dp, never fewer than six. */
internal fun confettiCount(lengthDp: Float): Int = maxOf(6, (14f * lengthDp / 360f).roundToInt())

/**
 * The confetti on a board [lengthDp] long: six in ten pieces are strips of paper, turned this way
 * and that, the others dots, in the colours of the fireworks and white. They lie on the top face
 * of the board, a few reaching a little over its front edge. It follows from [seed] alone, so a
 * board has the same confetti on every frame and every visit.
 */
internal fun confettiOf(seed: Int, lengthDp: Float): List<ConfettiPiece> {
    val random = Random(seedOf(seed, 0x0C0FFE77, 3))
    val count = confettiCount(lengthDp)
    val strips = (count * 0.6f).roundToInt()
    return List(count) { it < strips }.shuffled(random).map { strip ->
        val angle = if (strip) -40f + 80f * random.nextFloat() else 0f
        val reach = if (strip) confettiReach(angle) else DOT_DP
        // From just behind the back edge of the top face to a little over its front edge.
        val highest = reach - 0.3f
        val lowest = BOARD_TOP_DP + CONFETTI_OVERHANG_DP - reach
        ConfettiPiece(
            along = 3f + (lengthDp - 6f).coerceAtLeast(0f) * random.nextFloat(),
            down = highest + (lowest - highest) * random.nextFloat(),
            strip = strip,
            angle = angle,
            colour = random.nextInt(5),
        )
    }
}

/**
 * Confetti on the top of a board for the New Year, left lying where it fell: drawn after the board
 * and before what stands on it, so that it lies between the books and never over one. It never
 * moves. This reaches from as deep as a top face can be seen down to the foot of the board's
 * front; [seed] places the pieces, and the top face is drawn as deep as the eye sees it, [tilt]:
 * above the eye it is not seen, and nor is the confetti on it.
 */
@Composable
internal fun Confetti(seed: Int, tilt: () -> Float, modifier: Modifier = Modifier) {
    val dark = LocalWall.current.dark
    // The board is the theme's wood, light in a light theme: there white confetti needs an edge.
    val lightWood = !LocalShelfColors.current.dark
    Spacer(
        modifier
            .testTag("confetti")
            .drawWithCache {
                val px = density
                val pieces = confettiOf(seed, size.width / px)
                // White is half lost on light wood: there it has a faint dark edge.
                val colours = newYearColours(dark) + Color.White.copy(alpha = if (lightWood) 1f else 0.9f)
                val edge = if (lightWood) Color(0x22000000) else null
                val shapes = pieces.map { piece ->
                    val centre = Offset(piece.along * px, piece.down * px)
                    if (!piece.strip) {
                        null
                    } else {
                        val radians = Math.toRadians(piece.angle.toDouble())
                        val c = cos(radians).toFloat()
                        val s = sin(radians).toFloat()
                        val hl = STRIP_LONG_DP / 2f * px
                        val hw = STRIP_WIDE_DP / 2f * px
                        Path().apply {
                            listOf(-hl to -hw, hl to -hw, hl to hw, -hl to hw).forEachIndexed { i, (x, y) ->
                                val ox = centre.x + x * c - y * s
                                val oy = centre.y + x * s + y * c
                                if (i == 0) moveTo(ox, oy) else lineTo(ox, oy)
                            }
                            close()
                        }
                    }
                }
                val line = Stroke(1f * px)
                val frontTop = TOP_FACE_MAX_DP * px
                onDrawBehind {
                    val depth = topFaceDp(tilt()) * px
                    if (depth <= 0f) return@onDrawBehind
                    // Laid out on a top face BOARD_TOP_DP deep, and seen as deep as it is seen.
                    withTransform({
                        translate(top = frontTop - depth)
                        scale(1f, depth / (BOARD_TOP_DP * px), pivot = Offset.Zero)
                    }) {
                        pieces.forEachIndexed { i, piece ->
                            val colour = colours[piece.colour]
                            val outline = edge.takeIf { piece.colour == 4 }
                            val strip = shapes[i]
                            if (strip != null) {
                                drawPath(strip, colour)
                                outline?.let { drawPath(strip, it, style = line) }
                            } else {
                                val centre = Offset(piece.along * px, piece.down * px)
                                drawCircle(colour, radius = DOT_DP * px, center = centre)
                                outline?.let { drawCircle(it, radius = DOT_DP * px, center = centre, style = line) }
                            }
                        }
                    }
                }
            },
    )
}
