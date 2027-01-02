package ch.schmidtbit.shelfmark.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as WirePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.util.FestivePhase
import ch.schmidtbit.shelfmark.util.FestiveSeason
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The festive season on the shelf (see "The festive season" in supabase/README.md), in three
// phases: until 26 December fairy lights along the front edge of the boards, on 31 December and
// 1 January fireworks on the wall (see Fireworks.kt) and confetti on the boards, and through all of
// it a little snow where the dust drifts the rest of the year. It is decoration and nothing else:
// no screen reader hears it, nothing in it can be tapped, and it stays off the books and their
// words. The lights hang from the front of a board and light it, and the wall and the books just
// below; the snow and the fireworks are on the wall behind the bookcase, seen through its open back
// and beside it, never in front of what stands on it, and the confetti lies on the top of the
// boards, under the books. Snow and confetti take their light or dark colours from the wall that
// hangs, not from the theme, so that they always show on it.

/**
 * The day, when the shelf is festive: in the season, and with the decoration switched on.
 * Null the rest of the year, and for a reader who switched it off.
 */
val LocalFestive = staticCompositionLocalOf<LocalDate?> { null }

/** The phase of the festive season the shelf is in, or null when it is not festive. */
@Composable
@ReadOnlyComposable
fun festivePhase(): FestivePhase? = LocalFestive.current?.let(FestiveSeason::phase)

/** The colours of the string of lights, one after the other, as a bulb shows them and as they light things: warm, red, green, amber. */
private val Bulbs = listOf(Color(255, 214, 140), Color(255, 110, 84), Color(130, 255, 140), Color(255, 180, 90))
private val BulbLights = listOf(LightColour(1f, 0.78f, 0.42f), LightColour(1f, 0.36f, 0.26f), LightColour(0.42f, 1f, 0.48f), LightColour(1f, 0.62f, 0.22f))

/** The first bulb of a board is this far from its left end, the others this far apart, in dp. */
internal const val BULB_FIRST_DP = 18f
internal const val BULB_STEP_DP = 43f

/** The bulbs hang this far below the top line of the front of their board, and glow this far into the air. */
private const val BULB_DOWN_DP = 12f
private const val BULB_GLOW_DP = 13f

/** The bulbs twinkle in two groups, each in its own time: every board has some of both. */
internal const val BULB_GROUPS = 2

/** Which group bulb [i] on the board with this [number] belongs to: mixed, and on every board another way, so that no pattern shows. */
internal fun bulbGroup(number: Int, i: Int): Int = (0b10010110 shr ((i + 3 * number).mod(8))) and 1

/** The least a bulb glows, and how much without movement. */
internal const val TWINKLE_LEAST = 0.45f
private const val TWINKLE_STILL = 0.85f

/**
 * How brightly the bulbs of a [group] glow at [t], from [TWINKLE_LEAST] to 1. A breath takes three
 * and a half and nearly five seconds, so nothing changes more than twice in a second, and the two
 * groups never keep time.
 */
internal fun twinkle(group: Int, t: Float): Float {
    val period = if (group == 0) 3.6f else 4.9f
    return TWINKLE_LEAST + (1f - TWINKLE_LEAST) * (0.5f + 0.5f * sin(2f * PI.toFloat() * (t / period + 0.2f + 0.5f * group)))
}

/**
 * How brightly the bulbs of a [group] glow. Where no clock runs, on the shelf of a friend say, they stand still as they
 * do without movement: the clock stands at a moment when one group is almost out.
 */
@Composable
internal fun twinkleOf(group: Int): () -> Float {
    val motion = LocalMotion.current && LocalShelfClock.current != null
    val time = LocalShelfTime.current
    return remember(group, motion, time) { if (motion) ({ twinkle(group, time()) }) else ({ TWINKLE_STILL }) }
}

/** The bulbs of a [group] along [length] dp of the board with this [number]: which each is, and how far along it hangs. */
private inline fun bulbs(number: Int, length: Float, group: Int, bulb: (i: Int, x: Float) -> Unit) {
    var i = 0
    var x = BULB_FIRST_DP
    while (x < length - 4f) {
        if (bulbGroup(number, i) == group) bulb(i, x)
        i++
        x += BULB_STEP_DP
    }
}

/** What the bulbs of a [group] give on the board with this [number] of a bookcase [width] wide, whose top line is at [floor]. In daylight they count as little as any lamp ([counts]). */
internal fun bulbLights(number: Int, group: Int, width: Float, floor: Float, counts: Float = 1f): List<LightSource> = buildList {
    bulbs(number, width - 2 * BOARD_INSET_DP, group) { i, x ->
        add(LightSource(BOARD_INSET_DP + x, floor + 11f, 9f, 24f, BulbLights[i % BulbLights.size], counts, LightKind.BULB))
    }
}

/** The wire along [length] dp of a board from [left] on, whose front begins at [top]: it sags a little between the bulbs it carries. */
private fun wireOf(length: Float, left: Float, top: Float): WirePath = WirePath().apply {
    var before = 0f
    moveTo(left, top + 5f)
    var x = BULB_FIRST_DP
    while (x < length - 4f) {
        quadraticTo(left + (before + x) / 2f, top + if (before == 0f) 8f else 11f, left + x, top + 7f)
        before = x
        x += BULB_STEP_DP
    }
    quadraticTo(left + (before + length) / 2f, top + 8f, left + length, top + 5f)
}

/**
 * A string of lights along the front edge of the board with this [number]. [top] is where the front
 * of the board begins, in this drawing's space. They twinkle slowly in two groups: each is drawn once
 * and only its strength changes. Without movement they glow and stand still.
 */
@Composable
fun FairyLights(top: Dp, modifier: Modifier = Modifier, number: Int = 0) {
    Box(modifier.testTag("fairyLights")) {
        // In front of a bookcase they hang between its sides.
        val inset = if (LocalPlace.current != null) BOARD_INSET_DP else 0f
        Spacer(
            Modifier.matchParentSize().graphicsLayer().drawBehind {
                val length = size.width / density - 2 * inset
                scaledToDp {
                    drawPath(wireOf(length, inset, top.value), Color(0xBF1D2A1C), style = Stroke(1.1f))
                    // The sockets, and the glass as it is unlit.
                    repeat(BULB_GROUPS) { group ->
                        bulbs(number, length, group) { i, x ->
                            val y = top.value + BULB_DOWN_DP
                            drawOval(lerpDark(Bulbs[i % Bulbs.size], 0.55f), Offset(inset + x - 2f, y - 2.4f), Size(4f, 5f))
                            drawRect(Color(0xFF1D2A1C), Offset(inset + x - 1.6f, y - 6f), Size(3.2f, 4f))
                        }
                    }
                }
            },
        )
        repeat(BULB_GROUPS) { group ->
            val strength = twinkleOf(group)
            Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = strength() }
                    .drawBehind {
                        ShelfStats.lightsDrawn++
                        scaledToDp {
                            bulbs(number, size.width / density - 2 * inset, group) { i, x ->
                                val colour = Bulbs[i % Bulbs.size]
                                val centre = Offset(inset + x, top.value + BULB_DOWN_DP)
                                drawCircle(
                                    Brush.radialGradient(
                                        0f to lerpLight(colour, 0.7f), 0.22f to colour.copy(alpha = 0.9f), 0.4f to colour.copy(alpha = 0.25f), 1f to colour.copy(alpha = 0f),
                                        center = centre, radius = BULB_GLOW_DP,
                                    ),
                                    BULB_GLOW_DP, centre,
                                )
                            }
                        }
                    },
            )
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
    Ticks(SNOW_REST_MS)
    val time = LocalShelfTime.current
    val perspective = LocalWallScroll.current?.perspective
    // White is lost on a light wall: there the flakes are a cool grey that still reads as snow. At night no wall is light.
    val light = !LocalWall.current.dark && !isNight()
    val flake = if (light) Color(0xFF8FA3B8) else Color(0xFFF4F7FB)
    Canvas(modifier.testTag("snow")) {
        val t = time()
        // It falls behind the bookcase, close to the wall, and moves with it.
        val shift = (perspective?.crown?.takeIf { !it.isNaN() } ?: 0f) * scaleAt(-CASE_DEPTH)
        repeat(FLAKES) { i ->
            val seed = i * 0.618034f
            val x0 = (seed * 7.13f) % 1f
            val y0 = (seed * 3.71f) % 1f
            // A whole screen in about half a minute to a minute: slow enough to be calm.
            val fall = 0.018f + ((seed * 5.3f) % 1f) * 0.016f
            val x = (x0 + 0.03f * sin(t * (0.35f + 0.1f * (i % 3)) + i * 1.7f)) * size.width
            val radius = (1.3f + (i % 4) * 0.4f).dp.toPx()
            val y = onWall((((y0 + t * fall) % 1f) + 1f) % 1f * size.height, shift, size.height, radius)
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

/** The colours of the confetti: gold, rose, teal, and silver on a dark wall or slate on a light one, in this order. */
internal fun newYearColours(dark: Boolean): List<Color> =
    if (dark) listOf(Color(0xFFF2C14E), Color(0xFFF08AA0), Color(0xFF6FD3C8), Color(0xFFE6E8F2))
    else listOf(Color(0xFFC9962A), Color(0xFFD0607A), Color(0xFF2F9C93), Color(0xFF7D86A0))

/** Mixes a few numbers into one seed, so that neighbouring ones give quite different bursts. */
private fun seedOf(a: Int, b: Int, c: Int): Int {
    var h = a * -0x61c88647 + b * -0x7a143589 + c * -0x3d4d51c3
    h = h xor (h ushr 15)
    h *= 0x2c1b3c6d
    return h xor (h ushr 13)
}

/** A strip of confetti is this long and this wide, a dot this round, in dp. */
private const val STRIP_LONG_DP = 4f
private const val STRIP_WIDE_DP = 2.5f
private const val DOT_DP = 1.5f

/** Paper does not lie quite flat: seen from the front a piece is this much higher than its shadow. */
private const val CURLED = 2.2f

/** How far back on the board confetti lies, in dp: most of it at the front, before and between the books. */
internal const val CONFETTI_DEEP_DP = 90f

/**
 * One piece of confetti on a board, in dp: its middle [along] the board and [deep] behind its
 * front edge, a strip turned by [angle] degrees or a dot, and its colour, an index into
 * [newYearColours] or 4 for white.
 */
internal data class ConfettiPiece(val along: Float, val deep: Float, val strip: Boolean, val angle: Float, val colour: Int)

/** How many pieces lie on a board [lengthDp] long: about twenty for every 360 dp, never fewer than six. */
internal fun confettiCount(lengthDp: Float): Int = maxOf(6, (20f * lengthDp / 360f).roundToInt())

/**
 * The confetti on a board [lengthDp] long: six in ten pieces are strips of paper, turned this way
 * and that, the others dots, in the colours of the New Year and white. It follows from [seed]
 * alone, so a board has the same confetti on every frame and every visit.
 */
internal fun confettiOf(seed: Int, lengthDp: Float): List<ConfettiPiece> {
    val random = Random(seedOf(seed, 0x0C0FFE77, 3))
    val count = confettiCount(lengthDp)
    val strips = (count * 0.6f).roundToInt()
    return List(count) { it < strips }.shuffled(random).map { strip ->
        ConfettiPiece(
            along = 3f + (lengthDp - 6f).coerceAtLeast(0f) * random.nextFloat(),
            deep = 3f + (CONFETTI_DEEP_DP - 3f) * random.nextFloat().let { it * it },
            strip = strip,
            angle = if (strip) -40f + 80f * random.nextFloat() else 0f,
            colour = random.nextInt(5),
        )
    }
}

/**
 * Confetti on the board of the compartment at [place] for the New Year, left lying where it fell:
 * drawn after the board and before what stands on it, so that it lies between the books and never
 * over one. It never moves, and lies in perspective as the board does: above the eye it is not seen.
 */
@Composable
internal fun Confetti(place: Place, modifier: Modifier = Modifier) {
    val dark = LocalWall.current.dark
    // The board is the theme's wood, light in a light theme: there white confetti needs an edge.
    val lightWood = !LocalShelfColors.current.dark
    val room = roomLight()
    Spacer(
        modifier.testTag("confetti").drawWithCache {
            val width = size.width / density
            val floor = size.height / density - BOARD_FRONT_DP
            val wide = width - 2 * BOARD_INSET_DP
            val pieces = confettiOf(place.number, wide)
            val paints = (newYearColours(dark) + Color.White).map { colour ->
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour.inRoom(room).copy(alpha = if (colour == Color.White && !lightWood) 0.9f else 1f).toArgb() }
            }
            // White is half lost on light wood: there it has a faint dark edge.
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.6f
                color = 0x22000000
            }
            val shapes = pieces.map { piece ->
                Path().apply {
                    if (piece.strip) addRect(-STRIP_LONG_DP / 2f, -STRIP_WIDE_DP / 2f, STRIP_LONG_DP / 2f, STRIP_WIDE_DP / 2f, Path.Direction.CW)
                    else addCircle(0f, 0f, DOT_DP, Path.Direction.CW)
                    transform(
                        Matrix().apply {
                            setRotate(piece.angle)
                            postScale(1f, CURLED)
                            postTranslate(piece.along, piece.deep)
                        },
                    )
                }
            }
            val placer = Placer()
            onDrawBehind {
                inDp { canvas ->
                    val shape = CaseShape(place.sight.eye(floor, density), width, floor)
                    if (shape.floorShows) placer.on(canvas, wide, CASE_DEPTH, shape.floorFace) {
                        pieces.forEachIndexed { i, piece ->
                            canvas.drawPath(shapes[i], paints[piece.colour])
                            if (lightWood && piece.colour == 4) canvas.drawPath(shapes[i], edge)
                        }
                    }
                }
            }
        },
    )
}
